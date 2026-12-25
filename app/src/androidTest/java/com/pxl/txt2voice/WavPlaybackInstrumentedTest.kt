package com.pxl.txt2voice

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pxl.txt2voice.tts.LocalModels
import com.pxl.txt2voice.tts.LocalTts
import com.pxl.txt2voice.tts.ModelStore
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 确认 Media3 能把离线合成出来的 wav 真的播出去（位置会往前走）。 */
@RunWith(AndroidJUnit4::class)
class WavPlaybackInstrumentedTest {

    @Test
    fun media3AdvancesThroughSynthesizedWav() = runBlocking {
        val instr = InstrumentationRegistry.getInstrumentation()
        val ctx = instr.targetContext
        val model = LocalModels.default
        val store = ModelStore(ctx)
        assertTrue("模型未解压", store.prepare(model).isSuccess)

        val file = File(ctx.cacheDir, "playback-probe.wav")
        file.delete()
        val seconds = LocalTts().synthesize(
            model = model,
            dir = store.dir(model),
            text = LocalModels.previewText,
            sid = 0,
            outFile = file,
        )
        assertTrue("没有合成出音频", seconds > 0 && file.length() > 8_000)

        val holder = arrayOfNulls<ExoPlayer>(1)
        instr.runOnMainSync { holder[0] = ExoPlayer.Builder(ctx).build() }
        val player = holder[0]!!
        instr.runOnMainSync {
            player.setMediaItem(MediaItem.fromUri(file.toURI().toString()))
            player.prepare()
            player.playWhenReady = true
        }
        var best = 0L
        var duration = 0L
        repeat(40) {
            instr.runOnMainSync {
                best = maxOf(best, player.currentPosition)
                duration = player.contentDuration.coerceAtLeast(0L)
            }
            if (best > 800) return@repeat
            delay(250)
        }
        instr.runOnMainSync { player.release() }

        assertTrue("wav 时长解析异常: $duration ms", duration > 1_000)
        assertTrue("播放位置没有推进（best=$best ms, duration=$duration ms）", best > 800)
    }
}
