package com.pxl.txt2voice.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pxl.txt2voice.AppContainer
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.data.PaperTheme
import com.pxl.txt2voice.data.ReaderMode
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val patch: Patch = { block -> AppContainer.settings.patch(block) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回")
                    }
                },
            )
        },
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            VoicePanel(
                settings = settings,
                patch = patch,
                onLocalChange = { AppContainer.narrator.revoice() },
            )

            Column {
                Text("阅读偏好", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(10.dp))
                PreferenceSlider(
                    label = "字号",
                    value = settings.fontScale,
                    range = 0.8f..1.8f,
                    display = "%.2f×".format(settings.fontScale),
                ) { v -> scope.launch { patch { s -> s.copy(fontScale = v) } } }
                Spacer(Modifier.size(6.dp))
                Text("翻页方式", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.size(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.readerMode == mode,
                            onClick = { scope.launch { patch { s -> s.copy(readerMode = mode) } } },
                            label = { Text(mode.label) },
                        )
                    }
                }
                Text(
                    settings.readerMode.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                SettingSwitch(
                    title = if (settings.readerMode == ReaderMode.PAGER) "朗读时自动翻页" else "朗读时自动滚动",
                    subtitle = "跟随语音滚动到当前自然段",
                    checked = settings.autoScroll,
                    onToggle = { v -> scope.launch { patch { s -> s.copy(autoScroll = v) } } },
                )
                SettingSwitch(
                    title = "自动朗读下一章",
                    subtitle = "本章结束后继续，不中断收听",
                    checked = settings.autoNextChapter,
                    onToggle = { v -> scope.launch { patch { s -> s.copy(autoNextChapter = v) } } },
                )
            }

            Column {
                Text("纸张底色", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = settings.paper == theme,
                            onClick = { scope.launch { patch { s -> s.copy(paper = theme) } } },
                            label = { Text(theme.label) },
                        )
                    }
                }
            }

            Column {
                Text("使用说明", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(8.dp))
                Text(
                    "1. 朗读引擎可选手机自带的 TTS，也可用安装包内的标贝权重；两者都不需要联网，飞行模式一样能读。\n" +
                        "2. 选内置标贝后会自动解压一次（约 129 MB），之后进入就是秒开；不想占空间可点垃圾桶清理。\n" +
                        "3. 阅读页顶栏的“朗读”按钮展开面板：播放、上下章、倍速、定时、换引擎都在里面。\n" +
                        "4. 内置模型合成过的片段会留在缓存里，重复收听同一章不再重复合成。\n" +
                        "5. 系统 TTS 的效果取决于手机装了什么引擎，中文音色在面板里列出来供你挑。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PreferenceSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onDone: (Float) -> Unit,
) {
    var local by androidx.compose.runtime.remember(value) { androidx.compose.runtime.mutableStateOf(value) }
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.size(width = 44.dp, height = 24.dp))
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onDone(local) },
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            display,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(width = 48.dp, height = 24.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

@Composable
fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
