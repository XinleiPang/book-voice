@file:OptIn(ExperimentalMaterial3Api::class)

package com.pxl.txt2voice.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import com.pxl.txt2voice.ui.theme.GraphicEq
import com.pxl.txt2voice.ui.theme.Download
import com.pxl.txt2voice.ui.theme.UploadFile
import com.pxl.txt2voice.ui.theme.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pxl.txt2voice.AppContainer
import com.pxl.txt2voice.ImportBus
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.data.Book
import com.pxl.txt2voice.data.BookEntry
import com.pxl.txt2voice.data.BookRepository
import com.pxl.txt2voice.data.SpeechEngine
import com.pxl.txt2voice.tts.LocalModel
import com.pxl.txt2voice.tts.LocalModels
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    settings: AppSettings,
    openPicker: () -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val library by AppContainer.books.library.collectAsStateWithLifecycle()
    val import by ImportBus.status.collectAsStateWithLifecycle()
    val unpacking by AppContainer.models.progress.collectAsStateWithLifecycle()
    val modelReady = remember(settings.modelId, unpacking?.doneBytes, unpacking?.modelId) {
        AppContainer.models.installed(LocalModels.find(settings.modelId))
    }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    var pendingRename by remember { mutableStateOf<Book?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(import.error) {
        import.error?.let {
            snackbar.showSnackbar(it)
            ImportBus.consume()
        }
    }
    LaunchedEffect(import.importedId) {
        if (import.importedId != null) ImportBus.consume()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Box(Modifier.windowInsetsPadding(WindowInsets.systemBars)) {
                Button(
                    onClick = openPicker,
                    enabled = !import.running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Outlined.UploadFile, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (import.running) "正在解析 ${import.label}…" else "导入 TXT 小说")
                    if (import.running) {
                        Spacer(Modifier.width(12.dp))
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(onOpenSettings) }
            if (settings.speechEngine == SpeechEngine.LOCAL && !modelReady) {
                item { BundleHint(LocalModels.find(settings.modelId), onOpenSettings) }
            }
            if (library.isEmpty() && !import.running) {
                item { EmptyHint() }
            }
            items(library, key = { it.book.id }) { entry ->
                BookCard(
                    entry = entry,
                    onOpen = { onOpenBook(entry.book.id) },
                    onDelete = { pendingDelete = entry.book },
                    onRename = { pendingRename = entry.book },
                )
            }
        }
    }

    pendingRename?.let { book ->
        var input by remember(book.id) { mutableStateOf(book.title) }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("重命名") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(60) },
                    label = { Text("书名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = input.trim()
                    pendingRename = null
                    if (name.isNotEmpty()) AppContainer.scope.launch { AppContainer.books.rename(book.id, name) }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { pendingRename = null }) { Text("取消") } },
        )
    }

    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除《${book.title}》？") },
            text = { Text("只删除已导入的副本与音频缓存，手机里的原 TXT 文件不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    AppContainer.scope.launch { AppContainer.books.remove(book.id) }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun Header(onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text("听文", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, "设置")
            }
        }
        Text(
            "导入一本 TXT，手机上离线合成朗读",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp),
        )
    }
}

@Composable
private fun BundleHint(model: LocalModel, onOpenSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Download, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                "「${model.label}」还没解压到本机，点播放会自动展开（约 ${model.sizeMB} MB）",
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text("看进度", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyHint() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.MenuBook, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("书架是空的", style = MaterialTheme.typography.titleMedium)
                Text(
                    "支持 UTF-8 / GBK / GB18030 编码，自动识别「第X章」「Chapter 1」「楔子」等章节标题。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BookCard(entry: BookEntry, onOpen: () -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    val book = entry.book
    val chapters = entry.chapters
    val total = chapters.size.coerceAtLeast(1)
    val done = (book.lastChapter + 1).coerceIn(0, total)

    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Edit, "重命名", Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Delete, "删除", Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                buildString {
                    append("共 $total 章 · ${BookRepository.sizeLabel(book.bytes)} · ${book.charset}")
                    if (chapters.isNotEmpty()) {
                        val current = chapters[book.lastChapter.coerceIn(0, chapters.lastIndex)]
                        append(" · 上次：${current.title}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().padding(end = 10.dp)) {
                LinearProgressIndicator(
                    progress = { done / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "进度 $done/$total · ${BookRepository.dateLabel(book.lastOpenedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}
