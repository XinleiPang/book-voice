# 听文 · Txt2Voice

原生 Android（Kotlin + Jetpack Compose）小说朗读应用：导入手机里的 TXT 小说，自动识别章节，
连续朗读当前页开始的正文，支持定时关闭、音色切换、通知栏与锁屏控制。

朗读有两个后端，在朗读面板里随时切换：手机自带 TTS 引擎，或 APK 内置的 sherpa-onnx 离线模型
（标贝女声，129 MB 权重）。Manifest 里没有 `INTERNET` 权限，两条路都不依赖联网。

## 功能

| 模块 | 说明 |
| --- | --- |
| 导入 | 系统文件选择器挑 TXT，自动识别 UTF-8 / UTF-16 / GBK / GB18030 编码，副本存进应用私有目录，之后不再依赖文件授权 |
| 章节识别 | `第X章/回/卷/篇`、`Chapter 1`、`楔子/序章/番外/后记` 等强规则；`1.标题`、`【标题】` 弱规则（需编号基本递增）；同名标题只保留最后一次出现，避免把书前目录当章节；实在识别不出就按篇幅兜底切分 |
| 系统 TTS | `android.speech.tts.TextToSpeech` 直接调用手机自带引擎（小米/谷歌等）：零权重、不占存储；`getEngines` 与 `setCallback` 是隐藏 API，所以引擎列表走 `PackageManager.queryIntentServices(TTS_SERVICE)`，段内进度按已播时长估算 |
| 内置模型 | 只保留标贝女声（Matcha + vocos 声码器，129 MB）：合成最快、最省电，权重在 APK 里； sherpa-onnx（JNI + onnxruntime）在本机合成 16-bit 单声道 wav，交给 Media3 播放 |
| 首次解压 | 推理引擎需要真实文件路径，所以选中的模型在首次使用时从 assets 解压到 `filesDir/models/<id>`；已存在且大小一致的文件跳过，中途被杀会接着补 |
| 朗读 | 章节正文按自然段打包成 65~120 字的片段，两种后端共用这份片段队列：内置模型边播边预取 3 段并按「模型+音色+文本」哈希缓存 wav；系统 TTS 则一次铺 6 段进引擎自己的队列，播完一段补一段 |
| 翻页 | 默认「上下连续」无限下滑；可在版面/设置里切到「左右翻页」，横向滑动或点屏幕左右半屏翻页，翻过章末自动接下一章正文，朗读同步跟过去 |
| 朗读入口 | 阅读页平时只有正文，顶栏「章节 / 朗读 / 版面」里的朗读按钮（正在朗读时带小圆点）才弹出面板：播放/上下章、倍速、定时、引擎与音色；点正文不会触发朗读 |
| 开始位置 | 面板里的播放键从**当前屏幕第一行正文**开始：连续模式解析列表首个完整可见行，翻页模式取当前页首段 |
| 跟读高亮 | 播放进度按比例映射回自然段，当前段高亮 + 段内进度条；滚动模式自动跟随，翻页模式自动翻到该段所在页 |
| 定时 | 按章停：「本章结束」或再播 2/3/5/10 章，也可自己填任意章数；按分停：5/10/15/20/30/45/60/90/120 分钟，同样可在「自定义」框里手填分钟数（1~1440）。面板与通知栏会显示还剩几章 / 还剩 mm:ss，到点只暂停播放，不清空进度 |
| 后台 | 前台服务（`mediaPlayback`）+ 通知栏/锁屏三键控制；内置模型走 ExoPlayer，还带音频焦点管理（来电、其它 App 抢焦点时自动暂停） |
| 暂停语义 | 系统 TTS 没有 pause API：暂停 = `stop()` 并按已播时长估算停在第几段第几个字，继续时从那一段重说 |
| 版面 | 米黄/羊皮/护眼/夜间/纯黑五种底色，字号 0.8×~1.9×，阅读页 0.8×~2× 播放倍速 |

## 目录结构

```
app/libs/sherpa-onnx-2.0.4.aar        # 预编译 JNI + native 库
app/src/main/assets/models/matcha-zh/ # 内置模型权重（见「准备素材」）
app/src/main/java/com/pxl/txt2voice/
├── AppContainer.kt          # 应用级依赖与导入状态
├── MainActivity.kt          # 文件选择、通知权限、导航宿主
├── data/
│   ├── Models.kt            # Book / Chapter / Paragraph / Segment
│   ├── TextCodec.kt         # 编码识别
│   ├── ChapterParser.kt     # 章节识别
│   ├── Paragraphs.kt        # 自然段切分
│   ├── BookRepository.kt    # 导入 / 章节索引 / 文本与段落缓存
│   └── SettingsStore.kt     # DataStore 配置（模型、音色、版面）
├── tts/
│   ├── LocalModels.kt       # 内置模型清单、音色表、sherpa-onnx 配置装配
│   ├── ModelStore.kt        # assets → filesDir 的解压与就绪校验
│   ├── LocalTts.kt          # OfflineTts 生命周期与串行合成
│   └── SegmentPlanner.kt    # 段落 → 合成片段（含回映射）
├── narrator/
│   ├── NarratorEngine.kt    # ExoPlayer + 预取队列 + 定时关闭
│   └── NarratorService.kt   # 前台服务 + MediaSessionCompat
└── ui/                      # 书架 / 阅读页 / 设置页
```

## 准备素材

仓库里没带二进制素材，构建前先放好这两处：

```bash
# 1) 推理引擎 AAR（58 MB）
curl -L -o app/libs/sherpa-onnx-2.0.4.aar \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar

# 2) 模型权重（约 360 MB），文件名要与 LocalModels 里的清单一致
H=https://hf-mirror.com
A=app/src/main/assets/models
for f in model.int8.onnx lexicon.txt tokens.txt date.fst number.fst phone.fst new_heteronym.fst; do
  curl -fL -C - -o $A/melo-zh-en/$f $H/csukuangfj/vits-melo-tts-zh_en/resolve/main/$f; done
for f in model-steps-3.onnx lexicon.txt tokens.txt date.fst number.fst phone.fst; do
  curl -fL -C - -o $A/matcha-zh/$f $H/csukuangfj/matcha-icefall-zh-baker/resolve/main/$f; done
curl -fL -C - -o $A/matcha-zh/vocos-22khz-univ.onnx \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/vocoder-models/vocos-22khz-univ.onnx
for f in model.int8.onnx voices.bin tokens.txt lexicon-us-en.txt lexicon-zh.txt date-zh.fst number-zh.fst phone-zh.fst; do
  curl -fL -C - -o $A/kokoro-zh/$f $H/csukuangfj/kokoro-int8-multi-lang-v1_1/resolve/main/$f; done
```

GitHub 直连不上的话，把最后那条换成 `https://gh-proxy.com/https://github.com/...`。

## 构建

```bash
# 需要 JDK 17 与 Android SDK（platform 36、build-tools 36）
echo "sdk.dir=<你的 Android SDK 路径>" > local.properties
./gradlew assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk（约 222 MB）
./gradlew testDebugUnitTest    # 章节识别 / 编码 / 片段规划用例
./gradlew installDebug         # 连上手机后直接安装；APK 较大，走数据线比无线快
```

```bash
./gradlew --stop              # 杀掉所有 daemon，再重跑
./gradlew assembleRelease
# 还报错就清掉被占的中间产物
./gradlew :app:clean assembleRelease
```bash

Gradle wrapper 指向腾讯镜像（`https://mirrors.cloud.tencent.com/gradle/...`），国内拉取更快。

`abiFilters` 只留 `arm64-v8a`（native 库每个 ABI 约 37 MB）。真要覆盖 32 位老机型再加
`armeabi-v7a`，包体还要再涨。

## 模型细节

`LocalModels.configFor` 按 `TtsBackend` 把解压目录装配成 sherpa-onnx 的
`OfflineTtsModelConfig`；目录里缺失的规则 FST 会被自动跳过，所以解压到一半也不会崩。

| 模型 | 后端 | 内置文件 | 采样率 | 音色 | 许可 |
| --- | --- | --- | --- | --- | --- |
| 标贝女声 | Matcha | `model-steps-3.onnx` + `vocos-22khz-univ.onnx` 声码器、`lexicon.txt`、`{phone,number,date}.fst` | 22.05 kHz | 1 | 标贝数据集为非商用授权 |

没打进包的 `dict/`（jieba 词典，约 14 MB）：v2.0.4 的 JNI marshalling 不读 `dict_dir`，带上也没人用。

## 说明

- 没有任何网络请求，也没有网络权限；朗读文本、进度、书架信息只留在本机应用私有目录。
- 解压后额外占用约 129 MB（`filesDir/models/matcha-zh`），设置页点「清理」可释放，下次自动重展开。
- 端侧模型没有情绪控制；要带情感的朗读得走云端（如百炼 Qwen-Audio-TTS 的情感标签）。
- 音频缓存在 `cacheDir/tts`（wav，约 2.9 MB/分钟），超过约 400 MB 时按最后访问时间回收，
  30 分钟内用过的文件不动；删书时同步清理副本。
- 合成失败的片段退避 6 秒再重试，不会在后台空转耗电；切换模型时旧权重会主动释放。
- 国产 ROM（含澎湃 OS）的省电策略可能杀掉后台进程，听书前建议把本 App 的省电策略设为「无限制」。
