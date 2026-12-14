package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFormat
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DesktopReaderHtmlBuilderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `rewrites EPUB relative resources and embeds reflow script and custom font`() {
        val chapter = LoadedChapter(
            index = 0,
            title = "测试章节",
            plainText = "这是一段用于测试重排与图片重写的文字。",
            htmlContent = """<p>正文内容</p><img src="../Images/pic 1.png"/>""",
            href = "OEBPS/Text/ch1.xhtml",
            baseDir = "OEBPS/Text",
            stylesheetHrefs = listOf("OEBPS/Styles/main.css")
        )
        val config = DesktopReaderRenderConfig(
            layoutMode = DesktopReaderLayoutMode.TWO_PAGE,
            fontSizeSp = 20f,
            fontUrl = "http://127.0.0.1:12345/font/online_lxgw",
            fontFormat = "ttf",
            reflowSettings = ReadFlowReflowSettings(
                mode = ReadFlowReflowMode.CASCADE,
                rhythm = ReadFlowCascadeRhythm.BALANCED
            )
        )
        val html = DesktopReaderHtmlBuilder.buildChapterHtml(
            chapter = chapter,
            bookId = "bk-1",
            config = config,
            notes = listOf(
                Note(
                    id = 1L,
                    bookId = "bk-1",
                    chapterIndex = 0,
                    startPosition = 0,
                    endPosition = 4,
                    selectedText = "正文内容",
                    note = "",
                    color = "#FFEB3B",
                    createdAt = 100L
                )
            )
        )

        assertTrue(html.contains("/book/bk-1/OEBPS/Styles/main.css"))
        assertTrue(html.contains("/book/bk-1/OEBPS/Images/pic%201.png"))
        assertTrue(html.contains("@font-face"))
        assertTrue(html.contains("rfApplyReflow"))
        assertTrue(html.contains("\"two_page\""))
    }

    @Test
    fun `asset server serves chapter html, EPUB assets, and blocks path traversal`() {
        val paths = DesktopAppPaths(tempFolder.newFolder("rf-http"))
        val store = DesktopLibraryStore(paths.databaseFile)
        val epubFile = File(tempFolder.root, "sample.epub")
        ZipOutputStream(epubFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/dot.png"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        val book = Book(
            id = "bk-http",
            title = "HTTP测试",
            author = "Tester",
            filePath = epubFile.absolutePath,
            coverPath = null,
            format = BookFormat.EPUB,
            lastReadTime = 1L,
            readingProgress = 0f,
            createdAt = 1L
        )
        store.upsertBook(book)
        val chapter = LoadedChapter(
            index = 0,
            title = "第一章",
            plainText = "测试",
            htmlContent = """<p>测试</p><img src="../Images/dot.png"/>""",
            href = "OEBPS/Text/ch1.xhtml",
            baseDir = "OEBPS/Text"
        )

        DesktopBookAssetServer(store).use { server ->
            server.setActiveBook(book, listOf(chapter), DesktopReaderRenderConfig(), emptyList())

            val chConn = URL(server.chapterUrl("bk-http", 0)).openConnection() as HttpURLConnection
            assertEquals(200, chConn.responseCode)
            val html = chConn.inputStream.bufferedReader().use { it.readText() }
            assertTrue(html.contains("/book/bk-http/OEBPS/Images/dot.png"))

            val imgConn = URL("${server.baseUrl}/book/bk-http/OEBPS/Images/dot.png").openConnection() as HttpURLConnection
            assertEquals(200, imgConn.responseCode)
            assertEquals("image/png", imgConn.contentType)
            assertEquals(4, imgConn.inputStream.readBytes().size)

            val traversalConn = URL("${server.baseUrl}/book/bk-http/..%2Fsecret.txt").openConnection() as HttpURLConnection
            assertEquals(403, traversalConn.responseCode)
        }
    }
}
