package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFormat
import com.huangder.lumibooks.domain.model.Bookmark
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.DEFAULT_APP_ACCENT_HEX
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.domain.model.WebdavConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopLibraryStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `persists books, progress, organization, notes, stats, and WebDAV settings`() {
        val paths = DesktopAppPaths(tempFolder.newFolder("readflow-data"))
        val store = DesktopLibraryStore(paths.databaseFile)

        val book = Book(
            id = "book-1",
            title = "测试书名",
            author = "作者甲",
            filePath = paths.booksDir.resolve("book-1.epub").absolutePath,
            coverPath = null,
            format = BookFormat.EPUB,
            lastReadTime = 1000L,
            readingProgress = 0.25f,
            createdAt = 900L,
            isPinned = true
        )
        store.upsertBook(book)

        val loaded = store.getAllBooks()
        assertEquals(1, loaded.size)
        assertEquals("测试书名", loaded.first().title)
        assertTrue(loaded.first().isPinned)

        store.setFavorite("book-1", true)
        assertTrue(store.getBookById("book-1")!!.isFavorite)

        store.updateProgress("book-1", 0.75f, "{\"ch\":3}", 2000L)
        assertEquals(0.75f, store.getBookById("book-1")!!.readingProgress, 0.001f)

        // Folders and tags
        val folder = store.createFolder("哲学")
        val tag = store.createTag("精读")
        store.assignBookToFolder("book-1", folder.id, true)
        store.assignBookTag("book-1", tag.id, true)
        assertEquals(1, store.getAllBookFolderLinks().size)
        assertEquals(1, store.getAllBookTagLinks().size)

        // Bookmarks and notes
        val bm = store.addBookmark(Bookmark(bookId = "book-1", chapterIndex = 2, position = 0.4f, title = "第二章", createdAt = 1234L))
        assertEquals(1, store.getBookmarksForBook("book-1").size)
        val note = store.addNote(
            Note(
                bookId = "book-1",
                chapterIndex = 2,
                startPosition = 0,
                endPosition = 8,
                selectedText = "摘录原文片段",
                note = "原始想法",
                color = "#E85D5D",
                createdAt = 1500L
            )
        )
        store.updateNoteContent(note.id, "更新后的想法")
        assertEquals("更新后的想法", store.getAllNotes().first().note)

        // Reading records
        val now = System.currentTimeMillis()
        store.recordReadingSession("book-1", 120_000L, now - 120_000L, now)
        assertEquals(120_000L, store.getTotalReadingDurationMs())
        assertEquals(14, store.getDailyTotals(14).size)
        assertEquals(120_000L, store.getReadingDurationByBook()["book-1"])

        // Appearance, reflow, fonts
        assertEquals(DEFAULT_APP_ACCENT_HEX, store.getAccentHex())
        store.saveAccentHex("#007AFF")
        assertEquals("#007AFF", store.getAccentHex())
        store.saveBookshelfLayout("spine")
        assertEquals("spine", store.getBookshelfLayout())
        store.saveReaderThemeId("sepia")
        assertEquals("sepia", store.getReaderThemeId())

        val reflow = ReadFlowReflowSettings(
            mode = ReadFlowReflowMode.CASCADE,
            rhythm = ReadFlowCascadeRhythm.RELAXED,
            cascadeIndent = false,
            paraMarkerStyle = ReadFlowParaMarkerStyle.DOT
        )
        store.saveReflowSettings(reflow)
        assertEquals(reflow, store.getReflowSettings())

        val presets = listOf(CustomFontPreset("online_lxgw", "C:/fonts/lxgw.ttf", "霞鹜文楷"))
        store.saveCustomFonts(presets)
        assertEquals(presets, store.getCustomFonts())
        store.saveActiveFontType("custom:online_lxgw")
        assertEquals("custom:online_lxgw", store.getActiveFontType())

        // WebDAV config & password round-trip
        val dav = WebdavConfig(enabled = true, serverUrl = "https://dav.example.com/dav/", username = "reader", syncPath = "LumiBooks")
        store.saveWebdavConfig(dav)
        store.saveWebdavPassword("secret-pass-123")
        assertEquals("https://dav.example.com/dav", store.getWebdavConfig().serverUrl)
        assertEquals("secret-pass-123", store.getWebdavPassword())

        store.deleteBookmark(bm.id)
        assertTrue(store.getBookmarksForBook("book-1").isEmpty())
        store.deleteBook("book-1")
        assertTrue(store.getAllBooks().isEmpty())
        assertFalse(store.getDarkMode())
    }
}
