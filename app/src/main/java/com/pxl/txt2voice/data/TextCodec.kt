package com.pxl.txt2voice.data

import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** 中文 TXT 常见编码自动识别：BOM 优先，其次严格 UTF-8，最后回落到 GB18030。 */
object TextCodec {

    private val ZERO_WIDTH_BOM: Char = Char(0xFEFF)

    data class Decoded(val text: String, val charset: String)

    fun decode(bytes: ByteArray): Decoded {
        val b0 = head(bytes, 0)
        val b1 = head(bytes, 1)
        val b2 = head(bytes, 2)
        when {
            bytes.size >= 3 && b0 == 0xEF && b1 == 0xBB && b2 == 0xBF ->
                return normalize(String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8), "UTF-8")

            bytes.size >= 2 && b0 == 0xFF && b1 == 0xFE ->
                return normalize(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE), "UTF-16LE")

            bytes.size >= 2 && b0 == 0xFE && b1 == 0xFF ->
                return normalize(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE), "UTF-16BE")
        }

        if (decodeStrict(bytes, StandardCharsets.UTF_8) != null) {
            return normalize(String(bytes, StandardCharsets.UTF_8), "UTF-8")
        }
        for (name in listOf("GB18030", "GBK", "BIG5")) {
            val cs = safeCharset(name) ?: continue
            decodeStrict(bytes, cs)?.let { return normalize(it, name) }
        }
        return normalize(String(bytes, StandardCharsets.ISO_8859_1), "ISO-8859-1")
    }

    private fun head(bytes: ByteArray, index: Int): Int =
        if (index < bytes.size) bytes[index].toInt() and 0xFF else -1

    private fun normalize(text: String, charset: String): Decoded {
        val cleaned = text
            .trimStart(ZERO_WIDTH_BOM)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("　　", "  ")
        return Decoded(cleaned, charset)
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    private fun safeCharset(name: String): Charset? = try {
        Charset.forName(name)
    } catch (e: Exception) {
        null
    }
}
