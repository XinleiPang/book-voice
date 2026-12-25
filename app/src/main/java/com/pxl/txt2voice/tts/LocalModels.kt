package com.pxl.txt2voice.tts

import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File

/** 一个可选音色，sid 直接传给离线引擎。 */
data class LocalVoice(val sid: Int, val label: String, val desc: String)

data class LocalModel(
    val id: String,
    val label: String,
    val tagline: String,
    /** 解压到 filesDir 后占用的空间，用于界面提示。 */
    val sizeMB: Int,
    val threads: Int,
    val maxSpeakerId: Int,
    val voices: List<LocalVoice>,
    /** 判定「已就绪」的关键文件（相对 assets/models/&lt;id&gt; 与解压目录）。 */
    val required: List<String>,
    val rules: List<String>,
    val lexicons: List<String>,
    val acousticModel: String,
    val vocoder: String,
    val tokens: String = "tokens.txt",
)

/**
 * 内置在安装包 assets/models/matcha-zh 里的离线模型。
 *
 * 只保留标贝女声一个模型：sherpa-onnx 的 Matcha 前端 + vocos 声码器，
 * 合成基本是秒出，长篇挂机也最省电。
 */
object LocalModels {

    private val matcha = LocalModel(
        id = "matcha-zh",
        label = "标贝女声",
        tagline = "离线合成 · 129 MB · 旁白感女声",
        sizeMB = 129,
        threads = 2,
        maxSpeakerId = 0,
        voices = listOf(LocalVoice(0, "标贝女声", "22.05 kHz · 唯一音色")),
        required = listOf("model-steps-3.onnx", "vocos-22khz-univ.onnx", "lexicon.txt", "tokens.txt"),
        rules = listOf("phone.fst", "number.fst", "date.fst"),
        lexicons = listOf("lexicon.txt"),
        acousticModel = "model-steps-3.onnx",
        vocoder = "vocos-22khz-univ.onnx",
    )

    val all = listOf(matcha)

    val default = matcha

    fun find(id: String): LocalModel = all.firstOrNull { it.id == id } ?: default

    /** sid 越界时收敛到该模型可用范围。 */
    fun clampSid(model: LocalModel, sid: Int): Int = sid.coerceIn(0, model.maxSpeakerId)

    /** 目录里缺失的规则文件会被跳过，所以解压到一半也不会崩。 */
    fun configFor(model: LocalModel, dir: File): OfflineTtsConfig {
        fun path(rel: String) = File(dir, rel).absolutePath
        fun existing(rel: String) = if (File(dir, rel).isFile) path(rel) else ""

        val lexicon = model.lexicons.mapNotNull { existing(it).takeIf { p -> p.isNotEmpty() } }.joinToString(",")
        val rules = model.rules.mapNotNull { existing(it).takeIf { p -> p.isNotEmpty() } }.joinToString(",")

        return OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                matcha = OfflineTtsMatchaModelConfig(
                    acousticModel = path(model.acousticModel),
                    vocoder = path(model.vocoder),
                    lexicon = lexicon,
                    tokens = path(model.tokens),
                ),
                numThreads = model.threads,
                debug = false,
                provider = "cpu",
            ),
            ruleFsts = rules,
        )
    }

    val previewText = "他抬起头，窗外的雨刚好停了，远处的山色像被水洗过一样清楚。"
}
