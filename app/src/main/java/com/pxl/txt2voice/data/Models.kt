package com.pxl.txt2voice.data

import kotlinx.serialization.Serializable

@Serializable
data class Book(
    val id: String,
    val title: String,
    val charset: String,
    val charCount: Int,
    val bytes: Long,
    val addedAt: Long,
    var lastChapter: Int = 0,
    var lastParagraph: Int = 0,
    var lastOpenedAt: Long = 0L,
)

@Serializable
data class Chapter(
    val title: String,
    val start: Int,
    val end: Int,
) {
    val length: Int get() = end - start
}

@Serializable
data class BookEntry(
    val book: Book,
    val chapters: List<Chapter>,
)

@Serializable
data class Library(val entries: List<BookEntry> = emptyList())

/** 章节内按行切分出来的自然段，供朗读与高亮使用。 */
data class Paragraph(val text: String, val offset: Int)

/** 一次朗读任务：一段拼接后的文本对应一段合成音频，pieces 记录回到自然段的映射。 */
data class Segment(
    val text: String,
    val pieces: List<Piece>,
) {
    data class Piece(val paraIndex: Int, val start: Int, val end: Int)

    /** 按播放进度（0..1）反推当前朗读的自然段序号，以及段内进度。 */
    fun locate(ratio: Float): Pair<Int, Float> {
        if (pieces.isEmpty()) return 0 to 0f
        val pos = (text.length * ratio.coerceIn(0f, 1f)).toInt().coerceAtMost(text.length - 1)
        val piece = pieces.firstOrNull { pos < it.end } ?: pieces.last()
        val span = (piece.end - piece.start).coerceAtLeast(1)
        return piece.paraIndex to ((pos - piece.start).toFloat() / span).coerceIn(0f, 1f)
    }
}
