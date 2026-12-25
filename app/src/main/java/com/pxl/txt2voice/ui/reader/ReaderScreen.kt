package com.pxl.txt2voice.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.PlayArrow
import com.pxl.txt2voice.ui.theme.FormatSize
import com.pxl.txt2voice.ui.theme.GraphicEq
import com.pxl.txt2voice.ui.theme.Pause
import com.pxl.txt2voice.ui.theme.Schedule
import com.pxl.txt2voice.ui.theme.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pxl.txt2voice.AppContainer
import com.pxl.txt2voice.R
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.data.Chapter
import com.pxl.txt2voice.data.Paragraph
import com.pxl.txt2voice.data.PaperTheme
import com.pxl.txt2voice.data.ReaderMode
import com.pxl.txt2voice.narrator.NarrationState
import com.pxl.txt2voice.narrator.SleepMode
import com.pxl.txt2voice.ui.settings.Patch
import com.pxl.txt2voice.ui.settings.VoicePanel
import com.pxl.txt2voice.ui.theme.ReadingSerif
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Sheet { NONE, CHAPTERS, VOICE, DISPLAY }

/** 进入某一章时希望落在的页。 */
private enum class Anchor { TOP, BOTTOM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit) {
    val engine = AppContainer.narrator
    val settings by AppContainer.settings.settings.collectAsStateWithLifecycle(AppContainer.settings.current)
    val library by AppContainer.books.library.collectAsStateWithLifecycle()
    val narration by engine.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val entry = library.firstOrNull { it.book.id == bookId }
    val chapters = entry?.chapters ?: emptyList()
    val chapterCount = chapters.size

    var shownChapter by remember(bookId) { mutableIntStateOf(entry?.book?.lastChapter ?: 0) }
    var paragraphs by remember(bookId) { mutableStateOf<List<Paragraph>>(emptyList()) }
    /** 连续滚动时已展开的章节块，覆盖 [firstIdx, lastIdx]，可以往两头长。 */
    var blocks by remember(bookId) { mutableStateOf<List<ChapterBlock>>(emptyList()) }
    var firstIdx by remember(bookId) { mutableIntStateOf(0) }
    var lastIdx by remember(bookId) { mutableIntStateOf(0) }
    /** 扩窗互斥标记：故意不参与 LaunchedEffect 的 key，写它会把自己取消掉。 */
    var edgeBusy by remember(bookId) { mutableStateOf(false) }
    var navTarget by remember(bookId) { mutableStateOf<Pair<Int, Int>?>(null) }
    /** 翻页模式下当前页第一个自然段，播放从这里开始。 */
    var pageTopPara by remember(bookId) { mutableIntStateOf(0) }
    var pages by remember(bookId) { mutableStateOf<List<Page>>(emptyList()) }
    var readyFor by remember(bookId) { mutableIntStateOf(-1) }
    var anchor by remember(bookId) { mutableStateOf(Anchor.TOP) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }

    val listState = rememberLazyListState()
    val paperBg = Color(settings.paper.background)
    val paperOn = Color(settings.paper.onBackground)
    val chapterIndex = if (chapters.isEmpty()) 0 else shownChapter.coerceIn(0, chapterCount - 1)
    val chapter = chapters.getOrNull(chapterIndex)
    val paging = settings.readerMode == ReaderMode.PAGER

    suspend fun loadBlock(index: Int): ChapterBlock? {
        val ch = chapters.getOrNull(index) ?: return null
        val ps = withContext(Dispatchers.IO) { AppContainer.books.paragraphs(bookId, ch) }
        if (ps.isEmpty()) {
            android.util.Log.w("Txt2Voice", "loadBlock($index) 段落为空 chapter=${ch.start}..${ch.end}")
            return null
        }
        return ChapterBlock(index, ch.title, ps)
    }

    /** 重新锚定到某一章：窗口收缩成单章，并把列表滚到目标段落。 */
    LaunchedEffect(navTarget, chapterCount) {
        val target = navTarget ?: return@LaunchedEffect
        val block = loadBlock(target.first) ?: return@LaunchedEffect
        android.util.Log.d("Txt2Voice", "锚定第 ${target.first} 章，${block.paragraphs.size} 段")
        blocks = listOf(block)
        firstIdx = target.first
        lastIdx = target.first
        shownChapter = target.first
        paragraphs = block.paragraphs
        readyFor = -1
        if (!paging) listState.scrollToItem(rowIndexOf(blocks, target.first, target.second) ?: 1)
    }

    // 进入阅读页：正在朗读这本书时只把视图对到当前段落，别把播放掐断；
    // 换书或没在播才按上次进度重新开一段（也不自动开声）
    LaunchedEffect(bookId, chapterCount) {
        if (chapters.isEmpty()) return@LaunchedEffect
        if (narration.active && narration.bookId == bookId) {
            navTarget = narration.chapterIndex to narration.paraIndex
        } else {
            val index = (entry?.book?.lastChapter ?: 0).coerceIn(0, chapterCount - 1)
            navTarget = index to (entry?.book?.lastParagraph ?: 0)
            engine.open(bookId, index, entry?.book?.lastParagraph ?: 0, autoPlay = false)
        }
    }

    // 引擎推进章节：窗口里已经有就只挪高亮，没有才重新锚定
    LaunchedEffect(narration.chapterIndex) {
        val ci = narration.chapterIndex
        if (ci < 0 || ci == shownChapter) return@LaunchedEffect
        if (ci in firstIdx..lastIdx && blocks.any { it.index == ci }) {
            shownChapter = ci
        } else {
            anchor = Anchor.TOP
            navTarget = ci to narration.paraIndex
        }
    }

    // 连续滚动：滑到底补下一章，滑到顶补上一章（往上补完要把视口挪回去，否则会跳）
    LaunchedEffect(
        listState.canScrollForward,
        listState.canScrollBackward,
        listState.firstVisibleItemIndex,
        blocks.size,
        paging,
    ) {
        if (paging || edgeBusy || blocks.isEmpty() || chapters.isEmpty()) return@LaunchedEffect
        if (listState.layoutInfo.totalItemsCount == 0) return@LaunchedEffect
        if (!listState.canScrollForward && lastIdx < chapters.lastIndex) {
            edgeBusy = true
            val block = loadBlock(lastIdx + 1)
            if (block != null) {
                blocks = blocks + block
                lastIdx += 1
            }
            edgeBusy = false
        } else if (!listState.canScrollBackward && listState.firstVisibleItemIndex == 0 && firstIdx > 0) {
            edgeBusy = true
            val before = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            val block = loadBlock(firstIdx - 1)
            if (block != null) {
                blocks = listOf(block) + blocks
                firstIdx -= 1
                val keep = (before?.index ?: 0) + block.paragraphs.size + 1
                listState.scrollToItem(keep, before?.offset ?: 0)
            }
            edgeBusy = false
        }
    }

    val metrics = rememberPageMetrics(viewport.width, viewport.height, settings.fontScale)
    LaunchedEffect(paragraphs, metrics.charsPerLine, metrics.linesPerPage, paging, shownChapter) {
        pages = if (paging && metrics.usable) {
            withContext(Dispatchers.Default) { Paginator.paginate(paragraphs, metrics) }
        } else {
            emptyList()
        }
        readyFor = if (pages.isNotEmpty()) shownChapter else -1
    }

    val isActive = narration.active && narration.chapterIndex == chapterIndex
    val highlight = if (isActive) narration.paraIndex else -1
    val highlightRow = remember(blocks, narration.chapterIndex, highlight) {
        if (highlight < 0) -1 else (rowIndexOf(blocks, narration.chapterIndex, highlight) ?: -1)
    }

    LaunchedEffect(highlightRow, narration.paraFraction, narration.playing) {
        if (paging || !settings.autoScroll || highlightRow < 0) return@LaunchedEffect
        if (!(narration.playing || narration.buffering)) return@LaunchedEffect
        val target = highlightRow
        val info = listState.layoutInfo
        val shown = info.visibleItemsInfo.firstOrNull { it.index == target }
        val comfortable = shown != null && shown.offset > 24 && shown.offset < viewport.height - 120
        if (!comfortable) listState.animateScrollToItem(target, -(viewport.height / 5).coerceAtLeast(1))
    }

    /** 翻到章外：在听就顺带把朗读切过去，否则只是看着翻页。 */
    fun turnChapter(dir: Int) {
        val target = chapterIndex + dir
        if (target !in chapters.indices) return
        anchor = if (dir > 0) Anchor.TOP else Anchor.BOTTOM
        val listening = narration.active && (narration.playing || narration.buffering)
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { AppContainer.books.paragraphs(bookId, chapters[target]) }
            if (loaded.isEmpty()) return@launch
            if (!listening) navTarget = target to if (dir > 0) 0 else loaded.lastIndex
            engine.open(
                bookId = bookId,
                chapterIndex = target,
                paraIndex = if (dir > 0) 0 else loaded.lastIndex,
                autoPlay = listening,
            )
        }
    }

    /** 从当前屏幕上第一行正文开始朗读。 */
    fun startReading() {
        val (ci, pi) = if (paging) {
            chapterIndex to pageTopPara
        } else {
            visibleTopParagraph(listState, chapterIndex)
        }
        android.util.Log.d("Txt2Voice", "从第 $ci 章第 $pi 段开始朗读")
        scope.launch { engine.open(bookId, ci, pi, autoPlay = true) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(paperBg)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            ReaderTopBar(
                title = entry?.book?.title ?: "阅读",
                subtitle = if (chapters.isEmpty()) "" else "${chapter?.title.orEmpty()} · ${chapterIndex + 1}/$chapterCount",
                paperOn = paperOn,
                sleepOn = narration.sleepMode != SleepMode.OFF,
                onBack = onBack,
                onChapters = { sheet = Sheet.CHAPTERS },
                onVoice = { sheet = Sheet.VOICE },
                onDisplay = { sheet = Sheet.DISPLAY },
                speaking = narration.playing || narration.buffering,
            )

            Box(Modifier.weight(1f)) {
                if (paging) {
                    PagerBody(
                        ready = readyFor == chapterIndex,
                        pages = pages,
                        paragraphs = paragraphs,
                        chapterIndex = chapterIndex,
                        chapterCount = chapterCount,
                        anchor = anchor,
                        highlight = highlight,
                        follow = settings.autoScroll && narration.active,
                        paperOn = paperOn,
                        accent = MaterialTheme.colorScheme.primary,
                        fontScale = settings.fontScale,
                        onViewport = { viewport = it },
                        onEdge = { turnChapter(it) },
                        onPageTop = { pageTopPara = it },
                    )
                } else {
                    ScrollBody(
                        blocks = blocks,
                        listState = listState,
                        activeChapter = if (isActive) narration.chapterIndex else -1,
                        highlight = highlight,
                        fraction = narration.paraFraction,
                        fontScale = settings.fontScale,
                        paperOn = paperOn,
                        accent = MaterialTheme.colorScheme.primary,
                        onViewport = { viewport = it },
                    )
                }
            }
        }

    }

    if (sheet != Sheet.NONE) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            // 音色/引擎/倍速在面板里点下去就已经生效（VoicePanel 的 onLocalChange），
            // 关面板时不能再 revoice，否则会把当前段落从头念一遍
            onDismissRequest = { sheet = Sheet.NONE },
            sheetState = sheetState,
        ) {
            when (sheet) {
                Sheet.CHAPTERS -> ChapterSheet(chapters, chapterIndex, paragraphs.size) { ci ->
                    scope.launch {
                        anchor = Anchor.TOP
                        sheet = Sheet.NONE
                        navTarget = ci to 0
                        engine.open(bookId, ci, 0, autoPlay = true)
                    }
                }

                Sheet.VOICE -> NarrationSheet(
                    settings = settings,
                    narration = narration,
                    onStart = { startReading() },
                    patch = { AppContainer.settings.patch(it) },
                )

                Sheet.DISPLAY -> DisplaySheet(settings)

                Sheet.NONE -> Unit
            }
        }
    }
}

// ---- 连续滚动 ----

@Composable
private fun ScrollBody(
    blocks: List<ChapterBlock>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    activeChapter: Int,
    highlight: Int,
    fraction: Float,
    fontScale: Float,
    paperOn: Color,
    accent: Color,
    onViewport: (IntSize) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { onViewport(it.size) },
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        blocks.forEach { block ->
            item(key = "title-${block.index}") {
                Text(
                    block.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = ReadingSerif,
                    fontWeight = FontWeight.Bold,
                    color = paperOn,
                    modifier = Modifier.padding(top = 14.dp, bottom = 14.dp),
                )
            }
            items(block.paragraphs.size, key = { i -> "p-${block.index}-$i" }) { i ->
                ParagraphRow(
                    text = block.paragraphs[i].text,
                    highlighted = activeChapter == block.index && i == highlight,
                    fraction = if (activeChapter == block.index && i == highlight) fraction else 0f,
                    fontScale = fontScale,
                    paperOn = paperOn,
                    accent = accent,
                )
            }
        }
    }
}

/** 展平行号：每章一个标题行 + 若干段落行。 */
private fun rowIndexOf(blocks: List<ChapterBlock>, chapterIndex: Int, paraIndex: Int): Int? {
    var row = 0
    blocks.forEach { block ->
        if (block.index == chapterIndex) return row + 1 + paraIndex
        row += 1 + block.paragraphs.size
    }
    return null
}

private data class ChapterBlock(val index: Int, val title: String, val paragraphs: List<Paragraph>)

@Composable
private fun ParagraphRow(
    text: String,
    highlighted: Boolean,
    fraction: Float,
    fontScale: Float,
    paperOn: Color,
    accent: Color,
    onClick: (() -> Unit)? = null,
) {
    val click = onClick?.let { handler -> Modifier.clickable { handler() } } ?: Modifier
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                if (highlighted) accent.copy(alpha = 0.12f) else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .then(click)
            .padding(start = if (highlighted) 12.dp else 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = ReadingSerif,
                fontSize = (17.5f * fontScale).sp,
                lineHeight = (31f * fontScale).sp,
                textAlign = TextAlign.Justify,
            ),
            color = if (highlighted) accent else paperOn.copy(alpha = 0.9f),
        )
        if (highlighted && fraction > 0f) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp),
                trackColor = Color.Transparent,
            )
        }
    }
}

// ---- 左右翻页 ----

@Composable
private fun PagerBody(
    ready: Boolean,
    pages: List<Page>,
    paragraphs: List<Paragraph>,
    chapterIndex: Int,
    anchor: Anchor,
    chapterCount: Int,
    highlight: Int,
    follow: Boolean,
    paperOn: Color,
    accent: Color,
    fontScale: Float,
    onViewport: (IntSize) -> Unit,
    onEdge: (Int) -> Unit,
    onPageTop: (Int) -> Unit,
) {
    if (!ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        }
        return
    }
    val scope = rememberCoroutineScope()
    key(chapterIndex, pages.size, anchor) {
        val initial = if (anchor == Anchor.BOTTOM) pages.size else 1
        val state = rememberPagerState(initialPage = initial) { pages.size + 2 }

        // 左右越界 = 跨章
        LaunchedEffect(state.currentPage, pages.size) {
            when (state.currentPage) {
                0 -> if (chapterIndex > 0) onEdge(-1)
                pages.size + 1 -> if (chapterIndex + 1 < chapterCount) onEdge(1)
            }
        }

        LaunchedEffect(state.currentPage, pages) {
            val idx = (state.currentPage - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            pages.getOrNull(idx)?.let { onPageTop(it.firstPara) }
        }

        // 朗读跟页：当前段落到新一页时自动翻过去
        LaunchedEffect(highlight, follow) {
            if (!follow || highlight < 0) return@LaunchedEffect
            val target = pages.indexOfFirst { page -> page.chunks.any { it.paraIndex == highlight } }
            if (target >= 0 && target + 1 != state.currentPage) scope.launch { state.animateScrollToPage(target + 1) }
        }

        HorizontalPager(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { onViewport(it.size) },
        ) { slot ->
            val last = pages.size + 1
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(slot) {
                        detectTapGestures { offset ->
                            val forward = offset.x > size.width * 0.38f
                            val next = (state.currentPage + if (forward) 1 else -1).coerceIn(0, last)
                            scope.launch { state.animateScrollToPage(next) }
                        }
                    }
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                when (slot) {
                    0 -> EdgePage(label = if (chapterIndex > 0) "已是本章首页 · 继续右滑看上一章" else "已是本书开头", paperOn = paperOn)
                    last -> EdgePage(label = if (chapterIndex + 1 < chapterCount) "本章读完 · 继续左滑接下一章" else "本章读完", paperOn = paperOn)
                    else -> {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 58.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            pages[slot - 1].chunks.forEach { chunk ->
                                val text = paragraphs.getOrNull(chunk.paraIndex)?.text?.substring(chunk.from, chunk.to).orEmpty()
                                ParagraphRow(
                                    text = text,
                                    highlighted = chunk.paraIndex == highlight,
                                    fraction = 0f,
                                    fontScale = fontScale,
                                    paperOn = paperOn,
                                    accent = accent,
                                )
                            }
                        }
                    }
                }
                Text(
                    if (slot in 1..pages.size) "${slot} / ${pages.size}" else " ",
                    style = MaterialTheme.typography.bodySmall,
                    color = paperOn.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun EdgePage(label: String, paperOn: Color) {
    Box(Modifier.fillMaxSize().padding(bottom = 28.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = paperOn.copy(alpha = 0.55f))
    }
}

/** 取列表里第一个完整可见的正文行所属的 (章节, 段落)。 */
private fun visibleTopParagraph(
    listState: androidx.compose.foundation.lazy.LazyListState,
    fallbackChapter: Int,
): Pair<Int, Int> {
    val items = listState.layoutInfo.visibleItemsInfo
    val row = items.firstOrNull { (it.key as? String)?.startsWith("p-") == true } ?: return fallbackChapter to 0
    val parts = (row.key as String).removePrefix("p-").split("-")
    val ci = parts.getOrNull(0)?.toIntOrNull() ?: return fallbackChapter to 0
    val pi = parts.getOrNull(1)?.toIntOrNull() ?: return ci to 0
    return ci to pi
}

// ---- 朗读面板 ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NarrationSheet(
    settings: AppSettings,
    narration: NarrationState,
    onStart: () -> Unit,
    patch: Patch,
) {
    val engine = AppContainer.narrator
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("朗读", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text(
                if (narration.segmentCount > 0) "${(narration.segmentIndex + 1).coerceAtLeast(0)}/${narration.segmentCount} 段" else "未开始",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        if (narration.error != null) {
            Text(narration.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { engine.previousChapter() }) {
                Icon(painterResource(R.drawable.ic_prev), "上一章")
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(66.dp)
                    .clickable { if (!narration.active) onStart() else engine.toggle() },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (narration.buffering && !narration.playing) {
                        CircularProgressIndicator(
                            Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            if (narration.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            if (narration.playing) "暂停" else "播放",
                            Modifier.size(30.dp),
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
            IconButton(onClick = { engine.nextChapter() }) {
                Icon(painterResource(R.drawable.ic_next), "下一章")
            }
            IconButton(onClick = { engine.stop() }) {
                Icon(Icons.Outlined.Stop, "停止播放")
            }
            SpeedControl(speed = narration.speed, onSpeed = { engine.setSpeed(it) }, modifier = Modifier.weight(1f))
        }

        LinearProgressIndicator(
            progress = {
                if (narration.segmentCount > 0) {
                    ((narration.segmentIndex.coerceAtLeast(0) + narration.paraFraction) / narration.segmentCount).coerceIn(0f, 1f)
                } else {
                    0f
                }
            },
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )

        Column {
            Text("定时关闭", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.size(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(
                    selected = narration.sleepMode == SleepMode.OFF,
                    onClick = { engine.cancelSleep() },
                    label = { Text("关闭") },
                )
                FilterChip(
                    selected = narration.sleepMode == SleepMode.CHAPTER_END,
                    onClick = { engine.sleepAtChapterEnd() },
                    label = { Text("本章结束") },
                )
                listOf(2, 3, 5, 10).forEach { count ->
                    FilterChip(
                        selected = narration.sleepMode == SleepMode.CHAPTER_COUNT &&
                            narration.sleepChaptersTotal == count,
                        onClick = { engine.sleepAfterChapters(count) },
                        label = { Text("${count}章") },
                    )
                }
                listOf(5, 10, 15, 20, 30, 45, 60, 90, 120).forEach { minutes ->
                    FilterChip(
                        selected = narration.sleepMode == SleepMode.COUNTDOWN &&
                            abs(narration.sleepRemainingMs - minutes * 60_000L) < 1500L,
                        onClick = { engine.setSleepTimer(minutes) },
                        label = { Text("${minutes}分") },
                    )
                }
            }
            Spacer(Modifier.size(10.dp))
            CustomSleepRow { value, byChapters ->
                if (byChapters) engine.sleepAfterChapters(value) else engine.setSleepTimer(value)
            }
            when {
                narration.sleepMode == SleepMode.CHAPTER_COUNT && narration.sleepChaptersLeft > 0 -> Text(
                    "还剩 ${narration.sleepChaptersLeft} 章后停止",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 6.dp),
                )

                narration.sleepMode == SleepMode.COUNTDOWN && narration.sleepRemainingMs > 0 -> Text(
                    "还剩 ${formatRemaining(narration.sleepRemainingMs)} 后停止",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 6.dp),
                )

                narration.sleepMode == SleepMode.CHAPTER_END -> Text(
                    "这一章读完就停",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        HorizontalDivider()

        VoicePanel(
            settings = settings,
            patch = patch,
            onLocalChange = { engine.revoice() },
        )
    }
}

// ---- 其它面板 ----

@Composable
private fun ReaderTopBar(
    title: String,
    subtitle: String,
    paperOn: Color,
    sleepOn: Boolean,
    speaking: Boolean,
    onBack: () -> Unit,
    onChapters: () -> Unit,
    onVoice: () -> Unit,
    onDisplay: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = paperOn) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = paperOn, maxLines = 1)
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = paperOn.copy(alpha = 0.65f),
                    maxLines = 1,
                )
            }
        }
        if (sleepOn) {
            Icon(Icons.Outlined.Schedule, "定时中", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(4.dp))
        }
        TopAction(Icons.AutoMirrored.Outlined.List, "章节", onChapters)
        Box {
            TopAction(Icons.Outlined.GraphicEq, "朗读", onVoice)
            if (speaking) {
                Box(
                    Modifier
                        .size(7.dp)
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
        TopAction(Icons.Outlined.FormatSize, "版面", onDisplay)
    }
}

@Composable
private fun TopAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label) }
}

/** 手填定时：填数字，选单位（章 / 分），点设定或键盘回车生效。 */
@Composable
private fun CustomSleepRow(onApply: (value: Int, byChapters: Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var byChapters by remember { mutableStateOf(true) }

    fun commit() {
        val n = text.toIntOrNull() ?: return
        onApply(if (byChapters) n.coerceIn(1, 999) else n.coerceIn(1, 1440), byChapters)
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NumberField(text, { text = it }, "章 / 分", onSubmit = { commit() })
        FilterChip(selected = byChapters, onClick = { byChapters = true }, label = { Text("章") })
        FilterChip(selected = !byChapters, onClick = { byChapters = false }, label = { Text("分") })
        MiniAction("设定", enabled = (text.toIntOrNull() ?: 0) > 0, onClick = { commit() })
    }
}

/**
 * 紧凑数字输入框。Material3 这个版本的 OutlinedTextField(value, onValueChange, …)
 * 没有 contentPadding 参数，想要和 chip 等高只能自己画。
 */
@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
) {
    Box(
        Modifier
            .width(96.dp)
            .height(34.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = { onValueChange(it.filter(Char::isDigit).take(5)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 跟输入框等高的小按钮。 */
@Composable
private fun MiniAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.height(32.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 剩余毫秒 → mm:ss。 */
private fun formatRemaining(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(total / 60, total % 60)
}

@Composable
private fun SpeedControl(speed: Float, onSpeed: (Float) -> Unit, modifier: Modifier = Modifier) {
    val values = listOf(1.0f, 1.5f, 2.0f)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        values.forEach { v ->
            val selected = abs(speed - v) < 0.01f
            Text(
                "${v}",
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .clickable { onSpeed(v) }
                    .padding(horizontal = 6.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun ChapterSheet(chapters: List<Chapter>, current: Int, paraCount: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text("章节列表", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "共 ${chapters.size} 章 · 当前章 ${paraCount} 个自然段",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(12.dp))
        var jump by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NumberField(
                jump,
                { jump = it },
                "第几章",
                onSubmit = {
                    jump.toIntOrNull()?.let { onSelect((it - 1).coerceIn(0, chapters.lastIndex)) }
                },
            )
            MiniAction("跳转", enabled = (jump.toIntOrNull() ?: 0) > 0) {
                jump.toIntOrNull()?.let { onSelect((it - 1).coerceIn(0, chapters.lastIndex)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        // 打开面板时先把列表滚到正在读的章节附近，几千章的书不用从头翻
        val listState = rememberLazyListState()
        LaunchedEffect(Unit) {
            // 只在打开面板时定位一次，免得用户自己翻列表时被朗读进度拽走
            if (current > 0) listState.scrollToItem((current - 2).coerceAtLeast(0))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.height(420.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(chapters.size) { i ->
                val selected = i == current
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(i) },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.width(34.dp),
                        )
                        Text(chapters[i].title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DisplaySheet(settings: AppSettings) {
    val scope = rememberCoroutineScope()
    var scale by remember(settings.fontScale) { mutableStateOf(settings.fontScale) }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text("版面", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("字号", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(44.dp))
            Slider(
                value = scale,
                onValueChange = { scale = it },
                onValueChangeFinished = {
                    scope.launch { AppContainer.settings.patch { s -> s.copy(fontScale = scale) } }
                },
                valueRange = 0.8f..1.9f,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${(17.5f * scale).roundToInt()}pt",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("翻页方式", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.readerMode == mode,
                    onClick = { scope.launch { AppContainer.settings.patch { s -> s.copy(readerMode = mode) } } },
                    label = { Text(mode.label) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            settings.readerMode.desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(16.dp))
        Text("底色", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaperTheme.entries.forEach { theme ->
                val selected = settings.paper == theme
                Box(
                    Modifier
                        .size(width = 56.dp, height = 44.dp)
                        .background(Color(theme.background), RoundedCornerShape(12.dp))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable {
                            scope.launch { AppContainer.settings.patch { s -> s.copy(paper = theme) } }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(theme.label, style = MaterialTheme.typography.bodySmall, color = Color(theme.onBackground))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = settings.autoScroll,
                onCheckedChange = { v ->
                    scope.launch { AppContainer.settings.patch { s -> s.copy(autoScroll = v) } }
                },
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    if (settings.readerMode == ReaderMode.PAGER) "朗读时自动翻页" else "朗读时自动滚动",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    if (settings.readerMode == ReaderMode.PAGER) "关掉后需要自己滑到下一页" else "跟读时把当前段滚到视野上方",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = settings.autoNextChapter,
                onCheckedChange = { v ->
                    scope.launch { AppContainer.settings.patch { s -> s.copy(autoNextChapter = v) } }
                },
            )
            Spacer(Modifier.width(10.dp))
            Text("自动朗读下一章", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(28.dp))
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(total / 60, total % 60)
}
