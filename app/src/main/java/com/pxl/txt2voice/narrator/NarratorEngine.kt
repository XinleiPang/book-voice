package com.pxl.txt2voice.narrator

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.pxl.txt2voice.data.BookRepository
import com.pxl.txt2voice.data.Chapter
import com.pxl.txt2voice.data.Segment
import com.pxl.txt2voice.data.SettingsStore
import com.pxl.txt2voice.data.SpeechEngine
import com.pxl.txt2voice.tts.LocalModel
import com.pxl.txt2voice.tts.LocalModels
import com.pxl.txt2voice.tts.LocalTts
import com.pxl.txt2voice.tts.ModelStore
import com.pxl.txt2voice.tts.SegmentPlanner
import com.pxl.txt2voice.tts.SystemTtsPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

enum class SleepMode { OFF, COUNTDOWN, CHAPTER_END, CHAPTER_COUNT }

data class NarrationState(
    val active: Boolean = false,
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Int = -1,
    val chapterTitle: String = "",
    val chapterCount: Int = 0,
    val paraIndex: Int = 0,
    val paraFraction: Float = 0f,
    val segmentIndex: Int = -1,
    /** 当前片段的播放位置，供锁屏/通知栏显示进度。 */
    val positionMs: Long = 0L,
    val segmentCount: Int = 0,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val speed: Float = 1f,
    val error: String? = null,
    /** 内置权重正在解压到应用目录，还不能开始合成。 */
    val preparing: Boolean = false,
    val modelLabel: String = "",
    val sleepMode: SleepMode = SleepMode.OFF,
    val sleepRemainingMs: Long = 0L,
    /** 按章定时：还剩几章播完后停止，以及当初选的是几章。 */
    val sleepChaptersLeft: Int = 0,
    val sleepChaptersTotal: Int = 0,
    val reachedChapterEnd: Boolean = false,
)

/**
 * 朗读引擎，两种后端按设置切换：
 * - 内置标贝：章节文本 → 离线合成 wav 队列 → ExoPlayer 顺序播放，向前预取；
 * - 系统 TTS：直接把片段交给手机自带引擎，不走合成也不落盘。
 *
 * 全进程共享一个实例；前台服务只负责把它的状态投影成通知栏 / 锁屏控制。
 * 所有播放器操作都发生在主线程（构造 ExoPlayer 需要主 Looper）。
 */
class NarratorEngine(
    private val ctx: Context,
    private val repo: BookRepository,
    private val store: SettingsStore,
    private val local: LocalTts,
    private val models: ModelStore,
    private val system: SystemTtsPlayer,
) {

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cacheDir = File(ctx.cacheDir, "tts").apply { mkdirs() }
    private val window = androidx.media3.common.Timeline.Window()

    private val _state = MutableStateFlow(NarrationState())
    val state: StateFlow<NarrationState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var ticker: Job? = null
    private var synthJob: Job? = null

    private var queue: List<Segment> = emptyList()
    private var chapters: List<Chapter> = emptyList()
    private var bookId: String = ""
    private var appended = 0
    private var wantPlaying = false
    private var unpackJob: Job? = null

    /** 当前走的是手机自带引擎，不合成也不落盘。 */
    private var systemMode = false
    private var sysJob: Job? = null
    private var sleepDeadline = 0L
    private var chapterEndSleep = false
    private var sleepChapters = 0

    /** 系统引擎静默多久算卡住。 */
    private var sysQuietSince = 0L

    /** 上一次缓存对应的「引擎+模型+音色」，变了就说明旧 wav 全废了。 */
    private var cacheSignature = ""

    /** 合成连续失败时退避，避免每个 tick 都重跑一遍。 */
    private var blockedUntil = 0L

    /**
     * ExoPlayer 只认创建它的那个线程（主线程）。非主线程进来的调用先改派回去，
     * 返回 false 表示本次调用已经交给主线程重跑，调用方应立即 return。
     */
    private fun onMain(again: () -> Unit): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return true
        main.post(again)
        return false
    }

    /** 打开某章并从指定自然段开始朗读。 */
    fun open(bookId: String, chapterIndex: Int, paraIndex: Int, autoPlay: Boolean) {
        if (!onMain { open(bookId, chapterIndex, paraIndex, autoPlay) }) return
        val entry = repo.entry(bookId) ?: return
        val list = entry.chapters
        if (list.isEmpty()) return
        val index = chapterIndex.coerceIn(0, list.size - 1)
        val chapter = list[index]
        val paragraphs = repo.paragraphs(bookId, chapter)
        if (paragraphs.isEmpty()) return
        val startPara = paraIndex.coerceIn(0, paragraphs.size - 1)

        this.bookId = bookId
        this.chapters = list
        this.queue = SegmentPlanner.plan(
            paragraphs = paragraphs,
            from = startPara,
            target = SegmentPlanner.LOCAL_TARGET,
            hardMax = SegmentPlanner.LOCAL_HARD_MAX,
            minRoom = SegmentPlanner.LOCAL_MIN_ROOM,
        )

        systemMode = store.current.speechEngine == SpeechEngine.SYSTEM
        // 换引擎时另一个后端可能还在出声，两边都先掐掉
        player?.let { it.stop(); it.clearMediaItems() }
        system.stopAll()
        appended = 0
        dropCacheIfVoiceChanged()

        _state.value = _state.value.copy(
            active = true,
            bookId = bookId,
            bookTitle = entry.book.title,
            chapterIndex = index,
            chapterTitle = chapter.title,
            chapterCount = list.size,
            paraIndex = startPara,
            paraFraction = 0f,
            segmentIndex = 0,
            segmentCount = queue.size,
            error = null,
            preparing = false,
            modelLabel = if (systemMode) "系统 TTS" else LocalModels.find(store.current.modelId).label,
            reachedChapterEnd = false,
            buffering = autoPlay,
            playing = false,
        )
        wantPlaying = autoPlay
        blockedUntil = 0L
        persistProgress(index, startPara)
        startTicker()
        if (systemMode) startSystem() else {
            warmModel()
            pump()
        }
        if (autoPlay) NarratorService.start(ctx) else NarratorService.stop(ctx)
    }

    /** 绑定手机自带引擎并从第一段开始说；绑不上就把原因写进状态。 */
    private fun startSystem() {
        val pkg = store.current.systemEnginePackage.ifBlank { null }
        val voice = store.current.systemVoice.ifBlank { null }
        val segs = queue
        sysJob?.cancel()
        sysJob = scope.launch {
            if (!system.init(pkg, systemListener)) {
                withContext(Dispatchers.Main) {
                    _state.value = _state.value.copy(
                        playing = false,
                        buffering = false,
                        error = system.lastError ?: "系统 TTS 不可用",
                    )
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                sysJob = null
                if (!systemMode) return@withContext
                system.setVoice(voice)
                system.setRate(_state.value.speed)
                if (wantPlaying) system.play(segs, 0, 0)
            }
        }
    }

    private val systemListener = object : SystemTtsPlayer.Listener {
        override fun onSegmentStarted(index: Int) {
            main.post {
                if (!systemMode) return@post
                _state.value = _state.value.copy(segmentIndex = index, playing = true, buffering = false, error = null)
            }
        }

        override fun onSegmentFinished(index: Int) {
            main.post {
                if (!systemMode) return@post
                val seg = queue.getOrNull(index) ?: return@post
                val (para, frac) = seg.locate(1f)
                _state.value = _state.value.copy(paraIndex = para, paraFraction = frac, segmentIndex = index)
                persistProgress(_state.value.chapterIndex, para)
            }
        }

        override fun onAllFinished() {
            main.post { if (systemMode) onChapterFinished() }
        }

        override fun onError(message: String) {
            main.post {
                _state.value = _state.value.copy(playing = false, buffering = false, error = message)
            }
        }
    }
    fun play() {
        if (!onMain { play() }) return
        if (!_state.value.active) return
        wantPlaying = true
        startTicker()
        NarratorService.start(ctx)
        if (systemMode) {
            if (!system.resume()) startSystem() else _state.value = _state.value.copy(playing = true, buffering = false)
            return
        }
        ensurePlayer().playWhenReady = true
        pump()
    }

    fun pause() {
        if (!onMain { pause() }) return
        wantPlaying = false
        if (systemMode) system.pause() else player?.playWhenReady = false
        _state.value = _state.value.copy(playing = false, buffering = false)
    }

    fun toggle() {
        if (_state.value.playing) pause() else play()
    }

    /** 停止朗读：立刻掐断两个后端的出声，通知栏随之消失。 */
    fun stop() {
        if (!onMain { stop() }) return
        wantPlaying = false
        synthJob?.cancel()
        unpackJob?.cancel()
        sysJob?.cancel()
        ticker?.cancel()
        ticker = null
        player?.pause()
        player?.stop()
        system.stopAll()
        _state.value = _state.value.copy(active = false, playing = false, buffering = false)
        NarratorService.stop(ctx)
    }

    fun jumpToChapter(index: Int, paraIndex: Int = 0) {
        if (!onMain { jumpToChapter(index, paraIndex) }) return
        if (bookId.isNotBlank()) open(bookId, index, paraIndex, autoPlay = true)
    }

    fun nextChapter() {
        val st = _state.value
        if (st.chapterIndex + 1 < chapters.size) jumpToChapter(st.chapterIndex + 1)
    }

    fun previousChapter() {
        val st = _state.value
        if (st.chapterIndex > 0) jumpToChapter(st.chapterIndex - 1)
    }

    fun setSpeed(value: Float) {
        if (!onMain { setSpeed(value) }) return
        if (systemMode) system.setRate(value) else player?.setPlaybackSpeed(value)
        _state.value = _state.value.copy(speed = value)
    }

    /** 换模型 / 换音色后调用：从当前自然段起重新合成。 */
    fun revoice() {
        if (!onMain { revoice() }) return
        // 没在朗读时也要清：换完音色不点播放，旧缓存同样已经作废
        dropCacheIfVoiceChanged()
        val st = _state.value
        if (!st.active) return
        open(bookId, st.chapterIndex, st.paraIndex, autoPlay = st.playing || wantPlaying)
    }

    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            cancelSleep()
            return
        }
        chapterEndSleep = false
        sleepChapters = 0
        sleepDeadline = System.currentTimeMillis() + minutes * 60_000L
        _state.value = _state.value.copy(sleepMode = SleepMode.COUNTDOWN, sleepRemainingMs = minutes * 60_000L)
    }

    fun sleepAtChapterEnd() {
        sleepDeadline = 0L
        chapterEndSleep = true
        sleepChapters = 0
        _state.value = _state.value.copy(sleepMode = SleepMode.CHAPTER_END, sleepRemainingMs = 0L, sleepChaptersLeft = 0, sleepChaptersTotal = 0)
    }

    /** 播完 count 章就停：正在读的这章算第 1 章。 */
    fun sleepAfterChapters(count: Int) {
        if (count <= 0) {
            cancelSleep()
            return
        }
        sleepDeadline = 0L
        chapterEndSleep = false
        sleepChapters = count
        _state.value = _state.value.copy(
            sleepMode = SleepMode.CHAPTER_COUNT,
            sleepRemainingMs = 0L,
            sleepChaptersLeft = count,
            sleepChaptersTotal = count,
        )
    }

    fun cancelSleep() {
        sleepDeadline = 0L
        chapterEndSleep = false
        sleepChapters = 0
        _state.value = _state.value.copy(sleepMode = SleepMode.OFF, sleepRemainingMs = 0L, sleepChaptersLeft = 0, sleepChaptersTotal = 0)
    }

    // ---- 内部 ----

    private fun persistProgress(chapter: Int, para: Int) {
        scope.launch { runCatching { repo.setProgress(bookId, chapter, para) } }
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val p = ExoPlayer.Builder(ctx)
            .setSeekBackIncrementMs(15_000)
            .setSeekForwardIncrementMs(15_000)
            .build()
        p.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        p.setWakeMode(C.WAKE_MODE_LOCAL)
        p.playWhenReady = wantPlaying
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(playing = isPlaying)
            }
        })
        player = p
        return p
    }

    fun release() {
        if (!onMain { release() }) return
        ticker?.cancel()
        synthJob?.cancel()
        sysJob?.cancel()
        system.release()
        player?.release()
        player = null
    }

    internal fun playerForService(): ExoPlayer? = player

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                withContext(Dispatchers.Main) { tick() }
                delay(240)
            }
        }
    }

    private fun tick() {
        if (!_state.value.active) return
        if (!tickSleep()) return
        if (systemMode) tickSystem() else tickLocal()
    }

    /** 定时到点就停；返回 false 表示这次 tick 不用往下走。 */
    private fun tickSleep(): Boolean {
        if (_state.value.sleepMode != SleepMode.COUNTDOWN || sleepDeadline <= 0L) return true
        val left = sleepDeadline - System.currentTimeMillis()
        if (left > 0L) {
            _state.value = _state.value.copy(sleepRemainingMs = left)
            return true
        }
        cancelSleep()
        pause()
        return false
    }

    /** 系统引擎只给“第几段 + 段内估算进度”，落到自然段上同样是 locate。 */
    private fun tickSystem() {
        val st = _state.value
        val speaking = system.isSpeaking()
        watchSystemStall(speaking, st)
        val (idx, frac) = system.progress()
        val seg = queue.getOrNull(idx)
        val (para, pfrac) = seg?.locate(frac) ?: (st.paraIndex to st.paraFraction)
        val moved = seg != null && (para != st.paraIndex || pfrac > st.paraFraction + 0.04f)
        _state.value = st.copy(
            paraIndex = if (moved) para else st.paraIndex,
            paraFraction = if (moved) pfrac else st.paraFraction,
            segmentIndex = idx,
            playing = speaking,
            buffering = wantPlaying && !speaking && !system.ready,
        )
        if (moved) persistProgress(st.chapterIndex, para)
    }

    /** 系统引擎偶尔“接了请求却不发声”，也没有错误回调；静默太久就重铺队列，再不行就报出来。 */
    private fun watchSystemStall(speaking: Boolean, st: NarrationState) {
        if (speaking || !wantPlaying || !system.ready || st.reachedChapterEnd || queue.isEmpty()) {
            sysQuietSince = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (sysQuietSince == 0L) {
            sysQuietSince = now
            return
        }
        if (now - sysQuietSince < STALL_MS) return
        sysQuietSince = now
        if (!system.replay()) {
            _state.value = st.copy(
                playing = false,
                buffering = false,
                error = "系统 TTS 一直没出声，换个引擎或改用内置标贝试试",
            )
        }
    }

    private fun tickLocal() {
        val p = player ?: return
        val idx = p.currentMediaItemIndex
        val playingNow = p.isPlaying

        if (idx in queue.indices) {
            val seg = queue[idx]
            val dur = if (p.currentTimeline.isEmpty) 0L
            else p.currentTimeline.getWindow(idx, window).durationMs
            val ratio = if (dur > 0) (p.currentPosition.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val (para, frac) = seg.locate(ratio)
            val moved = para != _state.value.paraIndex || frac > _state.value.paraFraction + 0.04f
            _state.value = _state.value.copy(
                paraIndex = if (moved) para else _state.value.paraIndex,
                paraFraction = if (moved) frac else _state.value.paraFraction,
                segmentIndex = idx,
                positionMs = p.currentPosition,
                playing = playingNow,
            )
            if (moved) persistProgress(_state.value.chapterIndex, para)
        }

        if (p.playbackState == Player.STATE_ENDED) {
            if (appended >= queue.size) onChapterFinished() else pump()
            return
        }

        _state.value = _state.value.copy(buffering = wantPlaying && !playingNow && synthJob?.isActive == true)
        pump()
    }

    private fun onChapterFinished() {
        if (chapterEndSleep) {
            cancelSleep()
            pause()
            _state.value = _state.value.copy(reachedChapterEnd = true)
            return
        }
        persistProgress(_state.value.chapterIndex, queue.lastOrNull()?.pieces?.lastOrNull()?.paraIndex ?: 0)
        if (sleepChapters > 0) {
            sleepChapters -= 1
            if (sleepChapters <= 0) {
                cancelSleep()
                pause()
                _state.value = _state.value.copy(reachedChapterEnd = true)
                return
            }
            _state.value = _state.value.copy(sleepChaptersLeft = sleepChapters)
        }
        if (store.current.autoNextChapter && _state.value.chapterIndex + 1 < chapters.size) {
            open(bookId, _state.value.chapterIndex + 1, 0, autoPlay = true)
        } else {
            wantPlaying = false
            player?.playWhenReady = false
            if (systemMode) system.stopAll()
            _state.value = _state.value.copy(playing = false, buffering = false, reachedChapterEnd = true)
        }
    }

    /** 先把内置权重铺到 filesDir，再把内存里的那份换成新模型。 */
    private fun warmModel() {
        val model = LocalModels.find(store.current.modelId)
        scope.launch {
            if (!models.installed(model)) models.prepare(model)
            runCatching { local.warm(model, models.dir(model)) }
        }
    }

    private fun pump() {
        if (synthJob?.isActive == true) return
        if (appended >= queue.size) return
        if (System.currentTimeMillis() < blockedUntil) return
        val model = LocalModels.find(store.current.modelId)
        if (!models.installed(model)) {
            _state.value = _state.value.copy(preparing = true, error = null)
            if (unpackJob?.isActive != true) unpackJob = scope.launch { models.prepare(model) }
            return
        }
        if (_state.value.preparing) _state.value = _state.value.copy(preparing = false)
        val sid = LocalModels.clampSid(model, store.current.speakerId)
        val dir = models.dir(model)
        synthJob = scope.launch {
            while (isActive) {
                val current = withContext(Dispatchers.Main) { player?.currentMediaItemIndex ?: 0 }
                // 没在播就只备第一段：既能让播放键立刻响应，也不会白烧 CPU
                val target = if (wantPlaying) minOf(queue.size, current + PREFETCH + 1) else minOf(queue.size, 1)
                if (appended >= target) break
                val seg = queue[appended]
                val file = cacheFile(seg, model.id, sid)
                val result = runCatching { ensureAudio(file, seg.text, model, sid, dir) }
                if (result.isFailure) {
                    blockedUntil = System.currentTimeMillis() + 6_000
                    withContext(Dispatchers.Main) {
                        _state.value = _state.value.copy(
                            error = result.exceptionOrNull()?.message ?: "语音合成失败",
                            buffering = false,
                        )
                    }
                    break
                }
                withContext(Dispatchers.Main) {
                    appendItem(appended, file)
                    appended++
                }
            }
        }
    }

    private fun appendItem(index: Int, file: File) {
        val p = ensurePlayer()
        val st = _state.value
        val item = MediaItem.Builder()
            .setUri(file.toURI().toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(st.chapterTitle)
                    .setArtist(st.bookTitle)
                    .setAlbumTitle(st.chapterTitle)
                    .build()
            )
            .build()
        p.addMediaItem(minOf(index, p.mediaItemCount), item)

        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
            p.seekTo(index, 0L)
            p.prepare()
            p.setPlaybackSpeed(st.speed)
            p.playWhenReady = wantPlaying
        }
        if (st.error != null) _state.value = _state.value.copy(error = null)
    }

    private suspend fun ensureAudio(file: File, text: String, model: LocalModel, sid: Int, dir: File) {
        if (file.exists() && file.length() > 1024) return
        val seconds = local.synthesize(model, dir, text, sid, file)
        if (seconds <= 0L) throw IllegalStateException("离线模型没有产出音频，试试重新下载模型")
        pruneCache()
    }

    /**
     * 换引擎 / 换模型 / 换音色后，旧 wav 的哈希键再也不会命中，占着空间不如直接清掉。
     * 冷启动第一次只记签名，不删，免得把上次攒的缓存白白丢一次。
     */
    private fun dropCacheIfVoiceChanged() {
        val model = LocalModels.find(store.current.modelId)
        val signature = "${store.current.speechEngine}|${model.id}|${LocalModels.clampSid(model, store.current.speakerId)}"
        if (signature == cacheSignature) return
        val previous = cacheSignature
        cacheSignature = signature
        if (previous.isEmpty()) return
        runCatching { cacheDir.listFiles()?.forEach { it.delete() } }
    }

    private fun cacheFile(seg: Segment, modelId: String, sid: Int): File {
        val key = "$modelId|$sid|${seg.text}"
        return File(cacheDir, sha1(key) + ".wav")
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** wav 比 mp3 大三倍，超限时按最后访问时间回收，但保留播放窗口内的文件。 */
    private fun pruneCache() {
        val files = cacheDir.listFiles() ?: return
        var total = 0L
        files.forEach { total += it.length() }
        if (total <= MAX_CACHE_BYTES) return
        val busy = System.currentTimeMillis() - 30L * 60 * 1000
        files.filter { it.lastModified() < busy }.sortedBy { it.lastModified() }.forEach {
            total -= it.length()
            it.delete()
            if (total <= MAX_CACHE_BYTES) return
        }
    }

    private companion object {
        const val PREFETCH = 3
        const val STALL_MS = 15_000L
        const val MAX_CACHE_BYTES = 400L * 1024 * 1024
    }
}
