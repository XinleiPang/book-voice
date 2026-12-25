package com.pxl.txt2voice

import com.pxl.txt2voice.data.ChapterParser
import com.pxl.txt2voice.data.Paragraphs
import com.pxl.txt2voice.data.TextCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterParserTest {

    private fun body(n: Int) = (1..n).joinToString("\n\n") { "这是第 $n 段正文内容，用来填充章节长度。" }

    @Test
    fun `chinese chapter titles`() {
        val text = buildString {
            append("书名：测试小说\n作者：某人\n\n")
            append("楔子\n").append(body(3)).append("\n\n")
            for (i in 1..12) {
                append("第${i}章 风起${i}\n").append(body(4)).append("\n\n")
            }
            append("番外 后记\n").append(body(5))
        }
        val chapters = ChapterParser.parse(text)
        assertTrue("识别到的章节太少: ${chapters.size}", chapters.size >= 13)
        assertTrue(chapters.any { it.title.startsWith("第5章") })
        assertTrue(chapters.last().title.startsWith("番外"))
        // 章节区间应覆盖全文且不重叠
        for (i in 1 until chapters.size) {
            assertEquals(chapters[i - 1].end, chapters[i].start)
        }
    }

    @Test
    fun `toc block is not mistaken for chapters`() {
        val text = buildString {
            append("目录\n")
            for (i in 1..8) append("第${i}章  title$i\n")
            append("\n")
            for (i in 1..8) {
                append("第${i}章  title$i\n").append(body(5)).append("\n\n")
            }
        }
        val chapters = ChapterParser.parse(text).filter { it.title.startsWith("第") }
        assertEquals(8, chapters.size)
    }

    @Test
    fun `numeric and english styles`() {
        val numeric = buildString {
            for (i in 1..20) append("$i、章节标题$i\n").append(body(4)).append("\n\n")
        }
        assertTrue(ChapterParser.parse(numeric).size >= 15)

        val english = buildString {
            for (i in 1..10) append("Chapter $i\n").append(body(4)).append("\n\n")
        }
        assertEquals(10, ChapterParser.parse(english).size)
    }

    @Test
    fun `fallback split when no markers`() {
        val text = (1..400).joinToString("\n") { "第${it}行没有章节标记的连续叙述内容，长度足够触发兜底切分逻辑。" }
        val chapters = ChapterParser.parse(text)
        assertTrue(chapters.isNotEmpty())
        assertTrue(chapters.size in 2..20)
    }

    @Test
    fun `encoding detection for gbk and utf8`() {
        val gbk = "第一章 测试".toByteArray(charset("GB18030"))
        assertEquals("GB18030", TextCodec.decode(gbk).charset)
        assertEquals("第一章 测试", TextCodec.decode(gbk).text)

        val bom = byteArrayOf(-17, -69, -65) + "第一章 测试".toByteArray()
        assertEquals("UTF-8", TextCodec.decode(bom).charset)
        assertEquals("第一章 测试", TextCodec.decode(bom).text)
    }

    @Test
    fun `paragraphs drop blanks and cap length`() {
        val block = "第一段\n\n   \n第二段内容\n" + "很".repeat(2000)
        val parts = Paragraphs.split(block, 0)
        assertEquals("第一段", parts[0].text)
        assertEquals("第二段内容", parts[1].text)
        assertTrue(parts.all { it.text.length <= 700 })
        assertTrue(parts.sumOf { it.text.length } >= 2000 + "第一段".length)
    }
}
