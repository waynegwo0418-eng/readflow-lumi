package com.readflow.desktop.core

import com.huangder.lumibooks.data.sync.SyncBookMetadata
import com.huangder.lumibooks.data.sync.SyncFileEntry
import com.huangder.lumibooks.data.sync.SyncManifest
import com.huangder.lumibooks.domain.model.WebdavConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class DesktopWebdavSyncEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `testConnection distinguishes 207 success and 401 auth failure`() = runBlocking {
        val engine = DesktopWebdavSyncEngine()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val auth = request.getHeader("Authorization").orEmpty()
                    return if (auth.isBlank() || request.path?.contains("bad") == true) {
                        MockResponse().setResponseCode(401)
                    } else {
                        MockResponse().setResponseCode(207).setBody("<d:multistatus/>")
                    }
                }
            }
            server.start()

            val okConfig = WebdavConfig(serverUrl = server.url("/dav").toString(), username = "u", syncPath = "LumiBooks")
            assertTrue(engine.testConnection(okConfig, "p").isSuccess)

            val badConfig = WebdavConfig(serverUrl = server.url("/bad").toString(), username = "u", syncPath = "LumiBooks")
            val fail = engine.testConnection(badConfig, "wrong")
            assertTrue(fail.isFailure)
            assertTrue(fail.exceptionOrNull()!!.message!!.contains("401"))
        }
    }

    @Test
    fun `bidirectional sync pulls remote book, merges higher progress and notes, and uploads local book`() = runBlocking {
        val paths = DesktopAppPaths(tempFolder.newFolder("rf-sync"))
        val store = DesktopLibraryStore(paths.databaseFile)
        val engine = DesktopWebdavSyncEngine()

        // Local TXT book
        val localSrc = File(tempFolder.root, "local.txt").apply {
            writeText("第一章 本地开始\n本地段落内容。", Charsets.UTF_8)
        }
        val localBook = DesktopBookLoader.importBook(localSrc, paths)
        store.upsertBook(localBook)

        // Remote TXT book + reading data already present on WebDAV
        val remoteBytes = "第一章 远端书籍\n远端正文内容。".toByteArray(Charsets.UTF_8)
        val remoteSha = MessageDigest.getInstance("SHA-256").digest(remoteBytes).joinToString("") { "%02x".format(it) }
        val remoteBookId = "remote-book-1"
        val remoteManifest = SyncManifest(
            version = SyncManifest.CURRENT_VERSION,
            books = mapOf(
                remoteBookId to SyncFileEntry(
                    fileName = "remote-book-1.txt",
                    sha256 = remoteSha,
                    sizeBytes = remoteBytes.size.toLong(),
                    lastModified = 5000L,
                    metadata = SyncBookMetadata(
                        title = "云端传书",
                        author = "手机端作者",
                        format = "TXT",
                        createdAt = 4000L,
                        isFavorite = true,
                        updatedAt = 5000L
                    )
                )
            ),
            data = mapOf(
                remoteBookId to SyncFileEntry("remote-book-1.json", "", 0L, 5000L)
            )
        )
        val remoteDataJson = JSONObject().apply {
            put("bookId", remoteBookId)
            put("readingProgress", 0.62)
            put("lastReadTime", 9_999_999L)
            put("notes", JSONArray().apply {
                put(JSONObject().apply {
                    put("syncId", "note-sync-1")
                    put("chapterIndex", 0)
                    put("startPosition", 0)
                    put("endPosition", 6)
                    put("selectedText", "远端正文内容")
                    put("note", "来自手机端的划线笔记")
                    put("color", "#E85D5D")
                    put("type", "note")
                    put("createdAt", 6000L)
                    put("updatedAt", 6000L)
                })
            })
        }.toString().toByteArray(Charsets.UTF_8)

        val storage = ConcurrentHashMap<String, ByteArray>().apply {
            put("/LumiBooks/manifest.json", remoteManifest.toJson().toByteArray(Charsets.UTF_8))
            put("/LumiBooks/books/remote-book-1.txt", remoteBytes)
            put("/LumiBooks/data/remote-book-1.json", remoteDataJson)
        }

        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when (request.method) {
                        "MKCOL" -> MockResponse().setResponseCode(201)
                        "GET" -> {
                            val bytes = storage[path]
                            if (bytes != null) MockResponse().setBody(Buffer().write(bytes))
                            else MockResponse().setResponseCode(404)
                        }
                        "PUT" -> {
                            storage[path] = request.body.readByteArray()
                            MockResponse().setResponseCode(201)
                        }
                        else -> MockResponse().setResponseCode(405)
                    }
                }
            }
            server.start()

            val config = WebdavConfig(
                enabled = true,
                serverUrl = server.url("/").toString(),
                username = "tester",
                syncPath = "LumiBooks",
                syncBookFiles = true,
                syncReadingData = true
            )
            val result = engine.syncNow(config, "pw", paths, store)
            assertTrue("Sync should succeed: ${result.exceptionOrNull()}", result.isSuccess)
            val summary = result.getOrThrow()
            assertEquals(1, summary.downloadedBooks)
            assertEquals(1, summary.uploadedBooks)
            assertEquals(2, summary.syncedDataCount)

            val books = store.getAllBooks()
            assertEquals(2, books.size)
            val pulled = books.first { it.id == remoteBookId }
            assertEquals("云端传书", pulled.title)
            assertEquals(0.62f, pulled.readingProgress, 0.01f)

            val pulledNotes = store.getNotesForBook(remoteBookId)
            assertEquals(1, pulledNotes.size)
            assertEquals("来自手机端的划线笔记", pulledNotes.first().note)

            // Verify local book uploaded to remote storage & manifest updated
            assertTrue(storage.keys.any { it.startsWith("/LumiBooks/books/${localBook.id}.") })
            val uploadedManifest = SyncManifest.fromJson(storage["/LumiBooks/manifest.json"]!!.toString(Charsets.UTF_8))
            assertTrue(localBook.id in uploadedManifest.books)
        }
    }
}
