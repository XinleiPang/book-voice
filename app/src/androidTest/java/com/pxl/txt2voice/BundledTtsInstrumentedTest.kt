package com.pxl.txt2voice

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pxl.txt2voice.tts.LocalModels
import com.pxl.txt2voice.tts.LocalTts
import com.pxl.txt2voice.tts.ModelStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 在真机/模拟器上验证内置模型链路：解压 → 加载 → 合成出可播放的 wav。
 *
 * 这一步只能实机跑：sherpa-onnx 是原生库，JVM 单测覆盖不到。
 */
@RunWith(AndroidJUnit4::class)
class BundledTtsInstrumentedTest {

    @Test
    fun everyBundledModelUnpacksAndSynthesizes() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ModelStore(ctx)
        val tts = LocalTts()
        val report = StringBuilder()

        LocalModels.all.forEach { model ->
            val prepared = store.prepare(model)
            assertTrue("${model.id} 解压失败: ${prepared.exceptionOrNull()?.message}", prepared.isSuccess)
            val out = File(ctx.cacheDir, "itest-${model.id}.wav")
            out.delete()
            val started = System.currentTimeMillis()
            val seconds = tts.synthesize(
                model = model,
                dir = store.dir(model),
                text = LocalModels.previewText,
                sid = 0,
                outFile = out,
            )
            val elapsed = System.currentTimeMillis() - started
            report.append("${model.id}=${seconds}s/${out.length() / 1024}KB/${elapsed}ms ")
            assertTrue("${model.id} 没有产出音频", seconds > 0)
            assertTrue("${model.id} wav 体积异常", out.length() > 8_000)
        }
        Log.i("Txt2Voice", "实机合成结果 $report")
        tts.release()
    }
}
