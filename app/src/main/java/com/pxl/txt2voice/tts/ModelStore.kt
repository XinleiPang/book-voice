package com.pxl.txt2voice.tts

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class UnpackProgress(
    val modelId: String,
    val doneBytes: Long,
    val totalBytes: Long,
    val current: String,
) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
    val doneMB: Int get() = (doneBytes / 1048576).toInt()
    val totalMB: Int get() = (totalBytes / 1048576).toInt()
}

/**
 * 权重内置在安装包里，这里负责把它们从 assets 铺到 filesDir。
 *
 * 推理引擎要的是真实文件路径（onnxruntime 需要随机访问），APK 内的条目不能直接用，
 * 所以首次用到时解压一次；已存在且大小一致的文件跳过，中途被杀下次继续。
 */
class ModelStore(private val ctx: Context) {

    private val root = File(ctx.filesDir, "models").apply { mkdirs() }

    // 引擎预热和设置页可能同时触发解压，串行才不会写到同一个 .part
    private val ioMutex = Mutex()

    private val _progress = MutableStateFlow<UnpackProgress?>(null)
    val progress: StateFlow<UnpackProgress?> = _progress.asStateFlow()

    fun dir(model: LocalModel): File = File(root, model.id)

    fun installed(model: LocalModel): Boolean {
        val dir = dir(model)
        if (!File(dir, ".ready").isFile) return false
        return model.required.all { File(dir, it).length() > 0 }
    }

    /** 幂等：已铺好就直接返回，缺哪个补哪个。 */
    suspend fun prepare(model: LocalModel): Result<File> = withContext(Dispatchers.IO) {
        ioMutex.withLock { prepareLocked(model) }
    }

    private suspend fun prepareLocked(model: LocalModel): Result<File> {
        val dir = dir(model).apply { mkdirs() }
        val base = "models/${model.id}"
        val entries = runCatching { listAssets(base) }.getOrDefault(emptyList())
        if (entries.isEmpty()) {
            return Result.failure(IllegalStateException("安装包里没有 $base 的模型文件"))
        }

        Log.i("Txt2Voice", "解压 ${model.id}: ${entries.size} 个内置文件")
        val sizes = entries.associateWith { assetLength(it) }
        val total = sizes.values.sumOf { it }
        val done = AtomicLong(0L)
        _progress.value = UnpackProgress(model.id, 0, total, "准备中")
        try {
            for (name in entries) {
                currentCoroutineContext().ensureActive()
                val rel = name.removePrefix("$base/")
                val target = File(dir, rel).apply { parentFile?.mkdirs() }
                val expected = sizes[name] ?: 0L
                if (expected > 0 && target.length() == expected) {
                    done.addAndGet(expected)
                    continue
                }
                val part = File(target.parentFile, target.name + ".part")
                val copied = runCatching {
                    target.delete()
                    ctx.assets.open(name).use { input ->
                        part.outputStream().use { input.copyTo(it, 256 * 1024) }
                    }
                    part.length()
                }.getOrElse {
                    part.delete()
                    return Result.failure(IllegalStateException("解压 ${target.name} 失败：${it.message}"))
                }
                if (expected > 0 && copied != expected) {
                    part.delete()
                    return Result.failure(IllegalStateException("${target.name} 大小不符"))
                }
                target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                done.addAndGet(copied)
                _progress.value = UnpackProgress(model.id, done.get(), total, rel.substringAfterLast('/'))
            }
        } finally {
            _progress.value = null
        }

        val missing = model.required.filter { File(dir, it).length() <= 0L }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalStateException("缺文件：${missing.joinToString()}"))
        }
        File(dir, ".ready").writeText("${model.id} ${System.currentTimeMillis()}")
        Log.i("Txt2Voice", "解压完成 ${model.id} → ${dir.absolutePath}")
        return Result.success(dir)
    }

    /** 已占用空间，用于「清理」按钮旁的提示。 */
    fun usedBytes(model: LocalModel): Long =
        dir(model).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** 让用户能腾出空间；下次用到会自动再解压一次。 */
    suspend fun reset(model: LocalModel) = withContext(Dispatchers.IO) {
        ioMutex.withLock { runCatching { dir(model).deleteRecursively() } }
    }

    // ---- 内部 ----

    private fun listAssets(path: String): List<String> {
        val children = ctx.assets.list(path)?.toList().orEmpty()
        if (children.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (child in children) {
            if (child.startsWith(".")) continue
            val full = "$path/$child"
            val nested = ctx.assets.list(full)
            if (nested != null && nested.isNotEmpty()) out.addAll(listAssets(full)) else out.add(full)
        }
        return out
    }

    /** 未压缩的资源能拿到准确长度（gradle 里配了 noCompress）；拿不到就退化成不校验大小。 */
    private fun assetLength(name: String): Long =
        runCatching { ctx.assets.openFd(name).use { it.length } }.getOrDefault(0L)
}
