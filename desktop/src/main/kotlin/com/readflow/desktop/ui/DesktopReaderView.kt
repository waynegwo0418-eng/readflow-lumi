package com.readflow.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.ui.reader.reflow.SenseGroupEngine
import com.readflow.desktop.DesktopAppState
import com.readflow.desktop.DesktopReadingThemes
import com.readflow.desktop.LocalReadFlowPalette
import com.readflow.desktop.core.DesktopReaderLayoutMode
import com.readflow.desktop.core.LoadedChapter
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlin.math.roundToInt

private data class ReflowDisplayLine(
    val text: String,
    val indentLevel: Int,
    val isParaStart: Boolean,
    val isSentenceBreak: Boolean
)

private val HighlightSwatches = listOf(
    "#FFEB3B" to Color(0xFFFFEB3B),
    "#A5D6A7" to Color(0xFFA5D6A7),
    "#90CAF9" to Color(0xFF90CAF9),
    "#FFAB91" to Color(0xFFFFAB91)
)

@Composable
fun DesktopReaderView(
    book: Book,
    appState: DesktopAppState
) {
    val palette = LocalReadFlowPalette.current
    val paperTheme = remember(appState.readerThemeId, appState.darkTheme) {
        DesktopReadingThemes.firstOrNull { it.id == appState.readerThemeId }
            ?: if (appState.darkTheme) DesktopReadingThemes[3] else DesktopReadingThemes[0]
    }
    val chapters = appState.activeChapters
    val chapter = chapters.getOrNull(appState.currentChapterIndex)

    var showDrawer by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableStateOf(0) } // 0=目录, 1=书签, 2=本章笔记
    var showReflowPanel by remember { mutableStateOf(false) }
    var showSearchPanel by remember { mutableStateOf(false) }
    var searchInput by remember(appState.readerSearchQuery) { mutableStateOf(appState.readerSearchQuery) }
    var showQuickNoteDialog by remember { mutableStateOf(false) }
    var prefillNoteExcerpt by remember { mutableStateOf("") }
    var editingExistingNote by remember { mutableStateOf<Note?>(null) }

    var pageIndex by remember { mutableStateOf(0) }
    var pageCount by remember { mutableStateOf(1) }
    var selectedText by remember { mutableStateOf("") }
    var selectedStart by remember { mutableStateOf(0) }
    var selectedEnd by remember { mutableStateOf(0) }
    var webEngineUnavailableReason by remember { mutableStateOf<String?>(null) }

    val webController = remember { DesktopWebReaderController() }
    val activeFamily = remember(appState.activeFontType, appState.customFonts) {
        appState.resolveActiveFontFamily()
    }
    val renderConfig = remember(
        appState.readerLayoutMode,
        appState.readerFontSizeSp,
        appState.readerLineHeight,
        appState.readerThemeId,
        appState.darkTheme,
        appState.accentHex,
        appState.activeFontType,
        appState.customFonts,
        appState.reflowSettings,
        appState.readerSearchQuery
    ) { appState.buildRenderConfig() }
    val renderConfigJson = remember(renderConfig) { renderConfig.toJsConfigJson() }
    val chapterNotesJson = remember(appState.activeBookNotes, appState.currentChapterIndex) {
        appState.activeChapterNotesJson(appState.currentChapterIndex)
    }

    LaunchedEffect(appState.currentChapterIndex) {
        selectedText = ""
        pageIndex = 0
        pageCount = 1
    }

    val useWebEngine = appState.useWebReaderEngine && webEngineUnavailableReason == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(paperTheme.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> {
                        when {
                            selectedText.isNotEmpty() -> {
                                selectedText = ""
                                webController.clearSelection()
                            }
                            showSearchPanel -> {
                                showSearchPanel = false
                                appState.setActiveSearchQuery("")
                            }
                            showDrawer -> showDrawer = false
                            showReflowPanel -> showReflowPanel = false
                            appState.isFullscreen -> appState.isFullscreen = false
                            else -> appState.closeBook()
                        }
                        true
                    }
                    event.key == Key.F11 -> {
                        appState.isFullscreen = !appState.isFullscreen
                        true
                    }
                    event.isCtrlPressed && event.key == Key.F -> {
                        showSearchPanel = !showSearchPanel
                        true
                    }
                    event.key == Key.DirectionLeft || event.key == Key.PageUp -> {
                        if (useWebEngine && appState.readerLayoutMode != DesktopReaderLayoutMode.SCROLL) {
                            webController.turnPage(-1)
                        } else if (appState.currentChapterIndex > 0) {
                            appState.goToChapter(appState.currentChapterIndex - 1)
                        }
                        true
                    }
                    event.key == Key.DirectionRight || event.key == Key.PageDown || event.key == Key.Spacebar -> {
                        if (useWebEngine && appState.readerLayoutMode != DesktopReaderLayoutMode.SCROLL) {
                            webController.turnPage(1)
                        } else if (appState.currentChapterIndex < chapters.lastIndex) {
                            appState.goToChapter(appState.currentChapterIndex + 1)
                        }
                        true
                    }
                    event.isCtrlPressed && (event.key == Key.Equals || event.key == Key.Plus) -> {
                        appState.updateReaderFontSize(appState.readerFontSizeSp + 1f)
                        true
                    }
                    event.isCtrlPressed && event.key == Key.Minus -> {
                        appState.updateReaderFontSize(appState.readerFontSizeSp - 1f)
                        true
                    }
                    event.isCtrlPressed && event.key == Key.B -> {
                        appState.addBookmarkAtCurrentChapter()
                        true
                    }
                    else -> false
                }
            }
    ) {
        Surface(color = palette.cardBg) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = { appState.closeBook() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回书架", tint = palette.textPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(book.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val pageLabel = if (useWebEngine && appState.readerLayoutMode != DesktopReaderLayoutMode.SCROLL) {
                        " · 第 ${pageIndex + 1}/$pageCount 页"
                    } else ""
                    Text(
                        "${chapter?.title.orEmpty()} · ${appState.currentChapterIndex + 1}/${chapters.size}$pageLabel",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Layout mode switcher (滚动 / 单页 / 双栏)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.bgGray)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DesktopReaderLayoutMode.entries.forEach { mode ->
                        val selected = appState.readerLayoutMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) palette.cardBg else Color.Transparent)
                                .clickable { appState.saveReaderLayoutMode(mode) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                mode.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) palette.accent else palette.textSecondary
                            )
                        }
                    }
                }

                IconButton(onClick = { showSearchPanel = !showSearchPanel }) {
                    Icon(Icons.Rounded.Search, "全文搜索 (Ctrl+F)", tint = if (showSearchPanel) palette.accent else palette.textPrimary)
                }
                OutlinedButton(
                    onClick = { showReflowPanel = !showReflowPanel },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("排版与重排", fontSize = 12.sp)
                }
                IconButton(onClick = { appState.addBookmarkAtCurrentChapter() }) {
                    Icon(Icons.Rounded.BookmarkAdd, "加入书签 (Ctrl+B)", tint = palette.textPrimary)
                }
                IconButton(onClick = {
                    prefillNoteExcerpt = ""
                    showQuickNoteDialog = true
                }) {
                    Icon(Icons.Rounded.EditNote, "记笔记", tint = palette.textPrimary)
                }
                IconButton(onClick = { showDrawer = !showDrawer }) {
                    Icon(Icons.AutoMirrored.Rounded.List, "目录与书签", tint = if (showDrawer) palette.accent else palette.textPrimary)
                }
                IconButton(onClick = { appState.isFullscreen = !appState.isFullscreen }) {
                    Icon(
                        if (appState.isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        "全屏 (F11)",
                        tint = palette.textPrimary
                    )
                }
            }
        }
        HorizontalDivider(color = palette.divider)

        AnimatedVisibility(showReflowPanel) {
            Surface(color = palette.cardBg) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("字号", fontSize = 12.sp, color = palette.textSecondary)
                        OutlinedButton(
                            onClick = { appState.updateReaderFontSize(appState.readerFontSizeSp - 1f) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) { Text("A-") }
                        Text("${appState.readerFontSizeSp.roundToInt()} px", fontSize = 12.sp, color = palette.textPrimary)
                        OutlinedButton(
                            onClick = { appState.updateReaderFontSize(appState.readerFontSizeSp + 1f) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) { Text("A+") }

                        Spacer(Modifier.width(12.dp))
                        Text("行距", fontSize = 12.sp, color = palette.textSecondary)
                        OutlinedButton(
                            onClick = { appState.updateReaderLineHeight(appState.readerLineHeight - 0.1f) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) { Text("-") }
                        Text(String.format("%.1fx", appState.readerLineHeight), fontSize = 12.sp, color = palette.textPrimary)
                        OutlinedButton(
                            onClick = { appState.updateReaderLineHeight(appState.readerLineHeight + 0.1f) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) { Text("+") }

                        Spacer(Modifier.weight(1f))
                        if (webEngineUnavailableReason == null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.bgGray)
                                    .clickable { appState.setWebReaderEngineEnabled(!appState.useWebReaderEngine) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    if (appState.useWebReaderEngine) "内核：富文本排版 (WebKit)" else "内核：轻量原生",
                                    fontSize = 12.sp,
                                    color = palette.accent
                                )
                            }
                        } else {
                            Text("轻量原生模式 ($webEngineUnavailableReason)", fontSize = 11.sp, color = palette.textSecondary)
                        }
                    }

                    DesktopReflowControls(
                        settings = appState.reflowSettings,
                        onSettingsChange = appState::saveReflowSettings
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("纸张背景：", fontSize = 12.sp, color = palette.textSecondary)
                        DesktopReadingThemes.forEach { preset ->
                            val selected = paperTheme.id == preset.id
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(preset.background)
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) palette.accent else palette.divider,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { appState.saveReaderThemeId(preset.id) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(preset.label, fontSize = 12.sp, color = preset.textColor)
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (showDrawer) {
                ReaderDrawerSidebar(
                    chapters = chapters,
                    currentChapterIndex = appState.currentChapterIndex,
                    bookmarks = appState.activeBookBookmarks,
                    notes = appState.activeBookNotes,
                    drawerTab = drawerTab,
                    onTabChange = { drawerTab = it },
                    onJumpChapter = {
                        appState.goToChapter(it)
                        showDrawer = false
                    },
                    onDeleteBookmark = appState::deleteBookmark,
                    onEditNote = { editingExistingNote = it },
                    onDeleteNote = appState::deleteNote
                )
                Box(Modifier.fillMaxHeight().width(1.dp).background(palette.divider))
            }

            if (showSearchPanel) {
                val hits = remember(searchInput, chapters) {
                    if (searchInput.trim().length >= 1) appState.searchInActiveBook(searchInput) else emptyList()
                }
                Surface(modifier = Modifier.width(310.dp).fillMaxHeight(), color = palette.cardBg) {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("全书搜索", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    showSearchPanel = false
                                    appState.setActiveSearchQuery("")
                                },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "关闭搜索", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        SearchInputBar(
                            value = searchInput,
                            onValueChange = {
                                searchInput = it
                                appState.setActiveSearchQuery(it)
                            },
                            placeholder = "输入关键词定位全书章节",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            if (searchInput.isBlank()) "输入关键词开始检索" else "找到 ${hits.size} 处匹配",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(hits, key = { "${it.chapterIndex}-${it.matchOffset}" }) { hit ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.bgGray)
                                        .clickable {
                                            appState.setActiveSearchQuery(searchInput)
                                            appState.goToChapter(hit.chapterIndex)
                                        }
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(hit.chapterTitle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(hit.snippet, fontSize = 12.sp, color = palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxHeight().width(1.dp).background(palette.divider))
            }

            // Main Reading Canvas + Floating Selection Action Bar
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (chapter != null) {
                    if (useWebEngine) {
                        val chapterUrl = appState.assetServer.chapterUrl(book.id, chapter.index)
                        DesktopWebReaderPane(
                            chapterUrl = chapterUrl,
                            configJson = renderConfigJson,
                            notesJson = chapterNotesJson,
                            searchQuery = appState.readerSearchQuery,
                            isPagedMode = appState.readerLayoutMode != DesktopReaderLayoutMode.SCROLL,
                            controller = webController,
                            onSelectionChanged = { txt, s, e ->
                                selectedText = txt
                                selectedStart = s
                                selectedEnd = e
                            },
                            onPageStateChanged = { idx, cnt ->
                                pageIndex = idx
                                pageCount = cnt
                            },
                            onBoundaryChapterTurn = { dir ->
                                val next = appState.currentChapterIndex + dir
                                if (next in 0..chapters.lastIndex) {
                                    appState.goToChapter(next)
                                }
                            },
                            onHighlightClicked = { noteId ->
                                editingExistingNote = appState.activeBookNotes.firstOrNull { it.id == noteId }
                            },
                            onEngineUnavailable = { reason ->
                                webEngineUnavailableReason = reason
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LightweightNativeReaderBody(
                            chapter = chapter,
                            chaptersCount = chapters.size,
                            appState = appState,
                            activeFamily = activeFamily,
                            paperTextColor = paperTheme.textColor
                        )
                    }
                }

                // Paged bottom overlay arrows in paged modes
                if (useWebEngine && appState.readerLayoutMode != DesktopReaderLayoutMode.SCROLL) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { webController.turnPage(-1) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("上一页", fontSize = 12.sp)
                        }
                        Surface(shape = RoundedCornerShape(12.dp), color = palette.cardBg.copy(alpha = 0.88f)) {
                            Text(
                                "${pageIndex + 1} / $pageCount",
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = { webController.turnPage(1) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                        ) {
                            Text("下一页", fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                // Floating selection highlight & note toolbar
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp)
                ) {
                    androidx.compose.animation.AnimatedVisibility(visible = selectedText.isNotBlank()) {
                        Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = palette.cardBg,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HighlightSwatches.forEach { (hex, color) ->
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(1.dp, palette.divider, CircleShape)
                                        .clickable {
                                            appState.addHighlightFromSelection(
                                                selectedText = selectedText,
                                                startOffset = selectedStart,
                                                endOffset = selectedEnd,
                                                colorHex = hex
                                            )
                                            selectedText = ""
                                            webController.clearSelection()
                                        }
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.bgGray)
                                    .clickable {
                                        prefillNoteExcerpt = selectedText
                                        selectedText = ""
                                        webController.clearSelection()
                                        showQuickNoteDialog = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.EditNote, null, tint = palette.accent, modifier = Modifier.size(15.dp))
                                Text("写笔记", fontSize = 12.sp, color = palette.textPrimary)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.bgGray)
                                    .clickable {
                                        runCatching {
                                            Toolkit.getDefaultToolkit().systemClipboard
                                                .setContents(StringSelection(selectedText), null)
                                            appState.statusMessage = "已复制到剪贴板"
                                        }
                                        selectedText = ""
                                        webController.clearSelection()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                                Text("复制", fontSize = 12.sp, color = palette.textPrimary)
                            }
                            IconButton(
                                onClick = {
                                    selectedText = ""
                                    webController.clearSelection()
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "取消", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    if (showQuickNoteDialog) {
        var excerpt by remember(prefillNoteExcerpt) { mutableStateOf(prefillNoteExcerpt) }
        var idea by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showQuickNoteDialog = false },
            title = { Text("添加书摘与批注") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlainInputBar(excerpt, { excerpt = it }, "摘录金句（选填）", Modifier.fillMaxWidth())
                    PlainInputBar(idea, { idea = it }, "记录此刻的想法（选填）", Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        appState.addHighlightFromSelection(excerpt, 0, excerpt.length, appState.accentHex, idea)
                        showQuickNoteDialog = false
                    },
                    enabled = excerpt.isNotBlank() || idea.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showQuickNoteDialog = false }) { Text("取消") } }
        )
    }

    editingExistingNote?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.note) }
        AlertDialog(
            onDismissRequest = { editingExistingNote = null },
            title = { Text("编辑高亮与笔记") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (target.selectedText.isNotBlank()) {
                        Text("原文：${target.selectedText}", fontSize = 12.sp, color = palette.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    PlainInputBar(text, { text = it }, "补充或修改笔记内容", Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        appState.updateNoteContent(target.id, text.trim())
                        editingExistingNote = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) { Text("保存") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        appState.deleteNote(target.id)
                        editingExistingNote = null
                    }) { Text("删除高亮", color = palette.destructive) }
                    TextButton(onClick = { editingExistingNote = null }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun ReaderDrawerSidebar(
    chapters: List<LoadedChapter>,
    currentChapterIndex: Int,
    bookmarks: List<com.huangder.lumibooks.domain.model.Bookmark>,
    notes: List<Note>,
    drawerTab: Int,
    onTabChange: (Int) -> Unit,
    onJumpChapter: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onEditNote: (Note) -> Unit,
    onDeleteNote: (Long) -> Unit
) {
    val palette = LocalReadFlowPalette.current
    Surface(modifier = Modifier.width(310.dp).fillMaxHeight(), color = palette.cardBg) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "目录 (${chapters.size})",
                    "书签 (${bookmarks.size})",
                    "笔记 (${notes.size})"
                ).forEachIndexed { idx, label ->
                    val selected = drawerTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.accent else palette.bgGray)
                            .clickable { onTabChange(idx) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, fontSize = 11.sp, color = if (selected) palette.onAccent else palette.textPrimary)
                    }
                }
            }
            when (drawerTab) {
                0 -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(chapters, key = { it.index }) { item ->
                        val selected = item.index == currentChapterIndex
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardBg)
                                .clickable { onJumpChapter(item.index) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                item.title,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) palette.accent else palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                1 -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(bookmarks, key = { "${it.id}-${it.createdAt}" }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgGray)
                                .clickable { onJumpChapter(bm.chapterIndex) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bm.title.ifBlank { "第 ${bm.chapterIndex + 1} 章" }, fontSize = 13.sp, color = palette.textPrimary)
                                if (bm.remark.isNotBlank()) {
                                    Text(bm.remark, fontSize = 11.sp, color = palette.textSecondary)
                                }
                            }
                            IconButton(onClick = { onDeleteBookmark(bm.id) }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.Delete, "删除书签", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
                else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(notes, key = { "${it.id}-${it.createdAt}" }) { note ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgGray)
                                .clickable { onJumpChapter(note.chapterIndex) }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("第 ${note.chapterIndex + 1} 章", fontSize = 11.sp, color = palette.accent, modifier = Modifier.weight(1f))
                                Text("编辑", fontSize = 11.sp, color = palette.textSecondary, modifier = Modifier.clickable { onEditNote(note) })
                                Spacer(Modifier.width(8.dp))
                                Text("删除", fontSize = 11.sp, color = palette.destructive, modifier = Modifier.clickable { onDeleteNote(note.id) })
                            }
                            if (note.selectedText.isNotBlank()) {
                                Text(note.selectedText, fontSize = 12.sp, color = palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (note.note.isNotBlank()) {
                                Text("笔记：${note.note}", fontSize = 11.sp, color = palette.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LightweightNativeReaderBody(
    chapter: LoadedChapter,
    chaptersCount: Int,
    appState: DesktopAppState,
    activeFamily: androidx.compose.ui.text.font.FontFamily,
    paperTextColor: Color
) {
    val palette = LocalReadFlowPalette.current
    val scrollState = rememberScrollState()
    val paragraphs = remember(chapter.index, chapter.plainText) {
        chapter.plainText.split(Regex("\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    }
    val reflow = appState.reflowSettings
    val renderedLines = remember(paragraphs, reflow) { buildDesktopReflowLines(paragraphs, reflow) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .fillMaxHeight()
                .verticalScroll(scrollState)
                .padding(horizontal = 42.dp, vertical = 32.dp)
        ) {
            Text(
                chapter.title,
                fontSize = (appState.readerFontSizeSp + 6f).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = activeFamily,
                color = paperTextColor
            )
            Spacer(Modifier.height(22.dp))

            renderedLines.forEachIndexed { idx, line ->
                if (line.isParaStart && idx > 0) {
                    if (reflow.isActive && reflow.paraMarkerStyle == ReadFlowParaMarkerStyle.DIVIDER) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.65f))
                        Spacer(Modifier.height(10.dp))
                    } else {
                        Spacer(Modifier.height(12.dp))
                    }
                } else if (line.isSentenceBreak) {
                    Spacer(Modifier.height(6.dp))
                }

                val indentDp = when (line.indentLevel) {
                    1 -> 24.dp
                    2 -> 46.dp
                    else -> 0.dp
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = indentDp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (line.isParaStart && reflow.isActive) {
                        when (reflow.paraMarkerStyle) {
                            ReadFlowParaMarkerStyle.BAR -> Box(
                                Modifier.padding(end = 10.dp).size(width = 3.dp, height = 16.dp)
                                    .clip(RoundedCornerShape(2.dp)).background(palette.accent.copy(alpha = 0.72f))
                            )
                            ReadFlowParaMarkerStyle.DOT -> Box(
                                Modifier.padding(end = 10.dp).size(6.dp)
                                    .clip(CircleShape).background(palette.accent.copy(alpha = 0.75f))
                            )
                            ReadFlowParaMarkerStyle.DIVIDER, ReadFlowParaMarkerStyle.NONE -> Unit
                        }
                    }
                    Text(
                        text = line.text,
                        fontSize = appState.readerFontSizeSp.sp,
                        lineHeight = (appState.readerFontSizeSp * appState.readerLineHeight).sp,
                        fontFamily = activeFamily,
                        color = paperTextColor
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(
                    onClick = { appState.goToChapter(appState.currentChapterIndex - 1) },
                    enabled = appState.currentChapterIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("上一章")
                }
                Button(
                    onClick = { appState.goToChapter(appState.currentChapterIndex + 1) },
                    enabled = appState.currentChapterIndex < chaptersCount - 1,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text("下一章")
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun buildDesktopReflowLines(
    paragraphs: List<String>,
    settings: ReadFlowReflowSettings
): List<ReflowDisplayLine> {
    if (!settings.isActive) {
        return paragraphs.mapIndexed { idx, para ->
            ReflowDisplayLine(para, 0, idx > 0, false)
        }
    }

    val result = mutableListOf<ReflowDisplayLine>()
    for (para in paragraphs) {
        val sentences = SenseGroupEngine.splitSentencesBilingual(para)
        if (sentences.isEmpty()) continue
        var firstInPara = true
        for ((sIdx, sSpan) in sentences.withIndex()) {
            if (settings.mode == ReadFlowReflowMode.SENTENCE) {
                result += ReflowDisplayLine(sSpan.text.trim(), 0, firstInPara, !firstInPara && sIdx > 0)
                firstInPara = false
            } else {
                val chunks = SenseGroupEngine.segmentSenseGroupsDP(sSpan.text, settings.rhythm, viewportChars = 42.0)
                if (chunks.isEmpty()) {
                    result += ReflowDisplayLine(sSpan.text.trim(), 0, firstInPara, !firstInPara && sIdx > 0)
                    firstInPara = false
                } else {
                    chunks.forEachIndexed { cIdx, chunk ->
                        val indent = if (settings.cascadeIndent) chunk.indentLevel else 0
                        result += ReflowDisplayLine(chunk.text.trim(), indent, firstInPara, !firstInPara && cIdx == 0 && sIdx > 0)
                        firstInPara = false
                    }
                }
            }
        }
    }
    return result
}
