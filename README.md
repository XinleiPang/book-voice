# 听文 · Txt2Voice

原生 Android（Kotlin + Jetpack Compose）的 TXT 小说朗读 App：导入手机里的小说，自动识别章节，
从当前页面位置开始连续朗读，带跟读高亮、定时关闭、通知栏与锁屏控制。

**全程离线**：Manifest 里没有 `INTERNET` 权限，朗读后端二选一——APK 内置的 sherpa-onnx 标贝女声权重，
或手机自带的系统 TTS 引擎，在朗读面板里随时切换。

<table>
  <tr>
    <td align="center"><img src="image/首页.png" width="220" alt="书架"><br><sub>书架：导入、改名、删除、阅读进度</sub></td>
    <td align="center"><img src="image/阅读.png" width="220" alt="阅读页与章节列表"><br><sub>阅读页：跟读高亮 + 章节列表（自动定位当前章、可输章号跳转）</sub></td>
    <td align="center"><img src="image/语音播放.png" width="220" alt="朗读面板"><br><sub>朗读面板：播放/停止、倍速、定时关闭、引擎与音色</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="image/版面.png" width="220" alt="版面面板"><br><sub>版面面板：字号、翻页方式、五种底色、跟读开关</sub></td>
    <td align="center"><img src="image/设置.png" width="220" alt="设置页"><br><sub>设置页：朗读引擎、内置模型与解压状态、音色试听、阅读偏好</sub></td>
    <td></td>
  </tr>
</table>

## 功能

| 模块 | 说明 |
| --- | --- |
| 导入 | 系统文件选择器挑 TXT，自动识别 UTF-8 / UTF-16 / GBK / GB18030，副本存进应用私有目录，之后不再依赖文件授权；书卡右上角可直接改名、删除 |
| 章节识别 | 强规则：`第X章/回/节/卷/篇/折/幕/话`、`Chapter|Section|Part|Episode 1`、`楔子/序章/序言/自序/引子/前言/题记/卷首语/尾声/终章/大结局/完结感言/后记/附录/番外`；弱规则：`1.标题`、`【标题】`（要求编号基本递增）；同名标题只保留最后一次出现，避免把书前目录当章节；单章正文不足 60 字不切；一条标题都识别不出就按 4000 字兜底分段 |
| 章节列表 | 顶栏「章节」打开，自动滚到正在读的那一章；`第几章` 输入框 + 跳转按钮可直接定位（几千章的书不用从头翻） |
| 系统 TTS | `android.speech.tts.TextToSpeech` 调手机自带引擎：不占存储、零权重。`getEngines` / `setCallback` 是隐藏 API，所以引擎列表走 `PackageManager.queryIntentServices(TTS_SERVICE)`，段内进度按已播时长估算 |
| 内置模型 | 只保留标贝女声（Matcha 声学模型 + vocos 声码器，约 125 MB）：sherpa-onnx（JNI + onnxruntime）本机合成 16-bit 单声道 wav，交给 Media3 播放 |
| 首次解压 | 推理引擎需要真实文件路径，首次使用时把权重从 assets 解压到 `filesDir/models/matcha-zh`，带进度显示；已存在且大小一致的文件跳过，中途被杀会接着补；设置页可一键清理 |
| 片段规划 | 章节正文按自然段打包成 64~120 字的片段，两种后端共用同一份片段队列；片段内多段合并时保留回映射，播放进度能换算回自然段 |
| 朗读缓存 | 内置模型按 `sha1("模型id\|音色id\|片段文本")` 缓存 wav，边播边预取 3 段，重复收听不重复合成；系统 TTS 一次铺 6 段进引擎队列，播完一段补一段 |
| 朗读入口 | 阅读页平时只有正文，顶栏「章节 / 朗读 / 版面」里的朗读按钮（正在朗读时带小圆点）才弹出面板：播放/停止、上下章、倍速、定时、引擎与音色；点正文不会触发朗读 |
| 开始位置 | 面板播放键从**当前屏幕第一行正文**开始：连续模式取列表首个完整可见行，翻页模式取当前页首段 |
| 跟读高亮 | 播放进度按比例映射回自然段，当前段高亮 + 段内进度条；滚动模式自动跟随，翻页模式自动翻到该段所在页 |
| 定时关闭 | 按章停：「本章结束」或再播 2/3/5/10 章，也可手填任意章数（1~999）；按分停：5/10/15/20/30/45/60/90/120 分钟，也可手填分钟数（1~1440）。面板与通知栏显示「还剩几章 / 还剩 mm:ss」，到点只暂停播放，不清空进度 |
| 后台 | 前台服务（`mediaPlayback`）+ 通知栏/锁屏控制（上一章、播放暂停、下一章、停止）；内置模型走 ExoPlayer，另带音频焦点管理（来电、其它 App 抢焦点时自动暂停） |
| 暂停语义 | 系统 TTS 没有 pause API：暂停 = `stop()` 并按已播时长估算停在第几段第几个字，继续时从那一段重说 |
| 换引擎 / 换音色 | 先无条件停掉两个后端（避免两边同时出声），再用新引擎从当前自然段继续；同时清空旧的 wav 缓存 |
| 翻页方式 | 默认「上下连续」无限下滑；可切「左右翻页」，横向滑动或点屏幕左右半屏翻页，翻过章末自动接下一章 |
| 版面 | 米黄 / 羊皮 / 护眼 / 夜间 / 纯黑五种底色，字号 0.8×~1.9×（面板里显示对应 pt），倍速 1.0 / 1.5 / 2.0 |

## 目录结构

```
app/libs/sherpa-onnx-2.0.4.aar         # 预编译 JNI + native 库（已入库）
app/src/main/assets/models/matcha-zh/  # 内置权重（已入库，见「模型细节」）
app/src/main/java/com/pxl/txt2voice/
├── AppContainer.kt          # 应用级依赖装配
├── MainActivity.kt          # 文件选择、通知权限、导航宿主
├── data/
│   ├── Models.kt            # Book / Chapter / Paragraph / Segment（含进度回映射）
│   ├── TextCodec.kt         # 编码识别
│   ├── ChapterParser.kt     # 章节识别
│   ├── Paragraphs.kt        # 自然段切分
│   ├── BookRepository.kt    # 导入 / 章节索引 / 文本与段落缓存 / 改名 / 进度
│   └── SettingsStore.kt     # DataStore 配置（引擎、音色、版面、定时开关）
├── tts/
│   ├── LocalModels.kt       # 内置模型清单、音色表、sherpa-onnx 配置装配
│   ├── ModelStore.kt        # assets → filesDir 的解压、进度、就绪校验
│   ├── LocalTts.kt          # OfflineTts 生命周期与串行合成
│   ├── SegmentPlanner.kt    # 段落 → 合成片段（含回映射）
│   └── SystemTtsPlayer.kt   # 系统 TTS 后端：引擎枚举、滑窗排队、估算进度
├── narrator/
│   ├── NarratorEngine.kt    # 双后端调度 + 预取队列 + 定时关闭 + wav 缓存回收
│   └── NarratorService.kt   # 前台服务 + MediaSessionCompat + 通知栏控制
└── ui/
    ├── library/             # 书架（导入、改名、删除、解压提示）
    ├── reader/              # 阅读页（连续/翻页、章节面板、朗读面板、版面面板）
    ├── settings/            # 设置页（引擎、模型、音色、阅读偏好、底色）
    └── theme/               # 主题色与手写图标（不引 material-icons-extended）
```

## 模型细节

`LocalModels.configFor()` 把解压目录装配成 sherpa-onnx 的 `OfflineTtsModelConfig`；
目录里缺失的规则 FST 会被自动跳过，所以解压到一半也不会崩。

| 模型 | 后端 | 文件 | 采样率 | 音色 | 许可 |
| --- | --- | --- | --- | --- | --- |
| 标贝女声 | Matcha | `model-steps-3.onnx`（72 MB）+ `vocos-22khz-univ.onnx` 声码器（51 MB）+ `lexicon.txt`、`tokens.txt`、`{phone,number,date}.fst` | 22.05 kHz | 1 | 标贝数据集为非商用授权 |

权重来源：

```bash
A=app/src/main/assets/models/matcha-zh
H=https://hf-mirror.com/csukuangfj/matcha-icefall-zh-baker/resolve/main   # 国内直连 hf 不稳时用镜像
for f in model-steps-3.onnx lexicon.txt tokens.txt date.fst number.fst phone.fst; do
  curl -fL -C - -o $A/$f $H/$f; done
curl -fL -C - -o $A/vocos-22khz-univ.onnx \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/vocoder-models/vocos-22khz-univ.onnx
curl -L -o app/libs/sherpa-onnx-2.0.4.aar \
  https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar
```

没打进包的 `dict/`（jieba 词典，约 14 MB）：sherpa-onnx v2.0.4 的 JNI marshalling 只读 `lexicon` /
`data_dir` / `rule_fsts`，不读 `dict_dir`，带上也没人用。`espeak-ng-data/` 同理，官方 Android 示例
在 `matcha-icefall-zh-baker` 上也不设 `dataDir`。

## 构建

```bash
# 需要 JDK 17 与 Android SDK（platform 36、build-tools 36）
echo "sdk.dir=<你的 Android SDK 路径>" > local.properties

./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk   约 226 MB
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk 约 203 MB
./gradlew installDebug      # 连上手机直接装；APK 大，数据线比 adb 无线快
./gradlew testDebugUnitTest # 章节识别 / 编码 / 片段规划 / 分页用例
```

Gradle wrapper 指向腾讯镜像（`https://mirrors.cloud.tencent.com/gradle/...`），国内拉取更快。

`abiFilters` 是 `arm64-v8a` + `x86_64`：x86_64 只是为了能在模拟器上跑原生合成，真机用不到。
只发自己的手机可以删掉 `x86_64`，包体从 203 MB 降到约 163 MB。

release 目前复用 debug 签名（`app/build.gradle.kts` 里 `signingConfig = signingConfigs.getByName("debug")`），
侧载没问题；要长期覆盖升级请换成自己的 keystore。

遇到 `classes.dex: 另一个程序正在使用此文件`，是有两个 Gradle daemon 同时在编译同一项目：

```bash
./gradlew --stop && ./gradlew assembleRelease
```

## 数据与缓存

| 内容 | 位置 | 回收方式 |
| --- | --- | --- |
| 书籍 TXT 副本、章节索引、进度 | `filesDir/books/`、`filesDir/library.json` | 书架上删除该书时一并清掉 |
| 配置（引擎、音色、版面、定时） | DataStore `novel_settings` | 应用私有目录，卸载即清 |
| 解压后的模型权重 | `filesDir/models/matcha-zh`（约 125 MB） | 设置页点「清理」，下次使用自动重新展开 |
| 合成音频 wav | `cacheDir/tts`（约 2.6 MB/分钟） | 每次新合成后检查总量，超过约 400 MB 时按最后修改时间从旧到新删，跳过 30 分钟内用过的文件；换引擎/换音色会整目录清空 |

## 已知限制

- 端侧模型没有情绪控制，是平稳的旁白女声；要带情感的朗读得走云端（如百炼 Qwen-Audio-TTS 的情感标签）。
- 系统 TTS 的效果、可用中文音色完全取决于手机上装了哪个引擎；没有 pause 和句内进度回调，所以暂停后继续会重念当前片段，段内进度条是估算值。
- 系统 TTS 偶发「接了请求不出声也不回调」，引擎侧有 15 秒静默看门狗会自动重排队，重排仍失败才报错。
- Manifest 里声明了 `ACTION_SEND` 但 `MainActivity` 还没接住分享的 TXT，从其它 App 分享导入暂不可用。
- 国产 ROM（含澎湃 OS）的省电策略可能杀掉后台进程，长时间听书建议把本 App 的省电策略设为「无限制」。
