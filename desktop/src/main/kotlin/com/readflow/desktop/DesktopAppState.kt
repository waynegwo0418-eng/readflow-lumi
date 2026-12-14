package com.readflow.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFolderLink
import com.huangder.lumibooks.domain.model.BookTagLink
import com.huangder.lumibooks.domain.model.Bookmark
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.DEFAULT_APP_ACCENT_HEX
import com.huangder.lumibooks.domain.model.DailyTotal
import com.huangder.lumibooks.domain.model.FontDownloadState
import com.huangder.lumibooks.domain.model.LibraryFolder
import com.huangder.lumibooks.domain.model.LibraryTag
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.OnlineFontItem
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.domain.model.WebdavConfig
import com.readflow.desktop.core.DesktopAppPaths
import com.readflow.desktop.core.DesktopBookAssetServer
import com.readflow.desktop.core.DesktopBookLoader
import com.readflow.desktop.core.DesktopBookSearch
import com.readflow.desktop.core.DesktopFontManager
import com.readflow.desktop.core.DesktopLibraryStore
import com.readflow.desktop.core.DesktopReaderHtmlBuilder
import com.readflow.desktop.core.DesktopReaderLayoutMode
import com.readflow.desktop.core.DesktopReaderRenderConfig
import com.readflow.desktop.core.DesktopSearchHit
import com.readflow.desktop.core.DesktopWebdavSyncEngine
import com.readflow.desktop.core.LoadedChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class DesktopTab(val label: String) {
    HOME("首页"),
    BOOKSHELF("书架"),
    STATISTICS("统计"),
    NOTES("笔记"),
    FONTS("字体中心"),
    SETTINGS("设置")
}

class DesktopAppState(private val scope: CoroutineScope) {
    val paths: DesktopAppPaths = DesktopAppPaths.default()
    private val store = DesktopLibraryStore(paths.databaseFile)
    private val fontManager = DesktopFontManager(paths, store)
    private val webdavEngine = DesktopWebdavSyncEngine()
    val assetServer = DesktopBookAssetServer(store)

    var selectedTab by mutableStateOf(DesktopTab.BOOKSHELF)
    var books by mutableStateOf<List<Book>>(emptyList())
        private set
    var folders by mutableStateOf<List<LibraryFolder>>(emptyList())
        private set
    var tags by mutableStateOf<List<LibraryTag>>(emptyList())
        private set
    var bookFolderLinks by mutableStateOf<List<BookFolderLink>>(emptyList())
        private set
    var bookTagLinks by mutableStateOf<List<BookTagLink>>(emptyList())
        private set
    var allNotes by mutableStateOf<List<Note>>(emptyList())
        private set
    var activeBookBookmarks by mutableStateOf<List<Bookmark>>(emptyList())
        private set

    var dailyTotals by mutableStateOf<List<DailyTotal>>(emptyList())
        private set
    var totalReadingMs by mutableStateOf(0L)
        private set
    var readingDurationByBook by mutableStateOf<Map<String, Long>>(emptyMap())
        private set

    var reflowSettings by mutableStateOf(ReadFlowReflowSettings.DEFAULT)
        private set
    var customFonts by mutableStateOf<List<CustomFontPreset>>(emptyList())
        private set
    var activeFontType by mutableStateOf("system")
        private set
    var darkTheme by mutableStateOf(false)
        private set
    var accentHex by mutableStateOf(DEFAULT_APP_ACCENT_HEX)
        private set
    var bookshelfLayout by mutableStateOf("grid")
        private set
    var readerThemeId by mutableStateOf("paper_white")
        private set
    var readerFontSizeSp by mutableStateOf(19f)
    var readerLayoutMode by mutableStateOf(DesktopReaderLayoutMode.SCROLL)
        private set
    var readerLineHeight by mutableStateOf(1.65f)
        private set
    var useWebReaderEngine by mutableStateOf(true)
        private set
    var isFullscreen by mutableStateOf(false)
    var activeBookNotes by mutableStateOf<List<Note>>(emptyList())
        private set
    var readerSearchQuery by mutableStateOf("")
        private set

    var webdavConfig by mutableStateOf(WebdavConfig())
        private set
    var webdavPassword by mutableStateOf("")
        private set
    var isWebdavSyncing by mutableStateOf(false)
        private set
    var webdavStatusText by mutableStateOf<String?>(null)

    var activeBook by mutableStateOf<Book?>(null)
        private set
    var activeChapters by mutableStateOf<List<LoadedChapter>>(emptyList())
        private set
    var currentChapterIndex by mutableStateOf(0)
        private set
    private var readerSessionStartedAtMs: Long = 0L

    var onlineFonts by mutableStateOf<List<OnlineFontItem>>(emptyList())
        private set
    var catalogLoading by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf<String?>(null)

    val downloadStates: StateFlow<Map<String, FontDownloadState>>
        get() = fontManager.downloadStates

    private val loadedFontCache = mutableMapOf<String, FontFamily>()

    init {
        refreshFromStore()
        loadOnlineFonts(forceRefresh = false)
    }

    private fun refreshFromStore() {
        books = store.getAllBooks()
        folders = store.getAllFolders()
        tags = store.getAllTags()
        bookFolderLinks = store.getAllBookFolderLinks()
        bookTagLinks = store.getAllBookTagLinks()
        allNotes = store.getAllNotes()
        dailyTotals = store.getDailyTotals(14)
        totalReadingMs = store.getTotalReadingDurationMs()
        readingDurationByBook = store.getReadingDurationByBook()

        reflowSettings = store.getReflowSettings()
        customFonts = store.getCustomFonts()
        activeFontType = store.getActiveFontType()
        darkTheme = store.getDarkMode()
        accentHex = store.getAccentHex()
        bookshelfLayout = store.getBookshelfLayout()
        readerThemeId = store.getReaderThemeId()
        readerLayoutMode = DesktopReaderLayoutMode.fromKey(store.getReaderLayoutMode())
        readerLineHeight = store.getReaderLineHeight()
        useWebReaderEngine = store.getUseWebReaderEngine()
        webdavConfig = store.getWebdavConfig()
        webdavPassword = store.getWebdavPassword()
        activeBook?.let { opened ->
            activeBookBookmarks = store.getBookmarksForBook(opened.id)
            activeBookNotes = store.getNotesForBook(opened.id)
            assetServer.updateRenderState(buildRenderConfig(), activeBookNotes)
        }
    }

    fun resolveActiveFontFamily(): FontFamily {
        if (!activeFontType.startsWith("custom:")) return FontFamily.Default
        val presetId = activeFontType.removePrefix("custom:")
        val preset = customFonts.firstOrNull { it.id == presetId } ?: return FontFamily.Default
        val file = File(preset.path)
        if (!file.isFile) return FontFamily.Default
        return loadedFontCache.getOrPut(file.absolutePath) {
            runCatching { FontFamily(Font(file)) }.getOrDefault(FontFamily.Default)
        }
    }

    fun resolvePresetFontFamily(preset: CustomFontPreset?): FontFamily {
        if (preset == null) return FontFamily.Default
        val file = File(preset.path)
        if (!file.isFile) return FontFamily.Default
        return loadedFontCache.getOrPut(file.absolutePath) {
            runCatching { FontFamily(Font(file)) }.getOrDefault(FontFamily.Default)
        }
    }

    fun handleDroppedFiles(files: List<File>) {
        if (files.isEmpty()) return
        val bookExts = setOf("epub", "txt", "md", "markdown")
        val fontExts = setOf("ttf", "otf", "ttc")
        val droppedBooks = files.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in bookExts }
        val droppedFonts = files.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in fontExts }

        if (droppedBooks.isNotEmpty()) importFiles(droppedBooks)
        droppedFonts.forEach { importLocalFontFile(it) }
        if (droppedBooks.isEmpty() && droppedFonts.isEmpty()) {
            statusMessage = "暂只支持拖入 .epub / .txt / .md 电子书或 .ttf / .otf / .ttc 字体文件"
        }
    }

    fun importFiles(files: List<File>) {
        if (files.isEmpty()) return
        scope.launch {
            var importedCount = 0
            var lastError: String? = null
            withContext(Dispatchers.IO) {
                for (file in files) {
                    val result = runCatching {
                        val book = DesktopBookLoader.importBook(file, paths)
                        store.upsertBook(book)
                    }
                    if (result.isSuccess) importedCount++
                    else lastError = result.exceptionOrNull()?.message
                }
            }
            refreshFromStore()
            statusMessage = when {
                importedCount > 0 && lastError == null -> "已导入 $importedCount 本书籍"
                importedCount > 0 -> "已导入 $importedCount 本书籍（部分失败：$lastError）"
                lastError != null -> "导入失败：$lastError"
                else -> null
            }
            if (importedCount > 0 && activeBook == null) {
                selectedTab = DesktopTab.BOOKSHELF
            }
        }
    }

    fun importLocalFontFile(file: File) {
        scope.launch {
            val res = withContext(Dispatchers.IO) { fontManager.importLocalFont(file) }
            res.onSuccess { preset ->
                customFonts = store.getCustomFonts()
                selectFont(preset.fontTypeKey)
                statusMessage = "已导入字体：${preset.name}"
            }.onFailure { err ->
                statusMessage = err.message ?: "字体导入失败"
            }
        }
    }

    fun openBook(book: Book, targetChapterIndex: Int? = null) {
        scope.launch {
            flushReadingSession()
            val chapters = withContext(Dispatchers.IO) { DesktopBookLoader.loadChapters(book) }
            if (chapters.isEmpty()) {
                statusMessage = "未能解析章节内容：${book.title}"
                return@launch
            }
            val savedChapter = targetChapterIndex?.coerceIn(0, chapters.lastIndex)
                ?: ((book.readingProgress.coerceIn(0f, 1f)) * (chapters.size - 1))
                    .toInt()
                    .coerceIn(0, chapters.lastIndex)
            activeChapters = chapters
            currentChapterIndex = savedChapter
            activeBook = book
            readerSearchQuery = ""
            activeBookNotes = store.getNotesForBook(book.id)
            assetServer.setActiveBook(book, chapters, buildRenderConfig(), activeBookNotes)
            readerSessionStartedAtMs = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                store.updateProgress(book.id, book.readingProgress, book.locatorJson, readerSessionStartedAtMs)
            }
            refreshFromStore()
        }
    }

    fun goToChapter(index: Int) {
        val book = activeBook ?: return
        if (activeChapters.isEmpty()) return
        flushReadingSession()
        readerSessionStartedAtMs = System.currentTimeMillis()
        val clamped = index.coerceIn(0, activeChapters.lastIndex)
        currentChapterIndex = clamped
        val progress = if (activeChapters.size <= 1) 1f else clamped.toFloat() / (activeChapters.size - 1).toFloat()
        scope.launch(Dispatchers.IO) {
            store.updateProgress(book.id, progress, null, readerSessionStartedAtMs)
            val updatedBooks = store.getAllBooks()
            val totals = store.getDailyTotals(14)
            val totalMs = store.getTotalReadingDurationMs()
            val byBook = store.getReadingDurationByBook()
            withContext(Dispatchers.Main) {
                books = updatedBooks
                dailyTotals = totals
                totalReadingMs = totalMs
                readingDurationByBook = byBook
            }
        }
    }

    fun closeBook() {
        flushReadingSession()
        isFullscreen = false
        readerSearchQuery = ""
        activeBook = null
        activeChapters = emptyList()
        activeBookBookmarks = emptyList()
        activeBookNotes = emptyList()
        refreshFromStore()
    }

    fun dispose() {
        closeBook()
        assetServer.close()
    }

    private fun flushReadingSession() {
        val opened = activeBook ?: return
        val started = readerSessionStartedAtMs
        if (started <= 0L) return
        val now = System.currentTimeMillis()
        val elapsed = now - started
        readerSessionStartedAtMs = 0L
        if (elapsed >= 5_000L) {
            store.recordReadingSession(opened.id, elapsed, started, now)
        }
    }

    fun deleteBook(book: Book) {
        scope.launch {
            if (activeBook?.id == book.id) closeBook()
            withContext(Dispatchers.IO) {
                store.deleteBook(book.id)
                runCatching { File(book.filePath).delete() }
                book.coverPath?.let { cover -> runCatching { File(cover).delete() } }
            }
            refreshFromStore()
        }
    }

    fun toggleFavorite(book: Book) {
        scope.launch(Dispatchers.IO) {
            store.setFavorite(book.id, !book.isFavorite)
            val list = store.getAllBooks()
            withContext(Dispatchers.Main) { books = list }
        }
    }

    fun togglePinned(book: Book) {
        scope.launch(Dispatchers.IO) {
            store.setPinned(book.id, !book.isPinned)
            val list = store.getAllBooks()
            withContext(Dispatchers.Main) { books = list }
        }
    }

    fun createFolder(name: String) {
        runCatching { store.createFolder(name) }
            .onSuccess { refreshFromStore() }
            .onFailure { statusMessage = it.message }
    }

    fun deleteFolder(folderId: String) {
        store.deleteFolder(folderId)
        refreshFromStore()
    }

    fun toggleBookInFolder(bookId: String, folderId: String, assigned: Boolean) {
        store.assignBookToFolder(bookId, folderId, assigned)
        bookFolderLinks = store.getAllBookFolderLinks()
    }

    fun createTag(name: String) {
        runCatching { store.createTag(name) }
            .onSuccess { refreshFromStore() }
            .onFailure { statusMessage = it.message }
    }

    fun deleteTag(tagId: String) {
        store.deleteTag(tagId)
        refreshFromStore()
    }

    fun toggleBookTag(bookId: String, tagId: String, assigned: Boolean) {
        store.assignBookTag(bookId, tagId, assigned)
        bookTagLinks = store.getAllBookTagLinks()
    }

    fun addBookmarkAtCurrentChapter(remark: String = "") {
        val book = activeBook ?: return
        val chapter = activeChapters.getOrNull(currentChapterIndex) ?: return
        val now = System.currentTimeMillis()
        val progress = if (activeChapters.size <= 1) 0f else currentChapterIndex.toFloat() / (activeChapters.size - 1).toFloat()
        store.addBookmark(
            Bookmark(
                bookId = book.id,
                chapterIndex = chapter.index,
                position = progress,
                title = chapter.title,
                createdAt = now,
                remark = remark.trim()
            )
        )
        activeBookBookmarks = store.getBookmarksForBook(book.id)
        statusMessage = "已添加书签：${chapter.title}"
    }

    fun deleteBookmark(id: Long) {
        val bookId = activeBook?.id ?: return
        store.deleteBookmark(id)
        activeBookBookmarks = store.getBookmarksForBook(bookId)
    }

    fun addQuickNote(selectedText: String, noteText: String, colorHex: String = "#E85D5D") {
        addHighlightFromSelection(selectedText, 0, selectedText.length, colorHex, noteText)
    }

    fun addHighlightFromSelection(
        selectedText: String,
        startOffset: Int,
        endOffset: Int,
        colorHex: String,
        noteText: String = ""
    ) {
        val book = activeBook ?: return
        val now = System.currentTimeMillis()
        store.addNote(
            Note(
                bookId = book.id,
                chapterIndex = currentChapterIndex,
                startPosition = startOffset,
                endPosition = endOffset,
                selectedText = selectedText.trim(),
                note = noteText.trim(),
                color = colorHex,
                createdAt = now,
                type = if (noteText.isNotBlank()) "note" else "highlight"
            )
        )
        allNotes = store.getAllNotes()
        activeBookNotes = store.getNotesForBook(book.id)
        assetServer.updateRenderState(buildRenderConfig(), activeBookNotes)
        statusMessage = if (noteText.isNotBlank()) "已保存划线批注" else "已添加高亮划线"
    }

    fun searchInActiveBook(query: String): List<DesktopSearchHit> =
        DesktopBookSearch.search(activeChapters, query)

    fun setActiveSearchQuery(query: String) {
        readerSearchQuery = query
        syncRenderServerState()
    }

    fun buildRenderConfig(): DesktopReaderRenderConfig {
        val theme = DesktopReadingThemes.firstOrNull { it.id == readerThemeId }
            ?: if (darkTheme) DesktopReadingThemes[3] else DesktopReadingThemes[0]
        val customPreset = if (activeFontType.startsWith("custom:")) {
            val id = activeFontType.removePrefix("custom:")
            customFonts.firstOrNull { it.id == id }
        } else null
        val fontFile = customPreset?.path?.let(::File)?.takeIf { it.isFile }
        return DesktopReaderRenderConfig(
            layoutMode = readerLayoutMode,
            fontSizeSp = readerFontSizeSp,
            lineHeight = readerLineHeight,
            backgroundHex = theme.backgroundHex,
            textHex = theme.textHex,
            accentHex = accentHex,
            fontUrl = if (fontFile != null && customPreset != null) assetServer.fontUrl(customPreset) else null,
            fontFormat = fontFile?.extension?.lowercase(Locale.ROOT),
            reflowSettings = reflowSettings,
            searchQuery = readerSearchQuery
        )
    }

    fun activeChapterNotesJson(chapterIndex: Int = currentChapterIndex): String =
        DesktopReaderHtmlBuilder.notesToJson(activeBookNotes.filter { it.chapterIndex == chapterIndex })

    private fun syncRenderServerState() {
        assetServer.updateRenderState(buildRenderConfig(), activeBookNotes)
    }

    fun updateNoteContent(id: Long, noteText: String) {
        store.updateNoteContent(id, noteText)
        allNotes = store.getAllNotes()
        activeBook?.let { activeBookNotes = store.getNotesForBook(it.id) }
        syncRenderServerState()
    }

    fun deleteNote(id: Long) {
        store.deleteNote(id)
        allNotes = store.getAllNotes()
        activeBook?.let { activeBookNotes = store.getNotesForBook(it.id) }
        syncRenderServerState()
    }

    fun saveReflowSettings(settings: ReadFlowReflowSettings) {
        reflowSettings = settings
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveReflowSettings(settings) }
    }

    fun loadOnlineFonts(forceRefresh: Boolean = false) {
        if (!forceRefresh && onlineFonts.isNotEmpty()) return
        scope.launch {
            catalogLoading = true
            try {
                onlineFonts = fontManager.fetchCatalog(forceRefresh = forceRefresh)
            } finally {
                catalogLoading = false
            }
        }
    }

    fun downloadOnlineFont(item: OnlineFontItem) {
        scope.launch {
            val res = fontManager.downloadCatalogFont(item)
            res.onSuccess { preset ->
                customFonts = store.getCustomFonts()
                selectFont(preset.fontTypeKey)
                statusMessage = "字体 ${preset.name} 已下载并启用"
            }
        }
    }

    fun downloadCustomFontUrl(url: String, name: String) {
        scope.launch {
            val res = fontManager.downloadCustomUrlFont(url, name)
            res.onSuccess { preset ->
                customFonts = store.getCustomFonts()
                selectFont(preset.fontTypeKey)
                statusMessage = "字体 ${preset.name} 已下载并启用"
            }
        }
    }

    fun cancelFontDownload(fontId: String) {
        fontManager.cancelDownload(fontId)
    }

    fun selectFont(fontTypeKey: String) {
        activeFontType = fontTypeKey
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveActiveFontType(fontTypeKey) }
    }

    fun deleteCustomFont(presetId: String) {
        scope.launch {
            withContext(Dispatchers.IO) { fontManager.deletePreset(presetId) }
            customFonts = store.getCustomFonts()
            activeFontType = store.getActiveFontType()
        }
    }

    fun toggleDarkMode(enabled: Boolean) {
        darkTheme = enabled
        scope.launch(Dispatchers.IO) { store.saveDarkMode(enabled) }
    }

    fun saveAccentHex(hex: String) {
        accentHex = hex
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveAccentHex(hex) }
    }

    fun saveBookshelfLayout(layout: String) {
        bookshelfLayout = layout
        scope.launch(Dispatchers.IO) { store.saveBookshelfLayout(layout) }
    }

    fun saveReaderThemeId(id: String) {
        readerThemeId = id
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveReaderThemeId(id) }
    }

    fun saveReaderLayoutMode(mode: DesktopReaderLayoutMode) {
        readerLayoutMode = mode
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveReaderLayoutMode(mode.key) }
    }

    fun updateReaderLineHeight(value: Float) {
        readerLineHeight = value.coerceIn(1.2f, 2.4f)
        syncRenderServerState()
        scope.launch(Dispatchers.IO) { store.saveReaderLineHeight(readerLineHeight) }
    }

    fun updateReaderFontSize(sp: Float) {
        readerFontSizeSp = sp.coerceIn(13f, 34f)
        syncRenderServerState()
    }

    fun setWebReaderEngineEnabled(enabled: Boolean) {
        useWebReaderEngine = enabled
        scope.launch(Dispatchers.IO) { store.saveUseWebReaderEngine(enabled) }
    }

    fun saveWebdavSettings(config: WebdavConfig, password: String) {
        val norm = config.normalized()
        webdavConfig = norm
        webdavPassword = password
        scope.launch(Dispatchers.IO) {
            store.saveWebdavConfig(norm)
            store.saveWebdavPassword(password)
        }
    }

    fun testWebdavConnection(config: WebdavConfig, password: String) {
        saveWebdavSettings(config, password)
        scope.launch {
            webdavStatusText = "正在测试连接…"
            val res = webdavEngine.testConnection(config, password)
            webdavStatusText = res.fold(
                onSuccess = { it },
                onFailure = { "连接失败：${it.message}" }
            )
            statusMessage = webdavStatusText
        }
    }

    fun syncWebdavNow(config: WebdavConfig = webdavConfig, password: String = webdavPassword) {
        if (isWebdavSyncing) return
        saveWebdavSettings(config.copy(enabled = true), password)
        scope.launch {
            isWebdavSyncing = true
            try {
                val result = webdavEngine.syncNow(
                    config = config.copy(enabled = true),
                    password = password,
                    paths = paths,
                    store = store,
                    onProgress = { msg -> webdavStatusText = msg }
                )
                result.onSuccess { summary ->
                    refreshFromStore()
                    webdavStatusText = summary.message
                    statusMessage = summary.message
                }.onFailure { err ->
                    webdavStatusText = "同步失败：${err.message}"
                    statusMessage = webdavStatusText
                }
            } finally {
                isWebdavSyncing = false
            }
        }
    }
}
