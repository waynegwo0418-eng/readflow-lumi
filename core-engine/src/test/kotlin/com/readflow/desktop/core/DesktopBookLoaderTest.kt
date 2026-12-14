package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.BookFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DesktopBookLoaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `imports UTF-8 and GB18030 TXT files and splits chapters`() {
        val paths = DesktopAppPaths(tempFolder.newFolder("rf-txt"))
        val txtContent = """
            第一章 山雨欲来
            夜色沉沉，山风穿过松林。远处的灯火微微摇曳。
            
            第二章 黎明将至
            晨雾散尽，阳光照亮石阶。
        """.trimIndent()
        val gbFile = File(tempFolder.root, "gbk_sample.txt")
        gbFile.writeBytes(txtContent.toByteArray(Charset.forName("GB18030")))

        val imported = DesktopBookLoader.importBook(gbFile, paths)
        assertEquals(BookFormat.TXT, imported.format)
        assertEquals("gbk_sample", imported.title)

        val chapters = DesktopBookLoader.loadChapters(imported)
        assertEquals(2, chapters.size)
        assertEquals("第一章 山雨欲来", chapters[0].title)
        assertTrue(chapters[0].plainText.contains("夜色沉沉"))
        assertEquals("第二章 黎明将至", chapters[1].title)
        assertTrue(chapters[1].plainText.contains("晨雾散尽"))
    }

    @Test
    fun `imports Markdown files and renders sections`() {
        val paths = DesktopAppPaths(tempFolder.newFolder("rf-md"))
        val mdFile = File(tempFolder.root, "notes.md")
        mdFile.writeText(
            "# 引言\n\n第一段内容。\n\n## 第二节\n\n第二段内容。",
            Charsets.UTF_8
        )

        val imported = DesktopBookLoader.importBook(mdFile, paths)
        assertEquals(BookFormat.MARKDOWN, imported.format)
        val chapters = DesktopBookLoader.loadChapters(imported)
        assertEquals(2, chapters.size)
        assertEquals("引言", chapters[0].title)
        assertTrue(chapters[0].htmlContent.contains("<p>第一段内容。</p>"))
        assertEquals("第二节", chapters[1].title)
    }

    @Test
    fun `imports minimal EPUB archive and extracts metadata and spine chapters`() {
        val paths = DesktopAppPaths(tempFolder.newFolder("rf-epub"))
        val epubFile = File(tempFolder.root, "mini.epub")
        ZipOutputStream(epubFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(
                """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>微型测试书</dc:title>
                    <dc:creator>ReadFlow</dc:creator>
                  </metadata>
                  <manifest>
                    <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                  </spine>
                </package>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/text/ch1.xhtml"))
            zip.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml">
                  <body>
                    <h1>第一章 起点</h1>
                    <p>这是来自 EPUB 的第一段文字。</p>
                  </body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val imported = DesktopBookLoader.importBook(epubFile, paths)
        assertEquals(BookFormat.EPUB, imported.format)
        assertEquals("微型测试书", imported.title)
        assertEquals("ReadFlow", imported.author)

        val chapters = DesktopBookLoader.loadChapters(imported)
        assertEquals(1, chapters.size)
        assertEquals("第一章 起点", chapters[0].title)
        assertTrue(chapters[0].plainText.contains("这是来自 EPUB 的第一段文字。"))
    }
}
