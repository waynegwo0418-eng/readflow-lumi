package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFormat
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile

data class LoadedChapter(
    val index: Int,
    val title: String,
    val plainText: String,
    val htmlContent: String,
    val href: String = "",
    val baseDir: String = "",
    val stylesheetHrefs: List<String> = emptyList()
)

object DesktopBookLoader {
    private val chapterHeadingRegex = Regex(
        """^\s*(?:第[零一二三四五六七八九十百千万0-9]+[章节回卷集部篇](?:[：:\s].*)?|Chapter\s+(?:[0-9]+|[IVXLC]+)(?:[：:\s.-].*)?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val markdownExtensions = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create()
    )
    private val markdownParser = Parser.builder().extensions(markdownExtensions).build()
    private val markdownHtmlRenderer = HtmlRenderer.builder().extensions(markdownExtensions).build()

    fun importBook(sourceFile: File, paths: DesktopAppPaths): Book {
        require(sourceFile.isFile) { "文件不存在: ${sourceFile.absolutePath}" }
        val ext = sourceFile.extension.lowercase(Locale.ROOT)
        val format = BookFormat.fromExtension(ext)
            ?: throw IllegalArgumentException("暂不支持的文件格式: .$ext")
        require(format == BookFormat.EPUB || format == BookFormat.TXT || format == BookFormat.MARKDOWN) {
            "Phase 1 暂只支持 EPUB / TXT / Markdown 导入"
        }

        val id = UUID.randomUUID().toString().replace("-", "").take(16)
        val normalizedExt = if (format == BookFormat.MARKDOWN) "md" else ext
        val destFile = File(paths.booksDir, "$id.$normalizedExt")
        sourceFile.copyTo(destFile, overwrite = true)

        val sha256 = computeSha256(destFile)
        var title = sourceFile.nameWithoutExtension.ifBlank { "未命名书籍" }
        var author = "本地导入"
        var coverPath: String? = null

        if (format == BookFormat.EPUB) {
            extractEpubMetadata(destFile, id, paths.coversDir)?.let { meta ->
                if (meta.title.isNotBlank()) title = meta.title
                if (meta.author.isNotBlank()) author = meta.author
                coverPath = meta.coverPath
            }
        }

        val now = System.currentTimeMillis()
        return Book(
            id = id,
            title = title,
            author = author,
            filePath = destFile.absolutePath,
            coverPath = coverPath,
            format = format,
            lastReadTime = now,
            readingProgress = 0f,
            createdAt = now,
            sourceSha256 = sha256,
            sourceDisplayName = sourceFile.name,
            sourceLastModified = sourceFile.lastModified()
        )
    }

    fun loadChapters(book: Book): List<LoadedChapter> {
        val file = File(book.filePath)
        if (!file.isFile) return emptyList()
        return when (book.format) {
            BookFormat.TXT -> loadTxtChapters(file, book.title)
            BookFormat.EPUB -> loadEpubChapters(file, book.title)
            BookFormat.MARKDOWN -> loadMarkdownChapters(file, book.title)
            else -> emptyList()
        }
    }

    internal fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
        }
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        runCatching {
            return utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }
        val gb18030 = Charset.forName("GB18030")
        return String(bytes, gb18030)
    }

    private fun loadTxtChapters(file: File, bookTitle: String): List<LoadedChapter> {
        val normalized = decodeTextBytes(file.readBytes())
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (normalized.isBlank()) return emptyList()

        val lines = normalized.split('\n')
        val chapters = mutableListOf<LoadedChapter>()
        var currentTitle = "正文"
        val currentLines = mutableListOf<String>()

        fun flushChapter() {
            val body = currentLines.joinToString("\n").trim()
            if (body.isNotEmpty()) {
                val html = body.split(Regex("\n+"))
                    .filter { it.isNotBlank() }
                    .joinToString("\n") { line -> "<p>${escapeHtml(line.trim())}</p>" }
                chapters += LoadedChapter(
                    index = chapters.size,
                    title = currentTitle,
                    plainText = body,
                    htmlContent = html
                )
            }
            currentLines.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.length in 1..64 && chapterHeadingRegex.matches(trimmed)) {
                if (currentLines.any { it.isNotBlank() }) {
                    flushChapter()
                }
                currentTitle = trimmed
            } else {
                currentLines += line
            }
        }
        flushChapter()

        if (chapters.isEmpty()) {
            return listOf(LoadedChapter(0, bookTitle, normalized.trim(), "<p>${escapeHtml(normalized.trim())}</p>"))
        }
        if (chapters.size == 1 && chapters[0].plainText.length > 15_000) {
            return splitLargeTxtBySize(chapters[0].plainText, chunkChars = 12_000)
        }
        return chapters
    }

    private fun splitLargeTxtBySize(text: String, chunkChars: Int): List<LoadedChapter> {
        val result = mutableListOf<LoadedChapter>()
        var start = 0
        while (start < text.length) {
            var end = (start + chunkChars).coerceAtMost(text.length)
            if (end < text.length) {
                val nl = text.lastIndexOf('\n', end)
                if (nl > start + chunkChars / 2) {
                    end = nl + 1
                }
            }
            val slice = text.substring(start, end).trim()
            if (slice.isNotEmpty()) {
                val html = slice.split(Regex("\n+"))
                    .filter { it.isNotBlank() }
                    .joinToString("\n") { "<p>${escapeHtml(it.trim())}</p>" }
                result += LoadedChapter(
                    index = result.size,
                    title = "第 ${result.size + 1} 节",
                    plainText = slice,
                    htmlContent = html
                )
            }
            start = end
        }
        return result
    }

    private fun loadMarkdownChapters(file: File, bookTitle: String): List<LoadedChapter> {
        val text = decodeTextBytes(file.readBytes())
        if (text.isBlank()) return emptyList()
        val lines = text.replace("\r\n", "\n").split('\n')
        val sections = mutableListOf<Pair<String, StringBuilder>>()
        var currentTitle = bookTitle
        var currentBody = StringBuilder()

        for (line in lines) {
            if (line.startsWith("# ") || line.startsWith("## ")) {
                if (currentBody.isNotBlank()) {
                    sections += currentTitle to currentBody
                }
                currentTitle = line.trimStart('#', ' ').ifBlank { bookTitle }
                currentBody = StringBuilder(line).append('\n')
            } else {
                currentBody.append(line).append('\n')
            }
        }
        if (currentBody.isNotBlank()) {
            sections += currentTitle to currentBody
        }

        return sections.mapIndexed { idx, (title, md) ->
            val rawMd = md.toString().trim()
            val html = markdownHtmlRenderer.render(markdownParser.parse(rawMd))
            val doc = Jsoup.parseBodyFragment(html)
            val plain = doc.select("p, h1, h2, h3, h4, li, blockquote")
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
                .ifBlank { doc.text() }
            LoadedChapter(index = idx, title = title, plainText = plain, htmlContent = html)
        }
    }

    private fun loadEpubChapters(file: File, bookTitle: String): List<LoadedChapter> {
        ZipFile(file).use { zip ->
            val opfPath = resolveOpfPath(zip) ?: return emptyList()
            val opfEntry = zip.getEntry(opfPath) ?: return emptyList()
            val opfXml = zip.getInputStream(opfEntry).bufferedReader().use { it.readText() }
            val opfDoc = Jsoup.parse(opfXml, "", org.jsoup.parser.Parser.xmlParser())
            val opfBaseDir = opfPath.substringBeforeLast('/', "")

            val manifestById = mutableMapOf<String, String>()
            for (item in opfDoc.select("manifest > item")) {
                val id = item.attr("id").trim()
                val href = item.attr("href").trim()
                if (id.isNotEmpty() && href.isNotEmpty()) {
                    manifestById[id] = resolveRelativePath(opfBaseDir, href)
                }
            }

            val spineHrefs = opfDoc.select("spine > itemref").mapNotNull { itemref ->
                manifestById[itemref.attr("idref").trim()]
            }

            val chapters = mutableListOf<LoadedChapter>()
            for (href in spineHrefs) {
                val entry = zip.getEntry(href) ?: continue
                val htmlRaw = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val doc = Jsoup.parse(htmlRaw)
                val body = doc.body()
                val chapterBaseDir = href.substringBeforeLast('/', "")
                val stylesheets = doc.select("head link[rel=stylesheet][href]")
                    .mapNotNull { link ->
                        val rawHref = link.attr("href").trim()
                        if (rawHref.isEmpty() || rawHref.startsWith("http", ignoreCase = true)) null
                        else resolveZipRelativePath(chapterBaseDir, rawHref)
                    }
                val blockTexts = body.select("h1, h2, h3, h4, p, li, blockquote")
                    .map { it.text().trim() }
                    .filter { it.isNotEmpty() }
                val plain = if (blockTexts.isNotEmpty()) {
                    blockTexts.joinToString("\n")
                } else {
                    body.text().trim()
                }
                if (plain.isBlank()) continue
                val heading = body.selectFirst("h1, h2, h3")?.text()?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: doc.title().takeIf { it.isNotBlank() }
                    ?: if (chapters.isEmpty()) bookTitle else "第 ${chapters.size + 1} 章"
                chapters += LoadedChapter(
                    index = chapters.size,
                    title = heading,
                    plainText = plain,
                    htmlContent = body.html(),
                    href = href,
                    baseDir = chapterBaseDir,
                    stylesheetHrefs = stylesheets
                )
            }
            return chapters
        }
    }

    private data class EpubMetadata(
        val title: String,
        val author: String,
        val coverPath: String?
    )

    private fun extractEpubMetadata(file: File, bookId: String, coversDir: File): EpubMetadata? =
        runCatching {
            ZipFile(file).use { zip ->
                val opfPath = resolveOpfPath(zip) ?: return null
                val opfEntry = zip.getEntry(opfPath) ?: return null
                val opfXml = zip.getInputStream(opfEntry).bufferedReader().use { it.readText() }
                val opfDoc: Document = Jsoup.parse(opfXml, "", org.jsoup.parser.Parser.xmlParser())
                val opfBaseDir = opfPath.substringBeforeLast('/', "")

                val title = opfDoc.selectFirst("metadata > *[tagName~=title], metadata dc|title, dc\\:title, title")
                    ?.text()?.trim().orEmpty()
                val author = opfDoc.selectFirst("metadata dc|creator, dc\\:creator, creator")
                    ?.text()?.trim().orEmpty()

                val coverId = opfDoc.selectFirst("metadata meta[name=cover]")?.attr("content")?.trim()
                val coverItem = opfDoc.select("manifest > item").firstOrNull { item ->
                    item.attr("properties").split(' ').any { it == "cover-image" } ||
                        (!coverId.isNullOrEmpty() && item.attr("id") == coverId)
                }
                val coverPath = coverItem?.attr("href")?.trim()?.takeIf { it.isNotEmpty() }?.let { href ->
                    val entryPath = resolveRelativePath(opfBaseDir, href)
                    val entry = zip.getEntry(entryPath) ?: return@let null
                    val ext = entryPath.substringAfterLast('.', "jpg").lowercase(Locale.ROOT)
                    val target = File(coversDir, "${bookId}_cover.$ext")
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    target.absolutePath
                }

                EpubMetadata(title = title, author = author, coverPath = coverPath)
            }
        }.getOrNull()

    private fun resolveOpfPath(zip: ZipFile): String? {
        val containerEntry = zip.getEntry("META-INF/container.xml") ?: return null
        val containerXml = zip.getInputStream(containerEntry).bufferedReader().use { it.readText() }
        val doc = Jsoup.parse(containerXml, "", org.jsoup.parser.Parser.xmlParser())
        return doc.selectFirst("rootfile")?.attr("full-path")?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun resolveRelativePath(baseDir: String, href: String): String =
        resolveZipRelativePath(baseDir, href)

    internal fun resolveZipRelativePath(baseDir: String, href: String): String {
        val cleanHref = runCatching {
            java.net.URLDecoder.decode(href.substringBefore('#').substringBefore('?'), "UTF-8")
        }.getOrDefault(href.substringBefore('#').substringBefore('?'))
        if (cleanHref.startsWith('/')) {
            return normalizeSegments(cleanHref.trimStart('/'))
        }
        val combined = if (baseDir.isEmpty()) cleanHref else "$baseDir/$cleanHref"
        return normalizeSegments(combined)
    }

    private fun normalizeSegments(path: String): String {
        val stack = ArrayDeque<String>()
        for (part in path.replace('\\', '/').split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
