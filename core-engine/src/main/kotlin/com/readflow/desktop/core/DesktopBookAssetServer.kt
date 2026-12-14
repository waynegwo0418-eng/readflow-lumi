package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.Note
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipFile

class DesktopBookAssetServer(
    private val store: DesktopLibraryStore
) : Closeable {
    private val server: HttpServer = HttpServer.create(
        InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
        0
    ).apply {
        executor = Executors.newCachedThreadPool { r ->
            Thread(r, "readflow-asset-http").apply { isDaemon = true }
        }
        createContext("/") { exchange -> handleRequest(exchange) }
        start()
    }

    val port: Int get() = server.address.port
    val baseUrl: String get() = "http://127.0.0.1:$port"

    @Volatile private var activeBook: Book? = null
    @Volatile private var activeChapters: List<LoadedChapter> = emptyList()
    @Volatile private var activeConfig: DesktopReaderRenderConfig = DesktopReaderRenderConfig()
    @Volatile private var activeNotes: List<Note> = emptyList()

    fun setActiveBook(
        book: Book,
        chapters: List<LoadedChapter>,
        config: DesktopReaderRenderConfig,
        notes: List<Note>
    ) {
        activeBook = book
        activeChapters = chapters
        activeConfig = config
        activeNotes = notes
    }

    fun updateRenderState(config: DesktopReaderRenderConfig, notes: List<Note>) {
        activeConfig = config
        activeNotes = notes
    }

    fun chapterUrl(bookId: String, chapterIndex: Int): String =
        "$baseUrl/chapter/$bookId/$chapterIndex"

    fun fontUrl(preset: CustomFontPreset): String =
        "$baseUrl/font/${preset.id}"

    private fun handleRequest(exchange: HttpExchange) {
        try {
            if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
                sendText(exchange, 405, "Method Not Allowed", "text/plain; charset=utf-8")
                return
            }
            val path = exchange.requestURI.rawPath.orEmpty()
            when {
                path.startsWith("/chapter/") -> serveChapter(exchange, path.removePrefix("/chapter/"))
                path.startsWith("/book/") -> serveBookAsset(exchange, path.removePrefix("/book/"))
                path.startsWith("/font/") -> serveCustomFont(exchange, path.removePrefix("/font/"))
                else -> sendText(exchange, 404, "Not Found", "text/plain; charset=utf-8")
            }
        } catch (_: Throwable) {
            runCatching { sendText(exchange, 500, "Internal Error", "text/plain; charset=utf-8") }
        }
    }

    private fun serveChapter(exchange: HttpExchange, remainder: String) {
        val parts = remainder.split('/', limit = 2)
        if (parts.size != 2) {
            sendText(exchange, 400, "Bad Request", "text/plain; charset=utf-8")
            return
        }
        val bookId = parts[0]
        val chIndex = parts[1].toIntOrNull() ?: run {
            sendText(exchange, 400, "Invalid chapter index", "text/plain; charset=utf-8")
            return
        }
        val book = activeBook
        if (book == null || book.id != bookId) {
            sendText(exchange, 404, "Book not active", "text/plain; charset=utf-8")
            return
        }
        val chapter = activeChapters.getOrNull(chIndex) ?: run {
            sendText(exchange, 404, "Chapter not found", "text/plain; charset=utf-8")
            return
        }
        val chapterNotes = activeNotes.filter { it.chapterIndex == chIndex }
        val html = DesktopReaderHtmlBuilder.buildChapterHtml(chapter, bookId, activeConfig, chapterNotes)
        sendBytes(exchange, 200, html.toByteArray(Charsets.UTF_8), "text/html; charset=utf-8")
    }

    private fun serveBookAsset(exchange: HttpExchange, remainder: String) {
        val parts = remainder.split('/', limit = 2)
        if (parts.size != 2) {
            sendText(exchange, 400, "Bad Request", "text/plain; charset=utf-8")
            return
        }
        val bookId = parts[0]
        val rawAssetPath = URLDecoder.decode(parts[1], "UTF-8").replace('\\', '/')
        if (rawAssetPath.isBlank() || rawAssetPath.contains("..") || rawAssetPath.startsWith("/")) {
            sendText(exchange, 403, "Forbidden", "text/plain; charset=utf-8")
            return
        }

        val book = activeBook?.takeIf { it.id == bookId } ?: store.getBookById(bookId)
        if (book == null) {
            sendText(exchange, 404, "Book not found", "text/plain; charset=utf-8")
            return
        }
        val bookFile = File(book.filePath)
        if (!bookFile.isFile) {
            sendText(exchange, 404, "Book file missing", "text/plain; charset=utf-8")
            return
        }

        val bytes = ZipFile(bookFile).use { zip ->
            val entry = zip.getEntry(rawAssetPath)
                ?: zip.entries().asSequence().firstOrNull { it.name.equals(rawAssetPath, ignoreCase = true) }
                ?: return@use null
            zip.getInputStream(entry).use { it.readBytes() }
        }
        if (bytes == null) {
            sendText(exchange, 404, "Asset not found", "text/plain; charset=utf-8")
            return
        }
        sendBytes(exchange, 200, bytes, mimeTypeFor(rawAssetPath))
    }

    private fun serveCustomFont(exchange: HttpExchange, rawId: String) {
        val id = URLDecoder.decode(rawId.substringBefore('/'), "UTF-8")
        if (id.isBlank() || id.contains("..")) {
            sendText(exchange, 403, "Forbidden", "text/plain; charset=utf-8")
            return
        }
        val preset = store.getCustomFonts().firstOrNull { it.id == id }
        val file = preset?.path?.let(::File)?.takeIf { it.isFile }
        if (file == null) {
            sendText(exchange, 404, "Font not found", "text/plain; charset=utf-8")
            return
        }
        sendBytes(exchange, 200, file.readBytes(), mimeTypeFor(file.name))
    }

    private fun mimeTypeFor(path: String): String = when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "css" -> "text/css; charset=utf-8"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "ttc" -> "font/collection"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "xhtml", "html", "htm" -> "text/html; charset=utf-8"
        else -> "application/octet-stream"
    }

    private fun sendText(exchange: HttpExchange, code: Int, body: String, contentType: String) {
        sendBytes(exchange, code, body.toByteArray(Charsets.UTF_8), contentType)
    }

    private fun sendBytes(exchange: HttpExchange, code: Int, bytes: ByteArray, contentType: String) {
        exchange.responseHeaders.set("Content-Type", contentType)
        exchange.responseHeaders.set("Cache-Control", "no-store")
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    override fun close() {
        runCatching { server.stop(0) }
    }
}
