package com.pxl.txt2voice.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pxl.txt2voice.tts.LocalModels
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "novel_settings")

enum class SpeechEngine(val label: String, val desc: String) {
    SYSTEM("系统 TTS", "用手机自带引擎，音质看厂商，不占空间"),
    LOCAL("内置标贝", "自带权重，效果稳定、可缓存复用"),
}

enum class ReaderMode(val label: String, val desc: String) {
    SCROLL("上下连续", "默认：无限下滑，跟读自动滚动"),
    PAGER("左右翻页", "手动翻页，翻到章末自动接下一章"),
}

data class AppSettings(
    /** 当前使用的离线模型，见 [LocalModels]。 */
    /** 朗读后端：系统自带引擎，或安装包内的标贝权重。 */
    val speechEngine: SpeechEngine = SpeechEngine.LOCAL,
    val systemEnginePackage: String = "",
    val systemVoice: String = "",
    val modelId: String = LocalModels.default.id,
    val speakerId: Int = 0,
    val fontScale: Float = 1.0f,
    val autoScroll: Boolean = true,
    val readerMode: ReaderMode = ReaderMode.SCROLL,
    val autoNextChapter: Boolean = true,
    val paper: PaperTheme = PaperTheme.CREAM,
)

enum class PaperTheme(val label: String, val background: Long, val surface: Long, val onBackground: Long) {
    CREAM("米黄", 0xFFFAF5EC, 0xFFF1E9DA, 0xFF2B2419),
    PARCHMENT("羊皮", 0xFFF3E7CF, 0xFFE9DAB9, 0xFF3A2E1B),
    GREEN("护眼", 0xFFDCE8D8, 0xFFCDDCC9, 0xFF23301F),
    NIGHT("夜间", 0xFF15171B, 0xFF1F2228, 0xFFD8DCE2),
    BLACK("纯黑", 0xFF000000, 0xFF101010, 0xFFCFCFCF),
}

class SettingsStore(private val ctx: Context) {

    /** 最近一次读到的配置，供 patch 做读改写；由 AppContainer 常驻收集保持最新。 */
    @Volatile
    var current: AppSettings = AppSettings()
        private set

    private val kEngine = stringPreferencesKey("speech_engine")
    private val kEnginePkg = stringPreferencesKey("system_engine_pkg")
    private val kEngineVoice = stringPreferencesKey("system_voice")
    private val kModel = stringPreferencesKey("model_id")
    private val kSpeaker = intPreferencesKey("speaker_id")
    private val kFontScale = floatPreferencesKey("font_scale")
    private val kAutoScroll = booleanPreferencesKey("auto_scroll")
    private val kReaderMode = stringPreferencesKey("reader_mode")
    private val kAutoNext = booleanPreferencesKey("auto_next_chapter")
    private val kPaper = stringPreferencesKey("paper")

    val settings: Flow<AppSettings> = ctx.dataStore.data.map { p ->
        val modelId = LocalModels.find(p[kModel].orEmpty()).id
        val value = AppSettings(
            speechEngine = runCatching { SpeechEngine.valueOf(p[kEngine] ?: SpeechEngine.LOCAL.name) }
                .getOrDefault(SpeechEngine.LOCAL),
            systemEnginePackage = p[kEnginePkg].orEmpty(),
            systemVoice = p[kEngineVoice].orEmpty(),
            modelId = modelId,
            speakerId = LocalModels.clampSid(LocalModels.find(modelId), p[kSpeaker] ?: 0),
            fontScale = p[kFontScale] ?: 1.0f,
            autoScroll = p[kAutoScroll] ?: true,
            readerMode = runCatching { ReaderMode.valueOf(p[kReaderMode] ?: ReaderMode.SCROLL.name) }
                .getOrDefault(ReaderMode.SCROLL),
            autoNextChapter = p[kAutoNext] ?: true,
            paper = runCatching { PaperTheme.valueOf(p[kPaper] ?: PaperTheme.CREAM.name) }
                .getOrDefault(PaperTheme.CREAM),
        )
        current = value
        value
    }

    /** 以最新配置为基准做一次局部修改，所有键统一落盘。 */
    suspend fun patch(block: (AppSettings) -> AppSettings) {
        val next = block(current)
        current = next
        ctx.dataStore.edit { p ->
            p[kEngine] = next.speechEngine.name
            p[kEnginePkg] = next.systemEnginePackage
            p[kEngineVoice] = next.systemVoice
            p[kModel] = next.modelId
            p[kSpeaker] = LocalModels.clampSid(LocalModels.find(next.modelId), next.speakerId)
            p[kFontScale] = next.fontScale
            p[kAutoScroll] = next.autoScroll
            p[kReaderMode] = next.readerMode.name
            p[kAutoNext] = next.autoNextChapter
            p[kPaper] = next.paper.name
        }
    }
}
