package com.pxl.txt2voice.data

/**
 * 从整本 TXT 里推断章节结构。
 *
 * 优先级：强规则（第X章 / Chapter N / 楔子等特殊标题）→ 弱规则（1.xxx / 【xxx】，需编号单调递增）
 * → 兜底按篇幅切分，保证任何小说都能得到可用的章节列表。
 */
object ChapterParser {

    private const val MAX_TITLE_LEN = 40
    private const val MIN_CHAPTER_CHARS = 60
    private val FALLBACK_CHUNK = 4000

    private val CN_NUM = "[0-9０-９一二三四五六七八九十百千万零〇两壹贰叁肆伍陆柒捌玖拾佰仟]{1,12}"

    private val reStrong = Regex("^第\\s*$CN_NUM\\s*[章回节卷篇折幕话](\\s*[:：、.·\\-—_\\s]?.{0,$MAX_TITLE_LEN})?$")
    private val reEnglish = Regex("(?i)^(chapter|section|part|episode)\\s+\\d+.{0,$MAX_TITLE_LEN}$")
    private val reSpecial = Regex(
        "^(楔子|序章|序言|自序|引子|前言|题记|卷首语|尾声|终章|大结局|完结感言|后记|附录|番外(?:篇)?(?:\\s*\\S{0,16})?)" +
            "\\s*[:：、.·\\-—_\\s]?.{0,24}$"
    )
    private val reWeakNumbered = Regex("^\\s*(\\d{1,4})\\s*[、.．)）,，:：-]\\s*\\S.{0,$MAX_TITLE_LEN}$")
    private val reWeakBracket = Regex("^[【\\[(（《]{1}[^】\\])）》]{1,$MAX_TITLE_LEN}[】\\])）》]{1}$")

    private enum class Kind { STRONG, EN, SPECIAL, WEAK_NUM, WEAK_BRACKET }

    private data class Hit(val title: String, val start: Int, val kind: Kind, val number: Int)

    fun parse(text: String): List<Chapter> {
        val hits = scan(text)
        val strong = hits.filter { it.kind == Kind.STRONG || it.kind == Kind.EN || it.kind == Kind.SPECIAL }
        val weak = hits.filter { it.kind == Kind.WEAK_NUM || it.kind == Kind.WEAK_BRACKET }

        val chosen: List<Hit> = when {
            strong.size >= 3 -> dedupe(text, strong)
            weak.size >= 6 && monotonicallyIncreasing(weak) -> dedupe(text, weak)
            strong.size >= 1 -> dedupe(text, strong)
            weak.size >= 3 && monotonicallyIncreasing(weak) -> dedupe(text, weak)
            else -> emptyList()
        }

        if (chosen.isEmpty()) return splitByLength(text)
        return build(text, chosen)
    }

    private fun scan(text: String): List<Hit> {
        val hits = ArrayList<Hit>()
        var lineStart = 0
        while (lineStart <= text.length) {
            val nl = text.indexOf('\n', lineStart)
            val lineEnd = if (nl < 0) text.length else nl
            val raw = text.substring(lineStart, lineEnd)
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty() && trimmed.length <= MAX_TITLE_LEN + 12) {
                classify(trimmed)?.let { hits.add(it.copy(start = lineStart)) }
            }
            if (nl < 0) break
            lineStart = nl + 1
        }
        return hits
    }

    private fun classify(line: String): Hit? {
        val compact = line.replace("\\s+".toRegex(), " ").trim()
        // 目录页里的条目形如 "第一章  title" 且带页码，交给后续去重处理
        if (reStrong.matches(compact)) {
            return Hit(compact, 0, Kind.STRONG, parseNumber(compact) ?: 0)
        }
        if (reEnglish.matches(compact)) {
            return Hit(compact, 0, Kind.EN, parseNumber(compact) ?: 0)
        }
        if (reSpecial.matches(compact) && compact.length <= 24) {
            return Hit(compact, 0, Kind.SPECIAL, 0)
        }
        reWeakNumbered.find(compact)?.let { m ->
            if (m.value == compact) {
                return Hit(compact, 0, Kind.WEAK_NUM, m.groupValues[1].toIntOrNull() ?: 0)
            }
        }
        if (reWeakBracket.matches(compact)) return Hit(compact, 0, Kind.WEAK_BRACKET, 0)
        return null
    }

    /** 同名标题只保留最后一次出现，避免把书前的目录列表当成章节。 */
    private fun dedupe(text: String, hits: List<Hit>): List<Hit> {
        val byTitle = LinkedHashMap<String, MutableList<Hit>>()
        hits.forEach { h -> byTitle.getOrPut(h.title) { ArrayList() }.add(h) }
        val picked = ArrayList<Hit>(hits.size)
        val headLimit = (text.length * 0.3).toInt()
        byTitle.values.forEach { group ->
            if (group.size > 1 && group.first().start < headLimit) {
                picked.add(group.last())
            } else {
                picked.addAll(group)
            }
        }
        return picked.sortedBy { it.start }
    }

    private fun monotonicallyIncreasing(hits: List<Hit>): Boolean {
        if (hits.size < 3) return false
        var bad = 0
        for (i in 1 until hits.size) {
            if (hits[i].number in 1..Int.MAX_VALUE && hits[i].number < hits[i - 1].number) bad++
        }
        return bad * 4 <= hits.size
    }

    private fun build(text: String, hits: List<Hit>): List<Chapter> {
        val chapters = ArrayList<Chapter>(hits.size + 1)
        val first = hits.first().start
        if (first > 0) {
            val preamble = text.substring(0, first).trim()
            if (preamble.length > 400) chapters.add(Chapter("开篇", 0, first))
        }
        hits.forEachIndexed { i, hit ->
            val end = if (i + 1 < hits.size) hits[i + 1].start else text.length
            if (end - hit.start >= MIN_CHAPTER_CHARS) {
                chapters.add(Chapter(cleanTitle(hit.title), hit.start, end))
            }
        }
        if (chapters.isEmpty()) return splitByLength(text)
        // 修正上一章节尾部与下一章开头之间的空隙
        return chapters.mapIndexed { i, c ->
            if (i + 1 < chapters.size) c.copy(end = chapters[i + 1].start) else c.copy(end = text.length)
        }
    }

    private fun cleanTitle(title: String): String = title.replace(Regex("\\s*[\\d　 ]{1,6}$"), "").trim()

    private val cnDigits = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '壹' to 1, '二' to 2, '贰' to 2, '两' to 2, '三' to 3, '叁' to 3,
        '四' to 4, '肆' to 4, '五' to 5, '伍' to 5, '六' to 6, '陆' to 6, '七' to 7, '柒' to 7,
        '八' to 8, '捌' to 8, '九' to 9, '玖' to 9,
    )

    private fun parseNumber(s: String): Int? {
        val m = Regex("([0-9０-９一二三四五六七八九十百千万零〇两壹贰叁肆伍陆柒捌玖拾佰仟]{1,12})").find(s) ?: return null
        val token = m.groupValues[1]
        val ascii = buildString {
            token.forEach { c ->
                append(if (c in '０'..'９') Char(c.code - '０'.code + '0'.code) else c)
            }
        }
        ascii.toIntOrNull()?.let { return it }
        return cnToNumber(token)
    }

    private fun cnToNumber(s: String): Int? {
        if (s.isEmpty()) return null
        var total = 0
        var section = 0
        var num = 0
        for (ch in s) {
            when {
                cnDigits.containsKey(ch) -> num = cnDigits[ch]!!
                ch == '十' || ch == '拾' -> { section += (if (num == 0) 1 else num) * 10; num = 0 }
                ch == '百' || ch == '佰' -> { section += (if (num == 0) 1 else num) * 100; num = 0 }
                ch == '千' || ch == '仟' -> { section += (if (num == 0) 1 else num) * 1000; num = 0 }
                ch == '万' -> { total += (section + num) * 10000; section = 0; num = 0 }
                else -> return null
            }
        }
        val value = total + section + num
        return if (value > 0) value else null
    }

    /** 没有任何章节特征时，按自然段累计篇幅切分，章节名用序号。 */
    private fun splitByLength(text: String): List<Chapter> {
        if (text.isBlank()) return listOf(Chapter("正文", 0, text.length))
        val bounds = ArrayList<Pair<Int, Int>>()
        var cursor = 0
        while (cursor < text.length && bounds.size < 20000) {
            var end = minOf(cursor + FALLBACK_CHUNK, text.length)
            if (end < text.length) {
                val breakAt = text.indexOf("\n\n", end - 400).takeIf { it in end..end + 800 }
                    ?: text.indexOf('\n', end).takeIf { it in end..end + 400 }
                if (breakAt != null) end = breakAt + 1
            }
            bounds.add(cursor to end)
            cursor = end
        }
        return bounds.mapIndexed { i, (s, e) -> Chapter("第 ${i + 1} 部分", s, e) }
    }
}
