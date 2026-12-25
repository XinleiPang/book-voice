package com.pxl.txt2voice.tts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.pxl.txt2voice.data.Segment
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 手机上装了一个 TTS 引擎。 */
data class SystemEngine(val pkg: String, val label: String)

/** 引擎里的一个音色。 */
data class SystemVoice(val name: String, val label: String, val locale: String, val online: Boolean)

/**
 * 手机自带 TTS 的播放后端。
 *
 * 系统接口有两个坑：一是没有 pause，只能 stop 并记住停在第几段第几个字，继续时从那一段截断重说；
 * 二是句内进度回调（setCallback/onRangeStart）不是公开 API，能用的只有 UtteranceProgressListener，
 * 所以段内进度按已播时长和语速估算。
 */
class SystemTtsPlayer(private val ctx: Context) {

    interface Listener {
        fun onSegmentStarted(index: Int)
        fun onSegmentFinished(index: Int)
        fun onAllFinished()
        fun onError(message: String)
    }

    private var tts: TextToSpeech? = null
    private var boundEngine: String? = null
    private var listener: Listener? = null

    private var segments: List<Segment> = emptyList()
    private var cursor = 0
    private var charOffset = 0

    @Volatile
    private var speaking = false

    /** 当前正在朗读的片段序号，-1 表示没有。 */
    @Volatile
    var activeIndex = -1
        private set

    private var segmentStartedAt = 0L
    private var estimatedMillis = 1L

    @Volatile
    var ready = false
        private set

    @Volatile
    var lastError: String? = null

    /** 系统装了哪些 TTS 引擎（隐藏 API 不能直接用，走 PackageManager 查服务）。 */
    fun engines(): List<SystemEngine> = runCatching {
        val pm = ctx.packageManager
        pm.queryIntentServices(Intent(ACTION_TTS_SERVICE), 0).orEmpty().mapNotNull { info ->
            val pkg = info.serviceInfo?.packageName ?: return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault("")
            SystemEngine(pkg, label.ifBlank { pkg.substringAfterLast('.') })
        }
    }.getOrDefault(emptyList()).distinctBy { it.pkg }

    /**
     * 绑定引擎，engine 为 null 时用系统默认。返回能不能说中文。
     * listener 传 null 表示只是借用这个连接看看，不动正在朗读的回调。
     */
    suspend fun init(engine: String?, listener: Listener?): Boolean {
        if (ready && boundEngine == engine) {
            listener?.let { this.listener = it }
            return true
        }
        release()
        var status = TextToSpeech.ERROR
        val latch = CountDownLatch(1)
        val engine0 = TextToSpeech(ctx, { result ->
            status = result
            latch.countDown()
        }, engine)
        val answered = latch.await(5, TimeUnit.SECONDS)
        if (!answered || status != TextToSpeech.SUCCESS) {
            runCatching { engine0.shutdown() }
            lastError = if (answered) "引擎初始化失败（$status）" else "引擎初始化超时"
            return false
        }
        val lang = engine0.setLanguage(Locale.CHINA)
        if (lang == TextToSpeech.LANG_NOT_SUPPORTED || lang == TextToSpeech.LANG_MISSING_DATA) {
            runCatching { engine0.shutdown() }
            lastError = "这个引擎不带中文，换一个或去系统设置里下载语音数据"
            return false
        }
        engine0.setOnUtteranceProgressListener(progress)
        tts = engine0
        boundEngine = engine
        ready = true
        listener?.let { this.listener = it }
        return true
    }

    fun voices(): List<SystemVoice> = runCatching {
        tts?.voices.orEmpty().map { v: Voice ->
            SystemVoice(
                name = v.name,
                label = v.name.substringAfterLast('.').ifBlank { v.name },
                locale = v.locale?.toString().orEmpty(),
                online = runCatching { v.isNetworkConnectionRequired }.getOrDefault(false),
            )
        }
    }.getOrDefault(emptyList()).sortedWith(compareBy({ !it.locale.startsWith("zh") }, { it.name }))

    /** 试听一句，不进朗读队列。 */
    fun speakOnce(text: String, done: () -> Unit): Boolean {
        val engine = tts ?: return false
        previewDone = done
        return runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, PREVIEW_ID) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }

    /** 换成指定音色；传空要显式退回引擎默认，否则实例上还挂着上次选的那个。 */
    fun setVoice(name: String?): Boolean {
        val engine = tts ?: return false
        if (name.isNullOrBlank()) {
            val fallback = runCatching { engine.defaultVoice }.getOrNull() ?: return true
            return runCatching { engine.setVoice(fallback) == TextToSpeech.SUCCESS }.getOrDefault(false)
        }
        val target = runCatching { engine.voices?.firstOrNull { it.name == name } }.getOrNull() ?: return false
        return runCatching { engine.setVoice(target) == TextToSpeech.SUCCESS }.getOrDefault(false)
    }

    fun setRate(rate: Float) {
        runCatching { tts?.setSpeechRate(rate.coerceIn(0.5f, 3f)) }
    }

    /** 从 fromIndex 段开始朗读；paraOffset 是段内起始字符，暂停后继续时用。 */
    fun play(segments: List<Segment>, fromIndex: Int, paraOffset: Int = 0): Boolean {
        val engine = tts ?: return false
        this.segments = segments
        cursor = fromIndex.coerceIn(0, (segments.size - 1).coerceAtLeast(0))
        charOffset = paraOffset.coerceIn(0, segments.getOrNull(cursor)?.text?.length ?: 0)
        drained = false
        return start(cursor, charOffset)
    }

    /** 没有 pause：估算停在第几个字，然后停掉，resume 从那一段重说。 */
    fun pause() {
        if (!speaking) return
        speaking = false
        val idx = if (activeIndex >= 0) activeIndex else cursor
        val text = segments.getOrNull(idx)?.text.orEmpty()
        charOffset = (text.length * fraction()).toInt().coerceIn(0, text.length)
        cursor = idx
        runCatching { tts?.stop() }
    }

    fun resume(): Boolean {
        val engine = tts ?: return false
        if (speaking) return true
        if (drained || cursor >= segments.size) return false
        return start(cursor, charOffset)
    }

    /** 引擎悄悄停下来时（后台被冻结、队列被吞）从当前片段重新开说。 */
    fun replay(): Boolean {
        val engine = tts ?: return false
        val from = if (activeIndex >= 0) activeIndex else cursor
        if (from >= segments.size) return false
        drained = false
        return start(from, 0)
    }

    private fun start(from: Int, offset: Int): Boolean {
        speaking = true
        if (fill(from, offset, from + QUEUE_WINDOW, TextToSpeech.QUEUE_FLUSH) == 0) {
            speaking = false
            return false
        }
        return true
    }

    fun stopAll() {
        speaking = false
        runCatching { tts?.stop() }
        finishPreview()
    }

    /** 定时到点或退出朗读时调用。 */
    fun release() {
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        boundEngine = null
        ready = false
        speaking = false
        activeIndex = -1
        queuedTo = 0
        drained = false
        listener = null
        finishPreview()
    }

    /** 是否正在朗读（未播放/已暂停时为 false）。 */
    fun isSpeaking(): Boolean = speaking

    /** 播放条要的 (片段序号, 段内进度)。 */
    fun progress(): Pair<Int, Float> = (if (activeIndex >= 0) activeIndex else cursor) to fraction()

    private fun fraction(): Float {
        val idx = if (activeIndex >= 0) activeIndex else cursor
        if (!speaking || idx < 0 || idx >= segments.size) return 0f
        val elapsed = (SystemClock.elapsedRealtime() - segmentStartedAt).toFloat()
        return (elapsed / estimatedMillis).coerceIn(0f, 0.99f)
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            if (utteranceId == PREVIEW_ID) return
            val idx = indexOf(utteranceId) ?: return
            if (!speaking) return
            activeIndex = idx
            cursor = idx
            charOffset = 0
            val len = segments.getOrNull(idx)?.text?.length ?: 0
            estimatedMillis = (len * 250L).coerceAtLeast(700L)
            segmentStartedAt = SystemClock.elapsedRealtime()
            listener?.onSegmentStarted(idx)
        }

        override fun onDone(utteranceId: String) {
            if (utteranceId == PREVIEW_ID) {
                val callback = previewDone
                previewDone = null
                callback?.invoke()
                return
            }
            val idx = indexOf(utteranceId) ?: return
            // 引擎在 stop 时也会补发 onDone，忽略掉，否则会误判“本章读完”
            if (!speaking) return
            charOffset = 0
            listener?.onSegmentFinished(idx)
            if (queuedTo >= segments.size && idx >= segments.size - 1) {
                speaking = false
                drained = true
                listener?.onAllFinished()
                return
            }
            if (queuedTo - idx <= KEEP_AHEAD) fill(queuedTo, 0, idx + QUEUE_WINDOW, TextToSpeech.QUEUE_ADD)
        }

        @Suppress("OVERRIDE_DEPRECATION")
        @Deprecated("部分旧引擎只回调这个不带错误码的版本")
        override fun onError(utteranceId: String) {
            finishPreview()
            speaking = false
            listener?.onError("系统 TTS 播放中断")
        }

        override fun onError(utteranceId: String, errorCode: Int) {
            finishPreview()
            speaking = false
            listener?.onError("系统 TTS 出错（$errorCode）")
        }
    }

    private fun finishPreview() {
        val callback = previewDone
        previewDone = null
        callback?.invoke()
    }

    /** 已提交给系统队列的下标（不含），用来边播边补。 */
    private var queuedTo = 0

    /** 这一段队列说完了；再 resume 没意义，交给上层决定下一章。 */
    @Volatile
    private var drained = false

    /** 试听那句说完要回调谁（面板上的按钮状态）。 */
    private var previewDone: (() -> Unit)? = null

    /** 从 from 段（段内偏移 offset）补到 until，返回实际排进去的段数。 */
    private fun fill(from: Int, offset: Int, until: Int, mode: Int): Int {
        val engine = tts ?: return 0
        var index = from
        var inFlight = 0
        val limit = minOf(segments.size, until)
        while (index < limit && inFlight < QUEUE_WINDOW) {
            val full = segments[index].text
            val text = if (index == from && offset > 0) full.substring(offset.coerceIn(0, full.length)) else full
            if (text.isNotBlank()) {
                val queueMode = if (inFlight == 0) mode else TextToSpeech.QUEUE_ADD
                if (engine.speak(text, queueMode, null, idOf(index)) != TextToSpeech.SUCCESS) {
                    queuedTo = index
                    listener?.onError("系统 TTS 拒绝朗读")
                    return inFlight
                }
                inFlight++
            }
            index++
        }
        queuedTo = index
        return inFlight
    }

    private fun idOf(index: Int) = "seg-$index"

    private fun indexOf(utteranceId: String): Int? =
        utteranceId.removePrefix("seg-").toIntOrNull()?.takeIf { it in segments.indices }

    private companion object {
        const val ACTION_TTS_SERVICE = "android.intent.action.TTS_SERVICE"
        const val PREVIEW_ID = "preview"

        /** 系统队列自己会排队，这里只保持眼前有这么几段。 */
        const val QUEUE_WINDOW = 6
        const val KEEP_AHEAD = 3
    }
}
