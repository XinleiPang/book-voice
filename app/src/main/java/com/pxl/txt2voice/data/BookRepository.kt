package com.pxl.txt2voice.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 小说库：导入时把 TXT 复制到应用私有目录并保存章节偏移，
 * 之后所有阅读与朗读都从这份副本读取，不再依赖 SAF 授权。
 */
class BookRepository(private val ctx: Context) {

    private val booksDir = File(ctx.filesDir, "books").apply { mkdirs() }
    private val libraryFile = File(ctx.filesDir, "library.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val writeMutex = Mutex()

    private val _library = MutableStateFlow<List<BookEntry>>(emptyList())
    val library: StateFlow<List<BookEntry>> = _library.asStateFlow()

    @Volatile
    private var loaded = false

    private val textCache = LruMap<String, String>(1)
    private val paraCache = LruMap<String, List<Paragraph>>(16)

    suspend fun ensureLoaded() {
        if (loaded) return
        val entries = withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString<Library>(libraryFile.readText()).entries }
                .getOrDefault(emptyList())
        }
        _library.value = entries
        loaded = true
    }

    fun entry(bookId: String): BookEntry? = _library.value.firstOrNull { it.book.id == bookId }

    fun chapters(bookId: String): List<Chapter> = entry(bookId)?.chapters ?: emptyList()

    suspend fun import(uri: Uri): BookEntry = withContext(Dispatchers.IO) {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法读取所选文件")
        if (bytes.isEmpty()) error("文件是空的")

        val decoded = TextCodec.decode(bytes)
        val text = decoded.text
        val chapters = ChapterParser.parse(text)
        val displayName = queryName(uri) ?: "未命名小说"
        val title = pickTitle(displayName.removeSuffix(".txt").trim(), text)
        val id = UUID.randomUUID().toString().replace("-", "")

        File(booksDir, "$id.txt").writeText(text)

        val entry = BookEntry(
            book = Book(
                id = id,
                title = title,
                charset = decoded.charset,
                charCount = text.length,
                bytes = bytes.size.toLong(),
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = System.currentTimeMillis(),
            ),
            chapters = chapters,
        )
        _library.value = listOf(entry) + _library.value
        persist()
        entry
    }

    suspend fun remove(bookId: String) = withContext(Dispatchers.IO) {
        File(booksDir, "$bookId.txt").delete()
        synchronized(textCache) { textCache.remove(bookId) }
        paraCache.keys.filter { it.startsWith("$bookId:") }.forEach { paraCache.remove(it) }
        _library.value = _library.value.filter { it.book.id != bookId }
        persist()
    }

    suspend fun setProgress(bookId: String, chapter: Int, paragraph: Int) = withContext(Dispatchers.IO) {
        val current = _library.value.toMutableList()
        val idx = current.indexOfFirst { it.book.id == bookId }
        if (idx < 0) return@withContext
        val updated = current[idx].copy(
            book = current[idx].book.copy(
                lastChapter = chapter,
                lastParagraph = paragraph,
                lastOpenedAt = System.currentTimeMillis(),
            )
        )
        current[idx] = updated
        _library.value = current
        persist()
    }

    /** 改书名：只动元数据，正文副本与章节索引不变。 */
    suspend fun rename(bookId: String, title: String) = withContext(Dispatchers.IO) {
        val name = title.trim().take(60)
        if (name.isEmpty()) return@withContext
        val current = _library.value.toMutableList()
        val idx = current.indexOfFirst { it.book.id == bookId }
        if (idx < 0) return@withContext
        current[idx] = current[idx].copy(book = current[idx].book.copy(title = name))
        _library.value = current
        persist()
    }

    fun text(bookId: String): String = synchronized(textCache) {
        textCache[bookId] ?: File(booksDir, "$bookId.txt").let { file ->
            val value = if (file.exists()) file.readText() else ""
            textCache[bookId] = value
            value
        }
    }

    fun paragraphs(bookId: String, chapter: Chapter): List<Paragraph> {
        val key = "$bookId:${chapter.start}"
        synchronized(paraCache) { paraCache[key] }?.let { return it }
        val full = text(bookId)
        val from = chapter.start.coerceIn(0, full.length)
        val to = chapter.end.coerceIn(from, full.length)
        val result = Paragraphs.split(full.substring(from, to), from)
        synchronized(paraCache) { paraCache[key] = result }
        return result
    }

    private suspend fun persist() = writeMutex.withLock {
        runCatching {
            val tmp = File(ctx.filesDir, "library.json.tmp")
            tmp.writeText(json.encodeToString(Library(_library.value)))
            if (libraryFile.exists()) libraryFile.delete()
            tmp.renameTo(libraryFile)
        }
    }

    private fun queryName(uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun pickTitle(fileName: String, text: String): String {
        val generic = fileName.isBlank() ||
            fileName.matches(Regex("^(未命名|新建|文本|文档|txt|text|noname|untitled).*", RegexOption.IGNORE_CASE))
        if (!generic && fileName.length in 1..40) return fileName
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return when {
            firstLine.length in 1..30 -> firstLine
            fileName.isNotBlank() -> fileName
            else -> "未命名小说"
        }
    }

    private class LruMap<K, V>(private val max: Int) : LinkedHashMap<K, V>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > max
    }

    companion object {
        fun sizeLabel(bytes: Long): String = when {
            bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        }

        fun dateLabel(millis: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
    }
}
