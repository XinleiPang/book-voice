package com.pxl.txt2voice.ui.settings

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pxl.txt2voice.AppContainer
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.data.SpeechEngine
import com.pxl.txt2voice.tts.LocalModel
import com.pxl.txt2voice.tts.LocalModels
import com.pxl.txt2voice.tts.SystemEngine
import com.pxl.txt2voice.tts.SystemVoice
import com.pxl.txt2voice.tts.UnpackProgress
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

typealias Patch = suspend ((AppSettings) -> AppSettings) -> Unit

/**
 * 朗读设置：先选后端（手机自带 TTS / 内置标贝），再选具体引擎和音色，可以试听。
 *
 * 内置模型的权重在 APK 里，选中后自动解压一次；换引擎或换音色时调用 [onLocalChange]
 * 让正在朗读的从当前段落重来。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoicePanel(
    settings: AppSettings,
    patch: Patch,
    modifier: Modifier = Modifier,
    onLocalChange: (() -> Unit)? = null,
) {
    val scope = AppContainer.scope
    val progress by AppContainer.models.progress.collectAsStateWithLifecycle()
    var refresh by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val activeModel = LocalModels.find(settings.modelId)
    val unpacking = progress?.modelId

    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Section("朗读引擎") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpeechEngine.entries.forEach { engine ->
                    FilterChip(
                        selected = settings.speechEngine == engine,
                        onClick = {
                            if (settings.speechEngine == engine) return@FilterChip
                            scope.launch {
                                patch { s -> s.copy(speechEngine = engine) }
                                withContext(Dispatchers.Main) { onLocalChange?.invoke() }
                            }
                        },
                        label = { Text(engine.label) },
                    )
                }
            }
            Text(
                settings.speechEngine.desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        if (settings.speechEngine == SpeechEngine.SYSTEM) {
            SystemVoiceSection(settings, patch, onLocalChange)
        } else {
            Section("内置模型") {
                Text(
                    "权重已打进安装包，首次使用会自动解压一次，全程不需要联网。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.size(12.dp))
                LocalModels.all.forEach { model ->
                    val ready = remember(model.id, refresh, progress?.doneBytes, unpacking) {
                        AppContainer.models.installed(model)
                    }
                    ModelRow(
                        model = model,
                        selected = activeModel.id == model.id,
                        installed = ready,
                        progress = if (progress?.modelId == model.id) progress else null,
                        usedMB = remember(model.id, refresh, ready) {
                            (AppContainer.models.usedBytes(model) / 1048576L).toInt()
                        },
                        onPick = {
                            message = null
                            scope.launch {
                                patch { s -> s.copy(modelId = model.id, speakerId = 0) }
                                onLocalChange?.invoke()
                            }
                            if (!ready) scope.launch { message = AppContainer.models.prepare(model).exceptionOrNull()?.message }
                        },
                        onClear = {
                            message = null
                            scope.launch {
                                if (AppContainer.tts.loadedModelId == model.id) AppContainer.tts.release()
                                AppContainer.models.reset(model)
                                refresh++
                            }
                        },
                    )
                }
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            Section("音色") {
                val ready = AppContainer.models.installed(activeModel)
                if (!ready) {
                    Text(
                        if (unpacking == activeModel.id) "正在解压内置权重，几秒后可以试听。" else "选中模型后会自动解压，然后这里就能试听。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                } else {
                    VoiceGrid(activeModel.voices.map { VoicePick(it.label, it.desc, it.sid, "") }) { pick ->
                        VoiceCard(
                            title = pick.title,
                            desc = pick.desc,
                            selected = settings.speakerId == pick.sid,
                            onClick = {
                                scope.launch {
                                    patch { s -> s.copy(speakerId = pick.sid) }
                                    withContext(Dispatchers.Main) { onLocalChange?.invoke() }
                                }
                            },
                        )
                    }
                    PreviewButton(settings = settings, model = activeModel)
                }
            }
        }
    }
}

/** Google 的音色名（cmn-cn-x-ccc-local）太长，收成“大陆普通话 ccc”。 */
private fun voiceDisplayName(voice: SystemVoice): String {
    val region = when {
        voice.locale.contains("TW") || voice.name.contains("-tw-") -> "台湾普通话"
        voice.locale.startsWith("zh") || voice.name.startsWith("cmn") -> "大陆普通话"
        voice.locale.isBlank() -> "默认音色"
        else -> voice.locale
    }
    val tag = voice.name.substringAfter("-x-", "").substringBefore("-local").substringBefore("-network")
    return if (tag.isBlank()) region else "$region $tag"
}

/** 手机自带引擎：列出装了哪些 TTS 服务，选一个绑定后列它的中文音色。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemVoiceSection(
    settings: AppSettings,
    patch: Patch,
    onLocalChange: (() -> Unit)?,
) {
    val scope = AppContainer.scope
    val player = AppContainer.systemTts
    var engines by remember { mutableStateOf<List<SystemEngine>>(emptyList()) }
    var voices by remember { mutableStateOf<List<SystemVoice>>(emptyList()) }
    var binding by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var speaking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        engines = withContext(Dispatchers.IO) { player.engines() }
    }
    LaunchedEffect(settings.systemEnginePackage) {
        binding = true
        voices = emptyList()
        note = null
        val picked = settings.systemEnginePackage.ifBlank { null }
        val ok = withContext(Dispatchers.IO) { player.init(picked, null) }
        if (ok) {
            val zh = withContext(Dispatchers.IO) {
                player.voices().filter { it.locale.isBlank() || it.locale.startsWith("zh") }
            }
            // “xx-language” 那类是语言占位项，不是真音色，列出来只会干扰选择
            voices = zh.filterNot { it.name.endsWith("-language") }.ifEmpty { zh }
        } else {
            note = player.lastError ?: "连不上这个引擎"
        }
        binding = false
    }

    Section("系统引擎") {
        if (engines.isEmpty()) {
            Text(
                "没找到手机自带的朗读引擎。去系统设置 → 语音服务里启用一个，再回来选。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        } else {
            engines.forEach { engine ->
                VoiceTile(
                    label = engine.label,
                    desc = engine.pkg,
                    selected = settings.systemEnginePackage == engine.pkg,
                    onClick = {
                        if (settings.systemEnginePackage == engine.pkg) return@VoiceTile
                        scope.launch {
                            patch { s -> s.copy(systemEnginePackage = engine.pkg, systemVoice = "") }
                            withContext(Dispatchers.Main) { onLocalChange?.invoke() }
                        }
                    },
                )
            }
            Text(
                "不选就用系统默认引擎",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    Section("音色") {
        when {
            binding -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在读取音色…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
            }

            engines.isEmpty() -> Text(
                "选好引擎后这里会列出可用的中文音色。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )

            voices.isEmpty() -> Text(
                note ?: "这个引擎没有单独的音色可选，会用它自己的默认声音。",
                style = MaterialTheme.typography.bodyMedium,
                color = if (note != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
            )

            else -> {
                val picks = buildList {
                    add(VoicePick("引擎默认", "跟随系统语音设置", 0, ""))
                    voices.forEach { voice ->
                        val where = if (voice.online) "需要联网" else "离线"
                        add(VoicePick(voiceDisplayName(voice), "$where · ${voice.locale}", 0, voice.name))
                    }
                }
                VoiceGrid(picks) { pick ->
                    VoiceCard(
                        title = pick.title,
                        desc = pick.desc,
                        selected = settings.systemVoice == pick.token,
                        onClick = {
                            scope.launch {
                                patch { s -> s.copy(systemVoice = pick.token) }
                                withContext(Dispatchers.Main) { onLocalChange?.invoke() }
                            }
                        },
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    TextButton(
                        onClick = {
                            if (speaking) return@TextButton
                            speaking = true
                            scope.launch {
                                val started = withContext(Dispatchers.IO) {
                                    player.speakOnce(LocalModels.previewText) {
                                        scope.launch(Dispatchers.Main) { speaking = false }
                                    }
                                }
                                if (!started) withContext(Dispatchers.Main) { speaking = false }
                            }
                        },
                        enabled = !speaking,
                    ) {
                        if (speaking) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("试听中…")
                        } else {
                            Icon(Icons.Outlined.PlayArrow, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("试听这个音色")
                        }
                    }
                }
                note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ModelRow(
    model: LocalModel,
    selected: Boolean,
    installed: Boolean,
    progress: UnpackProgress?,
    usedMB: Int,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clickable(onClick = onPick),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(model.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(model.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (progress == null) {
                    if (installed) {
                        if (selected) {
                            Icon(Icons.Outlined.Check, "使用中", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        } else if (usedMB > 0) {
                            IconButton(onClick = onClear, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Outlined.Delete, "清理", Modifier.size(17.dp))
                            }
                        }
                    }
                } else {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            when {
                progress != null -> {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "解压 ${progress.doneMB} / ${progress.totalMB} MB · ${progress.current}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                installed -> Text(
                    "已就绪 · 占用约 $usedMB MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )

                else -> Text(
                    "未解压（安装包内置，首次使用自动展开）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewButton(settings: AppSettings, model: LocalModel) {
    val scope = AppContainer.scope
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        TextButton(
            onClick = {
                if (running) return@TextButton
                running = true
                error = null
                scope.launch {
                    error = runCatching { preview(context, settings, model) }
                        .exceptionOrNull()?.message
                    running = false
                }
            },
            enabled = !running,
        ) {
            if (running) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("合成中…")
            } else {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("试听这段")
            }
        }
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        }
    }
}

private suspend fun preview(context: Context, settings: AppSettings, model: LocalModel) {
    val prepared = AppContainer.models.prepare(model).exceptionOrNull()
    if (prepared != null) error(prepared.message ?: "解压失败")
    val file = File(context.cacheDir, "preview-${model.id}-${settings.speakerId}.wav")
    val seconds = withContext(Dispatchers.Default) {
        AppContainer.tts.synthesize(model, AppContainer.models.dir(model), LocalModels.previewText, settings.speakerId, file)
    }
    if (seconds <= 0L) error("没有合成出音频")
    withContext(Dispatchers.Main) {
        MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener { mp -> mp.release(); file.delete() }
            setOnErrorListener { mp, _, _ -> mp.release(); file.delete(); true }
            prepare()
            start()
        }
    }
}

@Composable
private fun VoiceTile(label: String, desc: String, selected: Boolean, onClick: () -> Unit) {    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 卡片平铺：一行两张，同一行等高。 */
@Composable
private fun <T> VoiceGrid(items: List<T>, card: @Composable (T) -> Unit) {
    items.chunked(2).forEach { row ->
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            row.forEach { Box(Modifier.weight(1f)) { card(it) } }
            repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** 音色卡片：名字 + 一行说明，选中换主色并打勾。 */
@Composable
private fun VoiceCard(title: String, desc: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .heightIn(min = 78.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        Icons.Outlined.Check,
                        "已选",
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 卡片要展示的音色：内置按 sid 选，系统按音色名选。 */
private class VoicePick(val title: String, val desc: String, val sid: Int, val token: String)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.size(10.dp))
        content()
    }
}
