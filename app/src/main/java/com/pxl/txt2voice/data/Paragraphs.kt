package com.pxl.txt2voice.data

/** 章节正文 → 自然段。优先按空行分段，没有空行时按行分段，超长行再按句号拆分。 */
object Paragraphs {

    private const val MAX_PARA = 700
    private val sentenceEnd = charArrayOf('。', '！', '？', '…', '；', '”', '』', '」')

    fun split(block: String, baseOffset: Int): List<Paragraph> {
        val out = ArrayList<Paragraph>()
        var cursor = 0
        while (cursor < block.length) {
            val nl = block.indexOf('\n', cursor)
            val lineEnd = if (nl < 0) block.length else nl
            val line = block.substring(cursor, lineEnd)
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) {
                if (trimmed.length <= MAX_PARA) {
                    out.add(Paragraph(trimmed, baseOffset + cursor + leadingSpaces(line)))
                } else {
                    var rest = trimmed
                    var restOffset = baseOffset + cursor + leadingSpaces(line)
                    while (rest.length > MAX_PARA) {
                        val cut = breakPoint(rest)
                        out.add(Paragraph(rest.substring(0, cut), restOffset))
                        restOffset += cut
                        rest = rest.substring(cut)
                    }
                    out.add(Paragraph(rest, restOffset))
                }
            }
            if (nl < 0) break
            cursor = nl + 1
        }
        return out
    }

    private fun leadingSpaces(line: String): Int {
        var i = 0
        while (i < line.length && (line[i] == ' ' || line[i] == '	' || line[i] == '　')) i++
        return i
    }

    /** 在 MAX_PARA 附近找最近的句末标点断开，避免把一句话切成两半。 */
    private fun breakPoint(s: String): Int {
        val from = MAX_PARA / 2
        var last = -1
        for (i in from until minOf(MAX_PARA + 200, s.length)) {
            if (s[i] in sentenceEnd) last = i + 1
        }
        return if (last > 0) last else MAX_PARA
    }
}
