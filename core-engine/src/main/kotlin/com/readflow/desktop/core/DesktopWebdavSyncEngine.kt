package com.readflow.desktop.core

import com.huangder.lumibooks.data.sync.SyncBookIdentity
import com.huangder.lumibooks.data.sync.SyncBookMetadata
import com.huangder.lumibooks.data.sync.SyncFileEntry
import com.huangder.lumibooks.data.sync.SyncManifest
import com.huangder.lumibooks.data.sync.activeRemoteBooks
import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFormat
import com.huangder.lumibooks.domain.model.Bookmark
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.WebdavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DesktopSyncSummary(
    val downloadedBooks: Int,
    val uploadedBooks: Int,
    val syncedDataCount: Int,
    val message: String
)

class DesktopWebdavSyncEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val probeClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun testConnection(config: WebdavConfig, password: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val norm = config.normalized()
                require(norm.serverUrl.isNotBlank()) { "请填写 WebDAV 服务器地址" }
                require(norm.username.isNotBlank()) { "请填写用户名" }
                val base = norm.serverUrl.toHttpUrlOrNull()
                    ?: throw IllegalArgumentException("服务器地址格式无效")
                require(base.scheme == "https" || base.scheme == "http") { "仅支持 http:// 或 https:// 协议" }

                val rootTarget = appendSegments(norm.serverUrl, norm.syncPath)
                val code = propfindStatus(rootTarget, norm.username, password)
                if (code == 401) throw IllegalStateException("认证失败 (401)：请检查用户名或密码")
                if (code == 403) throw IllegalStateException("拒绝访问 (403)：账号无目录访问权限")
                if (code in setOf(200, 207)) {
                    return@runCatching "连接成功：已访问同步目录 /${norm.syncPath}"
                }

                // If syncPath folder doesn't exist yet (404), probe base WebDAV URL.
                val baseCode = propfindStatus(norm.serverUrl, norm.username, password)
                when (baseCode) {
                    200, 207 -> "连接成功：同步目录 /${norm.syncPath} 将在首次同步时自动创建"
                    401 -> throw IllegalStateException("认证失败 (401)：请检查用户名或密码")
                    403 -> throw IllegalStateException("拒绝访问 (403)")
                    else -> throw IllegalStateException("服务器返回状态码 HTTP $baseCode")
                }
            }
        }

    suspend fun syncNow(
        config: WebdavConfig,
        password: String,
        paths: DesktopAppPaths,
        store: DesktopLibraryStore,
        onProgress: (String) -> Unit = {}
    ): Result<DesktopSyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val norm = config.normalized()
            require(norm.serverUrl.isNotBlank()) { "请先在设置中填写 WebDAV 服务器地址" }
            require(norm.username.isNotBlank()) { "请先填写 WebDAV 用户名" }
            val auth = Credentials.basic(norm.username, password)

            onProgress("正在准备远程同步目录…")
            ensureDirectory(appendSegments(norm.serverUrl, norm.syncPath), auth)
            ensureDirectory(appendSegments(norm.serverUrl, norm.syncPath, "books"), auth)
            ensureDirectory(appendSegments(norm.serverUrl, norm.syncPath, "covers"), auth)
            ensureDirectory(appendSegments(norm.serverUrl, norm.syncPath, "data"), auth)

            onProgress("正在读取远端索引…")
            val manifestUrl = appendSegments(norm.serverUrl, norm.syncPath, "manifest.json")
            val manifestRaw = downloadBytesOrNull(manifestUrl, auth)
            val initialManifest = manifestRaw?.let {
                runCatching { SyncManifest.fromJson(it.toString(Charsets.UTF_8)) }.getOrNull()
            } ?: SyncManifest()

            var booksMap = initialManifest.books.toMutableMap()
            var dataMap = initialManifest.data.toMutableMap()
            var identitiesMap = initialManifest.bookIdentities.toMutableMap()
            val deletedIds = initialManifest.deletedBooks.keys

            var downloadedBooks = 0
            var uploadedBooks = 0
            var syncedDataCount = 0

            val localBooks = store.getAllBooks().associateBy { it.id }.toMutableMap()
            val localBySha = localBooks.values
                .mapNotNull { book -> book.sourceSha256?.lowercase(Locale.ROOT)?.let { it to book } }
                .toMap()
                .toMutableMap()

            // 1. Download missing remote books to Desktop.
            if (norm.syncBookFiles) {
                val activeRemote = initialManifest.activeRemoteBooks()
                for ((wireId, entry) in activeRemote) {
                    val alreadyById = localBooks[wireId]
                    val alreadyBySha = entry.sha256.takeIf { it.isNotBlank() }?.let { localBySha[it.lowercase(Locale.ROOT)] }
                    if (alreadyById != null && File(alreadyById.filePath).isFile) {
                        continue
                    }
                    if (alreadyBySha != null && File(alreadyBySha.filePath).isFile) {
                        continue
                    }
                    val safeName = entry.fileName.substringAfterLast('/').substringAfterLast('\\')
                    if (!isSafeFileName(safeName)) continue

                    onProgress("正在下载：${entry.metadata?.title ?: safeName}")
                    val remoteBookBytes = downloadBytesOrNull(
                        appendSegments(norm.serverUrl, norm.syncPath, "books", safeName),
                        auth
                    ) ?: continue

                    val ext = safeName.substringAfterLast('.', "epub").lowercase(Locale.ROOT)
                    val format = BookFormat.fromExtension(ext) ?: BookFormat.EPUB
                    val targetBookFile = File(paths.booksDir, "$wireId.$ext")
                    targetBookFile.writeBytes(remoteBookBytes)

                    var coverPath: String? = null
                    entry.cover?.fileName?.substringAfterLast('/')?.takeIf(::isSafeFileName)?.let { coverName ->
                        downloadBytesOrNull(
                            appendSegments(norm.serverUrl, norm.syncPath, "covers", coverName),
                            auth
                        )?.let { coverBytes ->
                            val cExt = coverName.substringAfterLast('.', "jpg")
                            val cFile = File(paths.coversDir, "${wireId}_cover.$cExt")
                            cFile.writeBytes(coverBytes)
                            coverPath = cFile.absolutePath
                        }
                    }

                    val meta = entry.metadata
                    val sha = entry.sha256.ifBlank { sha256Bytes(remoteBookBytes) }
                    val newBook = Book(
                        id = wireId,
                        title = meta?.title?.takeIf { it.isNotBlank() } ?: safeName.substringBeforeLast('.'),
                        author = meta?.author?.takeIf { it.isNotBlank() } ?: "云端同步",
                        filePath = targetBookFile.absolutePath,
                        coverPath = coverPath,
                        format = meta?.format?.let { BookFormat.fromExtension(it) ?: runCatching { BookFormat.valueOf(it) }.getOrNull() } ?: format,
                        lastReadTime = meta?.updatedAt ?: entry.lastModified,
                        readingProgress = 0f,
                        createdAt = meta?.createdAt ?: System.currentTimeMillis(),
                        isFavorite = meta?.isFavorite ?: false,
                        isPinned = meta?.isPinned ?: false,
                        remoteFileName = safeName,
                        metadataUpdatedAt = meta?.updatedAt ?: entry.lastModified,
                        sourceSha256 = sha,
                        sourceDisplayName = safeName,
                        isArchived = meta?.isArchived ?: false
                    )
                    store.upsertBook(newBook)
                    localBooks[wireId] = newBook
                    localBySha[sha.lowercase(Locale.ROOT)] = newBook
                    downloadedBooks++
                }

                // 2. Upload local books missing on remote.
                for (local in localBooks.values.toList()) {
                    if (local.id in deletedIds) continue
                    val localFile = File(local.filePath)
                    if (!localFile.isFile) continue
                    val sha = local.sourceSha256?.ifBlank { null } ?: sha256File(localFile)
                    val matchedRemoteId = when {
                        local.id in booksMap -> local.id
                        else -> booksMap.entries.firstOrNull {
                            it.value.sha256.equals(sha, ignoreCase = true)
                        }?.key
                    }
                    if (matchedRemoteId != null) continue

                    val ext = localFile.extension.lowercase(Locale.ROOT).ifEmpty { local.format.name.lowercase(Locale.ROOT) }
                    val remoteFileName = "${local.id}.$ext"
                    onProgress("正在上传：${local.title}")
                    putFile(
                        appendSegments(norm.serverUrl, norm.syncPath, "books", remoteFileName),
                        auth,
                        localFile
                    )

                    var coverEntry: SyncFileEntry? = null
                    local.coverPath?.let(::File)?.takeIf { it.isFile }?.let { cFile ->
                        val cName = "${local.id}_cover.${cFile.extension.ifEmpty { "jpg" }}"
                        putFile(
                            appendSegments(norm.serverUrl, norm.syncPath, "covers", cName),
                            auth,
                            cFile
                        )
                        coverEntry = SyncFileEntry(
                            fileName = cName,
                            sha256 = sha256File(cFile),
                            sizeBytes = cFile.length(),
                            lastModified = cFile.lastModified()
                        )
                    }

                    val now = System.currentTimeMillis()
                    val metadata = SyncBookMetadata(
                        title = local.title,
                        author = local.author,
                        format = local.format.name,
                        createdAt = local.createdAt,
                        isFavorite = local.isFavorite,
                        updatedAt = maxOf(local.metadataUpdatedAt, local.lastReadTime, now),
                        isPinned = local.isPinned,
                        isArchived = local.isArchived
                    )
                    booksMap[local.id] = SyncFileEntry(
                        fileName = remoteFileName,
                        sha256 = sha,
                        sizeBytes = localFile.length(),
                        lastModified = localFile.lastModified().coerceAtLeast(now),
                        metadata = metadata,
                        cover = coverEntry
                    )
                    identitiesMap[local.id] = SyncBookIdentity(
                        sha256 = sha,
                        format = local.format.name,
                        sizeBytes = localFile.length()
                    )
                    uploadedBooks++
                }
            }

            // 3. Bidirectional reading data sync (progress, bookmarks, notes).
            if (norm.syncReadingData) {
                onProgress("正在合并阅读进度与笔记…")
                val wireByLocalId = mutableMapOf<String, String>()
                for (book in localBooks.values) {
                    val wireId = when {
                        book.id in booksMap || book.id in dataMap -> book.id
                        book.sourceSha256 != null -> booksMap.entries.firstOrNull {
                            it.value.sha256.equals(book.sourceSha256, ignoreCase = true)
                        }?.key ?: book.id
                        else -> book.id
                    }
                    wireByLocalId[book.id] = wireId
                }

                for ((localId, wireId) in wireByLocalId) {
                    if (wireId in deletedIds) continue
                    val localBook = store.getBookById(localId) ?: continue
                    val remoteDataEntry = dataMap[wireId]
                    val remoteDataFile = remoteDataEntry?.fileName ?: "$wireId.json"
                    val remoteJsonObj = downloadBytesOrNull(
                        appendSegments(norm.serverUrl, norm.syncPath, "data", remoteDataFile),
                        auth
                    )?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }

                    val localBookmarks = store.getBookmarksForBook(localId)
                    val localNotes = store.getNotesForBook(localId)

                    val merged = mergeBookData(
                        book = localBook,
                        localBookmarks = localBookmarks,
                        localNotes = localNotes,
                        remote = remoteJsonObj
                    )

                    if (merged.updatedProgress != localBook.readingProgress ||
                        merged.updatedLocator != localBook.locatorJson ||
                        merged.updatedLastReadTime != localBook.lastReadTime
                    ) {
                        store.updateProgress(
                            localId,
                            merged.updatedProgress,
                            merged.updatedLocator,
                            merged.updatedLastReadTime
                        )
                    }
                    store.replaceBookmarksForBook(localId, merged.mergedBookmarks)
                    store.replaceNotesForBook(localId, merged.mergedNotes)

                    val outBytes = merged.toJson(wireId).toByteArray(Charsets.UTF_8)
                    putBytes(
                        appendSegments(norm.serverUrl, norm.syncPath, "data", remoteDataFile),
                        auth,
                        outBytes,
                        "application/json; charset=utf-8"
                    )
                    dataMap[wireId] = SyncFileEntry(
                        fileName = remoteDataFile,
                        sha256 = sha256Bytes(outBytes),
                        sizeBytes = outBytes.size.toLong(),
                        lastModified = System.currentTimeMillis()
                    )
                    syncedDataCount++
                }
            }

            onProgress("正在提交同步清单…")
            val nextManifest = initialManifest.copy(
                version = SyncManifest.CURRENT_VERSION,
                books = booksMap,
                data = dataMap,
                bookIdentities = identitiesMap
            )
            putBytes(
                manifestUrl,
                auth,
                nextManifest.toJson().toByteArray(Charsets.UTF_8),
                "application/json; charset=utf-8"
            )

            val syncedAt = System.currentTimeMillis()
            store.saveWebdavConfig(norm.copy(lastSyncTime = syncedAt))

            val summaryText = "同步完成：下载 $downloadedBooks 本 · 上传 $uploadedBooks 本 · 同步数据 $syncedDataCount 项"
            DesktopSyncSummary(
                downloadedBooks = downloadedBooks,
                uploadedBooks = uploadedBooks,
                syncedDataCount = syncedDataCount,
                message = summaryText
            )
        }
    }

    private data class MergedBookData(
        val updatedProgress: Float,
        val updatedLocator: String?,
        val updatedLastReadTime: Long,
        val mergedBookmarks: List<Bookmark>,
        val mergedNotes: List<Note>,
        val existingRemoteJson: JSONObject?
    ) {
        fun toJson(wireId: String): String = (existingRemoteJson?.let { JSONObject(it.toString()) } ?: JSONObject()).apply {
            put("bookId", wireId)
            put("readingProgress", updatedProgress.toDouble())
            put("lastReadTime", updatedLastReadTime)
            if (updatedLocator != null) put("locatorJson", updatedLocator) else remove("locatorJson")
            put("bookmarks", JSONArray().apply {
                mergedBookmarks.forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id)
                        put("syncId", b.syncId)
                        put("chapterIndex", b.chapterIndex)
                        put("position", b.position.toDouble())
                        b.locatorJson?.let { put("locatorJson", it) }
                        put("title", b.title)
                        put("remark", b.remark)
                        put("isStale", b.isStale)
                        put("createdAt", b.createdAt)
                        put("updatedAt", b.updatedAt)
                    })
                }
            })
            put("notes", JSONArray().apply {
                mergedNotes.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("syncId", n.syncId)
                        put("chapterIndex", n.chapterIndex)
                        put("startPosition", n.startPosition)
                        put("endPosition", n.endPosition)
                        put("selectedText", n.selectedText)
                        put("note", n.note)
                        put("color", n.color)
                        put("type", n.type)
                        put("isStale", n.isStale)
                        put("createdAt", n.createdAt)
                        put("updatedAt", n.updatedAt)
                    })
                }
            })
        }.toString()
    }

    private fun mergeBookData(
        book: Book,
        localBookmarks: List<Bookmark>,
        localNotes: List<Note>,
        remote: JSONObject?
    ): MergedBookData {
        val remoteLastRead = remote?.optLong("lastReadTime", 0L) ?: 0L
        val remoteProgress = remote?.takeIf { it.has("readingProgress") }?.optDouble("readingProgress", 0.0)?.toFloat()
        val remoteLocator = remote?.takeIf { it.has("locatorJson") && !it.isNull("locatorJson") }?.optString("locatorJson")

        val useRemoteProgress = remoteProgress != null && remoteLastRead > book.lastReadTime
        val finalProgress = if (useRemoteProgress) remoteProgress.coerceIn(0f, 1f) else book.readingProgress
        val finalLocator = if (useRemoteProgress) remoteLocator else book.locatorJson
        val finalLastRead = maxOf(book.lastReadTime, remoteLastRead)

        val remoteBookmarks = parseRemoteBookmarks(book.id, remote?.optJSONArray("bookmarks"))
        val bookmarkMap = linkedMapOf<String, Bookmark>()
        fun bookmarkKey(b: Bookmark): String =
            b.syncId.ifBlank { "${b.chapterIndex}:${b.position}:${b.title}:${b.createdAt}" }
        (localBookmarks + remoteBookmarks).forEach { b ->
            val key = bookmarkKey(b)
            val prev = bookmarkMap[key]
            if (prev == null || b.updatedAt > prev.updatedAt) {
                bookmarkMap[key] = b.copy(bookId = book.id)
            }
        }

        val remoteNotes = parseRemoteNotes(book.id, remote?.optJSONArray("notes"))
        val noteMap = linkedMapOf<String, Note>()
        fun noteKey(n: Note): String =
            n.syncId.ifBlank { "${n.chapterIndex}:${n.startPosition}:${n.endPosition}:${n.selectedText}:${n.createdAt}" }
        (localNotes + remoteNotes).forEach { n ->
            val key = noteKey(n)
            val prev = noteMap[key]
            if (prev == null || n.updatedAt > prev.updatedAt) {
                noteMap[key] = n.copy(bookId = book.id)
            }
        }

        return MergedBookData(
            updatedProgress = finalProgress,
            updatedLocator = finalLocator,
            updatedLastReadTime = finalLastRead,
            mergedBookmarks = bookmarkMap.values.toList(),
            mergedNotes = noteMap.values.toList(),
            existingRemoteJson = remote
        )
    }

    private fun parseRemoteBookmarks(bookId: String, array: JSONArray?): List<Bookmark> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                add(
                    Bookmark(
                        bookId = bookId,
                        chapterIndex = obj.optInt("chapterIndex", 0),
                        position = obj.optDouble("position", 0.0).toFloat(),
                        locatorJson = obj.takeIf { it.has("locatorJson") && !it.isNull("locatorJson") }?.optString("locatorJson"),
                        title = obj.optString("title", ""),
                        createdAt = createdAt,
                        syncId = obj.optString("syncId", ""),
                        updatedAt = obj.optLong("updatedAt", createdAt),
                        remark = obj.optString("remark", ""),
                        isStale = obj.optBoolean("isStale", false)
                    )
                )
            }
        }
    }

    private fun parseRemoteNotes(bookId: String, array: JSONArray?): List<Note> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                add(
                    Note(
                        bookId = bookId,
                        chapterIndex = obj.optInt("chapterIndex", 0),
                        startPosition = obj.optInt("startPosition", 0),
                        endPosition = obj.optInt("endPosition", 0),
                        selectedText = obj.optString("selectedText", ""),
                        note = obj.optString("note", ""),
                        color = obj.optString("color", "#FFEB3B"),
                        createdAt = createdAt,
                        type = obj.optString("type", "highlight"),
                        syncId = obj.optString("syncId", ""),
                        updatedAt = obj.optLong("updatedAt", createdAt),
                        isStale = obj.optBoolean("isStale", false)
                    )
                )
            }
        }
    }

    private fun propfindStatus(url: String, username: String, password: String): Int {
        val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(username, password))
            .header("Depth", "0")
            .method("PROPFIND", body)
            .build()
        probeClient.newCall(req).execute().use { resp ->
            return resp.code
        }
    }

    private fun ensureDirectory(url: String, auth: String) {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(req).execute().use { resp ->
            val ok = resp.code in setOf(200, 201, 204, 301, 302, 405, 409)
            if (!ok) {
                throw IllegalStateException("创建同步目录失败 (HTTP ${resp.code}): $url")
            }
        }
    }

    private fun downloadBytesOrNull(url: String, auth: String): ByteArray? {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 404 || resp.code == 410) return null
            if (!resp.isSuccessful) throw IllegalStateException("下载失败 HTTP ${resp.code}: $url")
            return resp.body?.bytes()
        }
    }

    private fun putBytes(url: String, auth: String, bytes: ByteArray, contentType: String) {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .put(bytes.toRequestBody(contentType.toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("上传失败 HTTP ${resp.code}: $url")
        }
    }

    private fun putFile(url: String, auth: String, file: File) {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .put(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("上传书籍失败 HTTP ${resp.code}: ${file.name}")
        }
    }

    private fun appendSegments(baseUrl: String, vararg segments: String): String {
        val base = baseUrl.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid WebDAV URL")
        val builder = base.newBuilder()
        segments.asSequence()
            .flatMap { it.trim('/').split('/').asSequence() }
            .filter(String::isNotEmpty)
            .forEach(builder::addPathSegment)
        return builder.build().toString()
    }

    private fun isSafeFileName(name: String): Boolean =
        name.isNotBlank() && !name.contains("..") && !name.contains('/') && !name.contains('\\')

    private fun sha256Bytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun sha256File(file: File): String {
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
