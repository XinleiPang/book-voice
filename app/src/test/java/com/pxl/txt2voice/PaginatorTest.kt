package com.pxl.txt2voice

import com.pxl.txt2voice.data.Paragraph
import com.pxl.txt2voice.ui.reader.PageMetrics
import com.pxl.txt2voice.ui.reader.Paginator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginatorTest {

    private val metrics = PageMetrics(charsPerLine = 20, linesPerPage = 10)

    private fun paras(vararg texts: String) = texts.mapIndexed { i, t -> Paragraph(t, i) }

    @Test
    fun `pages keep paragraph order and cover everything exactly once`() {
        val source = paras(
            "第一段".repeat(30),
            "短句。",
            "第三段".repeat(60),
        )
        val pages = Paginator.paginate(source, metrics)
        assertTrue(pages.size > 1)

        val flattened = pages.flatMap { page -> page.chunks }
        // 同一段内的块必须按序、无缝衔接
        for (para in source.indices) {
            val pieces = flattened.filter { it.paraIndex == para }.sortedBy { it.from }
            assertEquals(0, pieces.first().from)
            assertEquals(source[para].text.length, pieces.last().to)
            for (i in 1 until pieces.size) assertEquals(pieces[i - 1].to, pieces[i].from)
        }
        // 段落顺序整体不回退
        val order = flattened.map { it.paraIndex }
        assertTrue(order.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun `a page never exceeds its line budget`() {
        val source = paras("这一段很长，".repeat(120))
        val pages = Paginator.paginate(source, metrics)
        pages.forEach { page ->
            val chars = page.chunks.sumOf { it.to - it.from }
            // 每行最多 charsPerLine 个宽度单位，允许一行的收尾误差
            assertTrue("单页 ${chars} 字超出预算", chars <= metrics.charsPerLine * metrics.linesPerPage + metrics.charsPerLine)
            assertTrue(page.chunks.isNotEmpty())
        }
    }

    @Test
    fun `short chapter fits one page`() {
        val source = paras("春风又绿江南岸。", "明月何时照我还。")
        val pages = Paginator.paginate(source, metrics)
        assertEquals(1, pages.size)
        assertEquals(2, pages.first().chunks.size)
        assertEquals(listOf(0, 1), pages.first().chunks.map { it.paraIndex })
    }

    @Test
    fun `unusable metrics degrade instead of throwing`() {
        val pages = Paginator.paginate(paras("任何文本"), PageMetrics(charsPerLine = 0, linesPerPage = 0))
        assertEquals(1, pages.size)
    }

    @Test
    fun `first paragraph of a page is recoverable from its chunks`() {
        val source = paras("甲".repeat(5), "乙".repeat(400), "丙".repeat(5))
        val pages = Paginator.paginate(source, metrics)
        assertTrue(pages.all { it.firstPara in source.indices })
        val touched = pages.flatMap { p -> p.chunks.map { it.paraIndex } }.toSet()
        assertEquals(source.indices.toSet(), touched)
    }
}
