package com.pxl.txt2voice.tts

import com.pxl.txt2voice.data.Paragraph
import com.pxl.txt2voice.data.Segment

/**
 * 把自然段打包成适合一次流式合成的片段：太短的段落合并，太长的段落按句读切开。
 *
 * 每个片段记录它在拼接文本里的字符区间，播放时可按音频进度反推该高亮哪个自然段。
 */
object SegmentPlanner {

    /** 离线合成的建议粒度：短一段，首声更快，代价是段间多一点停顿。 */
    const val LOCAL_TARGET = 64
    const val LOCAL_HARD_MAX = 120
    const val LOCAL_MIN_ROOM = 30

    private val breaks = charArrayOf('。', '！', '？', '…', '；', '”', '』', '」')

    fun plan(
        paragraphs: List<Paragraph>,
        from: Int,
        target: Int = 320,
        hardMax: Int = 600,
        minRoom: Int = 80,
    ): List<Segment> {
        val segments = ArrayList<Segment>()
        val buffer = StringBuilder()
        val pieces = ArrayList<Segment.Piece>()

        fun flush() {
            if (buffer.isNotEmpty()) segments.add(Segment(buffer.toString(), pieces.toList()))
            buffer.setLength(0)
            pieces.clear()
        }

        for (i in from until paragraphs.size) {
            val raw = paragraphs[i].text
            var cursor = 0
            while (cursor < raw.length) {
                if (hardMax - buffer.length < minRoom) flush()
                val remaining = raw.length - cursor
                var take = minOf(hardMax - buffer.length, remaining)
                if (take < remaining) take = sentenceBreakNear(raw, cursor, cursor + take)
                if (take <= 0) take = minOf(remaining, target)

                if (buffer.isNotEmpty()) buffer.append('\n')
                val start = buffer.length
                buffer.append(raw, cursor, cursor + take)
                pieces.add(Segment.Piece(i, start, buffer.length))
                cursor += take

                if (buffer.length >= target) flush()
            }
        }
        flush()
        return segments
    }

    /** 在候选切点前半段之后寻找最近的句末标点，返回相对 from 的长度。 */
    private fun sentenceBreakNear(text: String, from: Int, until: Int): Int {
        var last = -1
        var i = from + (until - from) / 2
        while (i < until) {
            if (text[i] in breaks) last = i + 1
            i++
        }
        return if (last > from) last - from else until - from
    }
}
