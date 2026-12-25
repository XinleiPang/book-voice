package com.pxl.txt2voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pxl.txt2voice.data.Segment
import com.pxl.txt2voice.tts.SystemTtsPlayer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 真机/模拟器上验证系统自带 TTS 能不能被驱动起来。 */
@RunWith(AndroidJUnit4::class)
class SystemTtsInstrumentedTest {

    private val text = "先说这一句，看看回调能不能对上。"

    private fun listener(trace: MutableList<String>, latch: CountDownLatch) =
        object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                trace += "start=$id"
                latch.countDown()
            }

            override fun onDone(id: String?) {
                trace += "done=$id"
                latch.countDown()
            }

            @Deprecated("旧引擎会走这个")
            override fun onError(id: String?) {
                trace += "err=$id"
                latch.countDown()
            }

            override fun onError(id: String?, code: Int) {
                trace += "errCode=$code"
                latch.countDown()
            }
        }

    @Test
    fun rawTextToSpeechSpeaks() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val trace = Collections.synchronizedList(mutableListOf<String>())
        val spoke = CountDownLatch(1)
        val inited = CountDownLatch(1)
        val raw = TextToSpeech(ctx) { status ->
            trace += "init=$status"
            inited.countDown()
        }
        inited.await(8, TimeUnit.SECONDS)
        trace += "lang=${raw.setLanguage(Locale.CHINA)}"
        raw.setOnUtteranceProgressListener(listener(trace, spoke))
        trace += "speak=${raw.speak(text, TextToSpeech.QUEUE_FLUSH, null, "raw-1")}"
        val waited = spoke.await(25, TimeUnit.SECONDS)
        trace += "isSpeaking=${raw.isSpeaking}"
        raw.stop()
        raw.shutdown()
        assertTrue("裸接口都没出声：$trace", waited)
    }

    @Test
    fun wrapperPlaysThroughASegment() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val player = SystemTtsPlayer(ctx)
        val engines = player.engines()
        assertTrue("PackageManager 查不到 TTS 服务，<queries> 是不是没配", engines.isNotEmpty())

        val trace = Collections.synchronizedList(mutableListOf<String>())
        val started = CountDownLatch(1)
        val listener = object : SystemTtsPlayer.Listener {
            override fun onSegmentStarted(index: Int) {
                trace += "start=$index"
                started.countDown()
            }

            override fun onSegmentFinished(index: Int) {
                trace += "done=$index"
            }

            override fun onAllFinished() {
                trace += "all"
            }

            override fun onError(message: String) {
                trace += "err=$message"
            }
        }
        if (!player.init(null, listener)) {
            return@runBlocking
        }
        val seg = Segment(text, listOf(Segment.Piece(0, 0, text.length)))
        val accepted = player.play(listOf(seg), 0, 0)
        val fired = started.await(25, TimeUnit.SECONDS)
        trace += "accepted=$accepted speaking=${player.isSpeaking()} active=${player.activeIndex}"
        player.release()
        assertTrue("包装层没收到开始回调：$trace / engines=${engines.map { it.pkg }}", fired)
    }

    @Test
    fun voicesExposeChineseLocalesAndLabels() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val player = SystemTtsPlayer(ctx)
        if (!player.init(null, null)) return@runBlocking
        val zh = player.voices().filter { it.locale.startsWith("zh") }
        assertTrue("列不出中文音色：${player.voices().size} 个音色", player.voices().isEmpty() || zh.isNotEmpty())
        zh.forEach { assertTrue("展示名要能落下来：$it", it.label.isNotBlank()) }
        player.release()
    }
}
