package com.pxl.txt2voice

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pxl.txt2voice.data.SpeechEngine
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 整条链路（导入 → 引擎 → 手机自带 TTS）在真机上的走通验证。 */
@RunWith(AndroidJUnit4::class)
class NarratorSystemModeInstrumentedTest {

    private val sample = """
        第一章 山风
        他站在山口，风把衣角吹得笔直。
        远处的云压得很低，像要落下来。
        有人说山那边还有路，他没有回答。
        只是把背包带又紧了紧，继续往上走。
        天黑之前，他必须翻过这道梁。

        第二章 夜路
        山路在脚下的碎石里延伸出去。
        月亮出来时，他看见了第一盏灯。
        灯下面是一座很小的村子。
        狗叫了两声，又安静下来。
        他朝灯走去，脚步比白天更稳。
    """.trimIndent()

    @Test
    fun handsOverToTheNextChapterWhenThisOneEnds() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        // 章节至少要 60 字才会被切出来（ChapterParser.MIN_CHAPTER_CHARS），所以每章写四句
        val tiny = buildString {
            append("第一章 短\n")
            append("第一句很短，但已经足够被认成一章。\n")
            append("第二句也不短，山口的风一直没停过。\n")
            append("第三句说完，天就慢慢暗下来了。\n")
            append("第四句是本章的最后一句，很短。\n\n")
            append("第二章 也短\n")
            append("换了章节，第一句讲的是夜路。\n")
            append("第二句里月亮出来了，照亮碎石。\n")
            append("第三句看见远处有一盏灯。\n")
            append("第四句他朝灯走去，这一章就完了。\n")
        }
        val file = File(ctx.cacheDir, "tiny-sample.txt").apply { writeText(tiny) }
        val entry = AppContainer.books.import(Uri.fromFile(file))
        assertTrue("样例没被切成两章：${entry.chapters.map { it.title }}", entry.chapters.size >= 2)
        AppContainer.settings.patch {
            it.copy(speechEngine = SpeechEngine.SYSTEM, autoNextChapter = true, systemEnginePackage = "", systemVoice = "")
        }
        val narrator = AppContainer.narrator
        narrator.open(entry.book.id, 0, 0, autoPlay = true)

        val trace = StringBuilder()
        val st = kotlinx.coroutines.withTimeoutOrNull(210_000L) {
            while (true) {
                val current = narrator.state.value
                trace.append("c${current.chapterIndex}/s${current.segmentIndex}(${current.segmentCount})${if (current.playing) "P" else "-"}${current.error ?: ""} ")
                if (current.chapterIndex >= 1) return@withTimeoutOrNull current
                if (current.error != null) return@withTimeoutOrNull current
                delay(2_000)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        narrator.stop()
        AppContainer.books.remove(entry.book.id)
        file.delete()

        assertTrue("没有自动接到下一章：$st / $trace", st != null && st.chapterIndex >= 1 && st.error == null)
    }

    @Test
    fun stopsAfterTheChosenNumberOfChapters() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val body = "山口的风一直没停，雪粒子打在脸上生疼，他索性把围巾又绕了一圈。"
        val three = (1..3).joinToString("\n\n") { "第${"一二三"[it - 1]}章 片段\n$body\n$body" }
        val file = File(ctx.cacheDir, "sleep-sample.txt").apply { writeText(three) }
        val entry = AppContainer.books.import(Uri.fromFile(file))
        assertTrue("样例没切成三章：${entry.chapters.map { it.title }}", entry.chapters.size >= 3)
        AppContainer.settings.patch {
            it.copy(speechEngine = SpeechEngine.SYSTEM, autoNextChapter = true, systemEnginePackage = "", systemVoice = "")
        }
        val narrator = AppContainer.narrator
        narrator.open(entry.book.id, 0, 0, autoPlay = true)
        narrator.sleepAfterChapters(2)

        val stopped = kotlinx.coroutines.withTimeoutOrNull(240_000L) {
            while (true) {
                val cur = narrator.state.value
                if (cur.chapterIndex >= 2 || cur.error != null) break
                if (cur.reachedChapterEnd && !cur.playing && !cur.buffering) return@withTimeoutOrNull cur
                delay(1_000)
            }
            narrator.state.value
        }
        narrator.stop()
        AppContainer.books.remove(entry.book.id)
        file.delete()

        val st = stopped ?: error("两章内没有停下来：${narrator.state.value}")
        assertTrue("两章之后应该停在第二章：c${st.chapterIndex}", st.chapterIndex == 1)
        assertTrue("停下后还在播：${st.playing}/${st.buffering}", !st.playing && !st.buffering)
        assertTrue("没记为章节读完", st.reachedChapterEnd)
    }

    @Test
    fun switchingEngineSilencesTheOldOneAtOnce() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val file = File(ctx.cacheDir, "switch-sample.txt").apply { writeText(sample) }
        val entry = AppContainer.books.import(Uri.fromFile(file))
        AppContainer.settings.patch {
            it.copy(speechEngine = SpeechEngine.SYSTEM, systemEnginePackage = "", systemVoice = "")
        }
        val narrator = AppContainer.narrator
        narrator.open(entry.book.id, 0, 0, autoPlay = true)
        val started = kotlinx.coroutines.withTimeoutOrNull(40_000L) {
            while (true) {
                if (narrator.state.value.playing) break
                delay(300)
            }
            true
        }
        checkNotNull(started) { "系统引擎没开始朗读：${narrator.state.value.error}" }

        // 换成内置标贝：系统引擎必须立刻闭嘴，不能两边一起响
        AppContainer.settings.patch { it.copy(speechEngine = SpeechEngine.LOCAL) }
        narrator.revoice()
        val silenced = kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            while (true) {
                if (!AppContainer.systemTts.isSpeaking()) break
                delay(150)
            }
            true
        }
        narrator.stop()
        AppContainer.books.remove(entry.book.id)
        file.delete()

        assertTrue("切引擎后系统 TTS 还在出声", silenced != null)
    }

    @Test
    fun readsAloudWithTheSystemEngine() = runBlocking {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val file = File(ctx.cacheDir, "sys-sample.txt").apply { writeText(sample) }
        val entry = AppContainer.books.import(Uri.fromFile(file))
        assertTrue("章节没被切出来", entry.chapters.size >= 2)

        AppContainer.settings.patch {
            it.copy(speechEngine = SpeechEngine.SYSTEM, systemEnginePackage = "", systemVoice = "")
        }
        val narrator = AppContainer.narrator
        narrator.open(entry.book.id, 0, 0, autoPlay = true)

        var played = false
        var advanced = false
        var error: String? = null
        repeat(90) {
            val st = narrator.state.value
            error = st.error ?: error
            if (st.playing) played = true
            if (st.paraIndex > 0 || st.segmentIndex > 0) advanced = true
            if (played && advanced) return@repeat
            delay(400)
        }
        narrator.stop()
        AppContainer.books.remove(entry.book.id)
        file.delete()

        assertTrue("系统引擎没有开始朗读（error=$error）", played)
        assertTrue("朗读位置没有前进（error=$error）", advanced)
        assertTrue("朗读过程报错：$error", error == null)
    }
}
