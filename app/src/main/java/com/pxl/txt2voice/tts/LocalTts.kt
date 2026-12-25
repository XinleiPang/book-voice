package com.pxl.txt2voice.tts

import android.util.Log
import java.io.File
import com.k2fsa.sherpa.onnx.OfflineTts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.os.SystemClock

/**
 * 离线合成引擎的进程级持有者。
 *
 * 模型加载要几秒（权重 50–160 MB 常驻内存），所以只在切模型或退出时释放；
 * 原生接口不是并发安全的，所有调用串到一个锁上。
 */
class LocalTts {

    private companion object {
        const val TAG = "Txt2Voice"
    }

    private val mutex = Mutex()
    private var tts: OfflineTts? = null
    private var loadedId: String = ""

    val loadedModelId: String get() = loadedId

    /** 预热：进入阅读页时提前加载，真正合成时就不用等。 */
    suspend fun warm(model: LocalModel, dir: File) = withContext(Dispatchers.IO) {
        mutex.withLock { ensureLocked(model, dir) }
        Unit
    }

    /**
     * 合成一段文本并写成 wav。返回生成的音频时长（秒），0 表示没有产出。
     *
     * wav 是 16-bit 单声道，Media3 直接播放；相比 mp3 省去编码开销，缓存由调用方管理。
     */
    suspend fun synthesize(
        model: LocalModel,
        dir: File,
        text: String,
        sid: Int,
        outFile: File,
    ): Long = withContext(Dispatchers.IO) {
        mutex.withLock {
            val engine = ensureLocked(model, dir)
            val started = SystemClock.elapsedRealtime()
            val audio = engine.generate(text = text, sid = sid, speed = 1.0f)
            Log.d(TAG, "合成 ${text.length} 字 → ${audio.sampleRate}Hz 用时 ${SystemClock.elapsedRealtime() - started}ms")
            if (audio.samples.isEmpty()) return@withLock 0L
            val part = File(outFile.parentFile, outFile.name + ".part")
            val saved = runCatching { audio.save(part.absolutePath) }.getOrDefault(false)
            val seconds = audio.samples.size.toLong() / audio.sampleRate.coerceAtLeast(1)
            if (!saved || part.length() < 1024) {
                part.delete()
                return@withLock 0L
            }
            outFile.delete()
            if (!part.renameTo(outFile)) {
                part.copyTo(outFile, overwrite = true)
                part.delete()
            }
            seconds
        }
    }

    /** 换模型或权重被清理时调用，把上一份权重从内存里放掉。 */
    suspend fun release() = withContext(Dispatchers.IO) {
        mutex.withLock { unloadLocked() }
    }

    /** 重新下载完同一个模型后强制重建原生实例。 */
    suspend fun reload(model: LocalModel, dir: File) = withContext(Dispatchers.IO) {
        mutex.withLock {
            unloadLocked()
            ensureLocked(model, dir)
        }
        Unit
    }

    private fun unloadLocked() {
        runCatching { tts?.release() }
        tts = null
        loadedId = ""
    }

    private fun ensureLocked(model: LocalModel, dir: File): OfflineTts {
        tts?.let { if (loadedId == model.id) return it }
        runCatching { tts?.release() }
        tts = null
        Log.i(TAG, "加载模型 ${model.id} threads=${model.threads}")
        val config = LocalModels.configFor(model, dir)
        val engine = OfflineTts(config = config)
        Log.i(TAG, "模型 ${model.id} 就绪 sampleRate=${engine.sampleRate()} speakers=${engine.numSpeakers()}")
        tts = engine
        loadedId = model.id
        return engine
    }
}
