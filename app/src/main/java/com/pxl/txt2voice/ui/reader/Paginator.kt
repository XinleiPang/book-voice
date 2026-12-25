package com.pxl.txt2voice.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import com.pxl.txt2voice.data.Paragraph
import kotlin.math.ceil

/** 页面上的一个文本块：自然段 paraIndex 的 [from, to) 区间。 */
data class PageChunk(val paraIndex: Int, val from: Int, val to: Int)

/** 一屏内容，按顺序由若干 chunk 拼成。 */
data class Page(val chunks: List<PageChunk>) {
    val firstPara: Int get() = chunks.firstOrNull()?.paraIndex ?: 0
}

/**
 * 版面尺寸估算参数。
 *
 * 中文一个字约等于一个 em 宽，西文/数字按 0.55 个 em 计，据此把字符数折算成行宽。
 */
data class PageMetrics(val charsPerLine: Int, val linesPerPage: Int) {
    val usable: Boolean get() = charsPerLine >= 12 && linesPerPage >= 3
}

@Composable
fun rememberPageMetrics(
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    fontScale: Float,
    horizontalPaddingDp: Float = 22f,
    verticalPaddingDp: Float = 44f,
): PageMetrics {
    val density = LocalDensity.current.density
    val fontPx = 17.5f * fontScale * density
    val linePx = 31f * fontScale * density
    val textWidth = viewportWidthPx - horizontalPaddingDp * density * 2f
    val textHeight = viewportHeightPx - verticalPaddingDp * density
    if (fontPx <= 0f || textWidth <= 0f || textHeight <= 0f) return PageMetrics(0, 0)
    return PageMetrics(
        charsPerLine = (textWidth / fontPx).toInt(),
        linesPerPage = (textHeight / linePx).toInt(),
    )
}

private const val CJK_START = 0x2E80
private const val PARAGRAPH_GAP = 0.7

/** 视觉宽度：CJK 记 1，其它记 0.55（约等宽比例，够分页用）。 */
private fun visualWidth(text: String, from: Int, until: Int): Double {
    var sum = 0.0
    var i = from
    while (i < until) {
        val c = text[i]
        sum += if (c.code in CJK_START..0x9FFF || c.code in 0x3000..0x303F || c.code in 0xFF00..0xFFEF) 1.0 else 0.55
        i++
    }
    return sum
}

/**
 * 把整章正文按版面切成页面。
 *
 * 段落可以在页中被切开，段落内部不会跨页留下不足一行的碎段（除非整段本身就超过一页）。
 */
object Paginator {

    fun paginate(paragraphs: List<Paragraph>, metrics: PageMetrics): List<Page> {
        if (paragraphs.isEmpty()) return emptyList()
        if (!metrics.usable) return listOf(Page(listOf(PageChunk(0, 0, 1))))

        val pages = ArrayList<Page>()
        var chunks = ArrayList<PageChunk>()
        var usedLines = 0.0

        fun flush() {
            if (chunks.isNotEmpty()) {
                pages.add(Page(chunks.toList()))
                chunks = ArrayList()
            }
            usedLines = 0.0
        }

        paragraphs.forEachIndexed { index, paragraph ->
            val text = paragraph.text
            if (text.isEmpty()) return@forEachIndexed
            if (chunks.isNotEmpty() && usedLines + PARAGRAPH_GAP > metrics.linesPerPage) flush()
            if (chunks.isNotEmpty()) usedLines += PARAGRAPH_GAP

            var cursor = 0
            while (cursor < text.length) {
                val room = metrics.linesPerPage - usedLines
                if (room < 1.0) {
                    flush()
                    continue
                }
                val end = fitEnd(text, cursor, room * metrics.charsPerLine)
                if (end <= cursor) break
                chunks.add(PageChunk(index, cursor, end))
                usedLines += ceil(visualWidth(text, cursor, end) / metrics.charsPerLine)
                cursor = end
            }
        }
        flush()
        return pages.ifEmpty { listOf(Page(listOf(PageChunk(0, 0, paragraphs.first().text.length)))) }
    }

    /** 从 from 开始吃进不超过 budget 个「字宽」的内容，返回结束下标（不含）。 */
    private fun fitEnd(text: String, from: Int, budget: Double): Int {
        var width = 0.0
        var i = from
        var cut = from
        while (i < text.length) {
            val c = text[i]
            val unit = if (c.code >= CJK_START) 1.0 else 0.55
            if (width + unit > budget) break
            width += unit
            cut = i + 1
            // 优先在词/句的自然边界收尾：CJK 逐字即可，西文在空格处断开
            if (c == ' ' && width > budget * 0.82) break
            i++
        }
        return if (cut > from) cut else (from + 1).coerceAtMost(text.length)
    }
}
