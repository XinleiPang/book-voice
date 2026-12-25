package com.pxl.txt2voice.narrator

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pxl.txt2voice.AppContainer
import com.pxl.txt2voice.MainActivity
import com.pxl.txt2voice.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 前台播放服务：把引擎状态投影成通知栏与锁屏控制，并让进程在后台存活。
 * 播放器由 [NarratorEngine] 持有，服务只负责展示与系统控制入口。
 */
class NarratorService : Service() {

    private lateinit var engine: NarratorEngine
    private var session: MediaSessionCompat? = null
    private var collectJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastSignature = ""

    override fun onCreate() {
        super.onCreate()
        engine = AppContainer.narrator
        makeChannel()
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSessionCompat(this, "txt2voice").apply {
            setSessionActivity(openApp)
            setCallback(callback)
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handleAction(intent?.action)
        goForeground(engine.state.value)
        observe()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onDestroy() {
        collectJob?.cancel()
        scope.cancel()
        session?.run { isActive = false; release() }
        session = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!engine.state.value.playing) stopSelf()
    }

    private fun handleAction(action: String?) {
        when (action) {
            ACTION_TOGGLE -> engine.toggle()
            ACTION_PREV -> engine.previousChapter()
            ACTION_NEXT -> engine.nextChapter()
            ACTION_STOP -> {
                engine.stop()
                stopSelf()
            }
        }
    }

    private fun observe() {
        if (collectJob?.isActive == true) return
        collectJob = scope.launch {
            engine.state.collect { st ->
                goForeground(st)
                if (!st.active) stopSelf()
            }
        }
    }

    private fun goForeground(st: NarrationState) {
        val notification = buildNotification(st)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }
        publish(st)
    }

    private fun publish(st: NarrationState) {
        val signature = "${st.chapterIndex}|${st.paraIndex}|${st.playing}|${st.active}|${st.sleepMode}${st.sleepChaptersLeft}"
        if (signature == lastSignature) return
        lastSignature = signature

        session?.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, st.chapterTitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, st.bookTitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, st.chapterTitle)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, -1L)
                .build()
        )
        val state = when {
            !st.active -> PlaybackStateCompat.STATE_NONE
            st.playing -> PlaybackStateCompat.STATE_PLAYING
            st.buffering -> PlaybackStateCompat.STATE_BUFFERING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        session?.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, st.positionMs, if (st.playing) 1f else 0f)
                .build()
        )
    }

    private val callback = object : MediaSessionCompat.Callback() {
        override fun onPlay() = engine.play()
        override fun onPause() = engine.pause()
        override fun onSkipToNext() = engine.nextChapter()
        override fun onSkipToPrevious() = engine.previousChapter()
        override fun onSeekTo(pos: Long) = Unit
    }

    private fun buildNotification(st: NarrationState): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        val subtitle = when {
            st.error != null -> st.error
            st.sleepMode == SleepMode.COUNTDOWN -> "定时 ${formatLeft(st.sleepRemainingMs)} 后停止"
            st.sleepMode == SleepMode.CHAPTER_END -> "本章结束后停止"
            st.sleepMode == SleepMode.CHAPTER_COUNT -> "还剩 ${st.sleepChaptersLeft} 章后停止"
            else -> st.chapterTitle
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(st.bookTitle.ifBlank { "小说朗读" })
            .setContentText(subtitle)
            .setContentIntent(openApp)
            .setOngoing(st.playing || st.buffering)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(
                R.drawable.ic_prev, "上一章",
                actionPendingIntent(ACTION_PREV, 2),
            )
            .addAction(
                if (st.playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (st.playing) "暂停" else "播放",
                actionPendingIntent(ACTION_TOGGLE, 3),
            )
            .addAction(
                R.drawable.ic_next, "下一章",
                actionPendingIntent(ACTION_NEXT, 4),
            )
            .addAction(
                R.drawable.ic_stop, "停止",
                actionPendingIntent(ACTION_STOP, 5),
            )
            .apply {
                val style = androidx.media.app.NotificationCompat.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
                session?.sessionToken?.let { style.setMediaSession(it) }
                setStyle(style)
            }
            .build()
    }

    private fun actionPendingIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, NarratorService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun makeChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "小说朗读", NotificationManager.IMPORTANCE_LOW).apply {
            description = "朗读进度与播放控制"
            setShowBadge(false)
        }
        val manager = ContextCompat.getSystemService(this, NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    private fun formatLeft(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%02d:%02d".format(total / 60, total % 60)
    }

    companion object {
        private const val CHANNEL_ID = "narration"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_TOGGLE = "com.pxl.txt2voice.TOGGLE"
        const val ACTION_PREV = "com.pxl.txt2voice.PREV"
        const val ACTION_NEXT = "com.pxl.txt2voice.NEXT"
        const val ACTION_STOP = "com.pxl.txt2voice.STOP"

        fun start(ctx: Context) {
            val intent = Intent(ctx, NarratorService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(ctx, intent)
                } else {
                    ctx.startService(intent)
                }
            }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.stopService(Intent(ctx, NarratorService::class.java)) }
        }
    }
}
