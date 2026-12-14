package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.BookFolderLink
import com.huangder.lumibooks.domain.model.BookFormat
import com.huangder.lumibooks.domain.model.BookTagLink
import com.huangder.lumibooks.domain.model.Bookmark
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.CustomFontPresetCodec
import com.huangder.lumibooks.domain.model.DEFAULT_APP_ACCENT_HEX
import com.huangder.lumibooks.domain.model.DailyTotal
import com.huangder.lumibooks.domain.model.LibraryFolder
import com.huangder.lumibooks.domain.model.LibraryTag
import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.domain.model.WebdavConfig
import com.huangder.lumibooks.domain.model.normalizeAppAccentHex
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID

class DesktopLibraryStore(private val databaseFile: File) {
    private val lock = Any()
    private val jdbcUrl = "jdbc:sqlite:${databaseFile.absolutePath}"

    init {
        databaseFile.parentFile?.mkdirs()
        initSchema()
    }

    private fun <T> withConnection(block: (Connection) -> T): T = synchronized(lock) {
        DriverManager.getConnection(jdbcUrl).use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute("PRAGMA journal_mode=WAL;")
                stmt.execute("PRAGMA foreign_keys=ON;")
            }
            block(conn)
        }
    }

    private fun initSchema() {
        withConnection { conn ->
            conn.createStatement().use { stmt ->
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS books (
                        id TEXT PRIMARY KEY,
                        title TEXT NOT NULL,
                        author TEXT NOT NULL,
                        file_path TEXT NOT NULL,
                        cover_path TEXT,
                        format TEXT NOT NULL,
                        last_read_time INTEGER NOT NULL,
                        reading_progress REAL NOT NULL,
                        locator_json TEXT,
                        created_at INTEGER NOT NULL,
                        is_favorite INTEGER NOT NULL DEFAULT 0,
                        is_pinned INTEGER NOT NULL DEFAULT 0,
                        source_sha256 TEXT,
                        source_display_name TEXT,
                        source_last_modified INTEGER NOT NULL DEFAULT 0,
                        is_archived INTEGER NOT NULL DEFAULT 0,
                        is_manually_marked_read INTEGER NOT NULL DEFAULT 0,
                        remote_file_name TEXT,
                        metadata_updated_at INTEGER NOT NULL DEFAULT 0,
                        is_cloud_only INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS bookmarks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        book_id TEXT NOT NULL,
                        chapter_index INTEGER NOT NULL,
                        position REAL NOT NULL DEFAULT 0,
                        locator_json TEXT,
                        title TEXT NOT NULL DEFAULT '',
                        created_at INTEGER NOT NULL,
                        sync_id TEXT NOT NULL DEFAULT '',
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        remark TEXT NOT NULL DEFAULT '',
                        is_stale INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS notes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        book_id TEXT NOT NULL,
                        chapter_index INTEGER NOT NULL,
                        start_position INTEGER NOT NULL,
                        end_position INTEGER NOT NULL,
                        selected_text TEXT NOT NULL,
                        note TEXT NOT NULL,
                        color TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        type TEXT NOT NULL DEFAULT 'highlight',
                        sync_id TEXT NOT NULL DEFAULT '',
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        is_stale INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS folders (
                        id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        parent_id TEXT,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS book_folders (
                        book_id TEXT NOT NULL,
                        folder_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (book_id, folder_id)
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS tags (
                        id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS book_tags (
                        book_id TEXT NOT NULL,
                        tag_id TEXT NOT NULL,
                        updated_at INTEGER NOT NULL,
                        PRIMARY KEY (book_id, tag_id)
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS reading_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        book_id TEXT NOT NULL,
                        date TEXT NOT NULL,
                        duration INTEGER NOT NULL,
                        start_time INTEGER NOT NULL,
                        end_time INTEGER NOT NULL,
                        updated_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS preferences (
                        pref_key TEXT PRIMARY KEY,
                        pref_value TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }

            // Idempotent migrations for Phase 1 databases.
            addColumnIfMissing(conn, "books", "is_archived", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "books", "is_manually_marked_read", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "books", "remote_file_name", "TEXT")
            addColumnIfMissing(conn, "books", "metadata_updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "books", "is_cloud_only", "INTEGER NOT NULL DEFAULT 0")

            addColumnIfMissing(conn, "bookmarks", "position", "REAL NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "bookmarks", "locator_json", "TEXT")
            addColumnIfMissing(conn, "bookmarks", "title", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(conn, "bookmarks", "sync_id", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(conn, "bookmarks", "updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "bookmarks", "remark", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(conn, "bookmarks", "is_stale", "INTEGER NOT NULL DEFAULT 0")

            addColumnIfMissing(conn, "notes", "type", "TEXT NOT NULL DEFAULT 'highlight'")
            addColumnIfMissing(conn, "notes", "sync_id", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(conn, "notes", "updated_at", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(conn, "notes", "is_stale", "INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun addColumnIfMissing(conn: Connection, table: String, column: String, ddl: String) {
        val existing = mutableSetOf<String>()
        conn.createStatement().use { stmt ->
            stmt.executeQuery("PRAGMA table_info($table)").use { rs ->
                while (rs.next()) {
                    existing += rs.getString("name").lowercase()
                }
            }
            if (column.lowercase() !in existing) {
                stmt.executeUpdate("ALTER TABLE $table ADD COLUMN $column $ddl")
            }
        }
    }

    // ── Books ────────────────────────────────────────────────────────────────

    fun getAllBooks(): List<Book> = withConnection { conn ->
        conn.prepareStatement(
            """
            SELECT id, title, author, file_path, cover_path, format, last_read_time,
                   reading_progress, locator_json, created_at, is_favorite, is_pinned,
                   source_sha256, source_display_name, source_last_modified,
                   is_archived, is_manually_marked_read, remote_file_name,
                   metadata_updated_at, is_cloud_only
            FROM books
            ORDER BY is_pinned DESC, last_read_time DESC, created_at DESC
            """.trimIndent()
        ).use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) add(readBook(rs))
                }
            }
        }
    }

    fun getBookById(bookId: String): Book? = withConnection { conn ->
        conn.prepareStatement(
            """
            SELECT id, title, author, file_path, cover_path, format, last_read_time,
                   reading_progress, locator_json, created_at, is_favorite, is_pinned,
                   source_sha256, source_display_name, source_last_modified,
                   is_archived, is_manually_marked_read, remote_file_name,
                   metadata_updated_at, is_cloud_only
            FROM books WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, bookId)
            ps.executeQuery().use { rs -> if (rs.next()) readBook(rs) else null }
        }
    }

    fun upsertBook(book: Book) {
        withConnection { conn ->
            conn.prepareStatement(
                """
                INSERT INTO books (
                    id, title, author, file_path, cover_path, format, last_read_time,
                    reading_progress, locator_json, created_at, is_favorite, is_pinned,
                    source_sha256, source_display_name, source_last_modified,
                    is_archived, is_manually_marked_read, remote_file_name,
                    metadata_updated_at, is_cloud_only
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    title = excluded.title,
                    author = excluded.author,
                    file_path = excluded.file_path,
                    cover_path = excluded.cover_path,
                    format = excluded.format,
                    last_read_time = excluded.last_read_time,
                    reading_progress = excluded.reading_progress,
                    locator_json = excluded.locator_json,
                    is_favorite = excluded.is_favorite,
                    is_pinned = excluded.is_pinned,
                    source_sha256 = excluded.source_sha256,
                    source_display_name = excluded.source_display_name,
                    source_last_modified = excluded.source_last_modified,
                    is_archived = excluded.is_archived,
                    is_manually_marked_read = excluded.is_manually_marked_read,
                    remote_file_name = excluded.remote_file_name,
                    metadata_updated_at = excluded.metadata_updated_at,
                    is_cloud_only = excluded.is_cloud_only
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, book.id)
                ps.setString(2, book.title)
                ps.setString(3, book.author)
                ps.setString(4, book.filePath)
                ps.setString(5, book.coverPath)
                ps.setString(6, book.format.name)
                ps.setLong(7, book.lastReadTime)
                ps.setFloat(8, book.readingProgress)
                ps.setString(9, book.locatorJson)
                ps.setLong(10, book.createdAt)
                ps.setInt(11, if (book.isFavorite) 1 else 0)
                ps.setInt(12, if (book.isPinned) 1 else 0)
                ps.setString(13, book.sourceSha256)
                ps.setString(14, book.sourceDisplayName)
                ps.setLong(15, book.sourceLastModified)
                ps.setInt(16, if (book.isArchived) 1 else 0)
                ps.setInt(17, if (book.isManuallyMarkedRead) 1 else 0)
                ps.setString(18, book.remoteFileName)
                ps.setLong(19, book.metadataUpdatedAt)
                ps.setInt(20, if (book.isCloudOnly) 1 else 0)
                ps.executeUpdate()
            }
        }
    }

    fun updateProgress(bookId: String, progress: Float, locatorJson: String?, lastReadTime: Long) {
        withConnection { conn ->
            conn.prepareStatement(
                "UPDATE books SET reading_progress = ?, locator_json = ?, last_read_time = ? WHERE id = ?"
            ).use { ps ->
                ps.setFloat(1, progress.coerceIn(0f, 1f))
                ps.setString(2, locatorJson)
                ps.setLong(3, lastReadTime)
                ps.setString(4, bookId)
                ps.executeUpdate()
            }
        }
    }

    fun setFavorite(bookId: String, favorite: Boolean) = updateBookFlag(bookId, "is_favorite", favorite)
    fun setPinned(bookId: String, pinned: Boolean) = updateBookFlag(bookId, "is_pinned", pinned)
    fun setArchived(bookId: String, archived: Boolean) = updateBookFlag(bookId, "is_archived", archived)

    private fun updateBookFlag(bookId: String, column: String, value: Boolean) {
        val now = System.currentTimeMillis()
        withConnection { conn ->
            conn.prepareStatement("UPDATE books SET $column = ?, metadata_updated_at = ? WHERE id = ?").use { ps ->
                ps.setInt(1, if (value) 1 else 0)
                ps.setLong(2, now)
                ps.setString(3, bookId)
                ps.executeUpdate()
            }
        }
    }

    fun deleteBook(id: String) {
        withConnection { conn ->
            listOf(
                "DELETE FROM bookmarks WHERE book_id = ?",
                "DELETE FROM notes WHERE book_id = ?",
                "DELETE FROM book_folders WHERE book_id = ?",
                "DELETE FROM book_tags WHERE book_id = ?",
                "DELETE FROM reading_records WHERE book_id = ?",
                "DELETE FROM books WHERE id = ?"
            ).forEach { sql ->
                conn.prepareStatement(sql).use {
                    it.setString(1, id)
                    it.executeUpdate()
                }
            }
        }
    }

    // ── Folders & Tags ───────────────────────────────────────────────────────

    fun getAllFolders(): List<LibraryFolder> = withConnection { conn ->
        conn.prepareStatement("SELECT id, name, parent_id, created_at, updated_at FROM folders ORDER BY name COLLATE NOCASE ASC").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            LibraryFolder(
                                id = rs.getString("id"),
                                name = rs.getString("name"),
                                parentId = rs.getString("parent_id"),
                                createdAt = rs.getLong("created_at"),
                                updatedAt = rs.getLong("updated_at")
                            )
                        )
                    }
                }
            }
        }
    }

    fun createFolder(name: String): LibraryFolder {
        val clean = name.trim().take(20)
        require(clean.isNotEmpty()) { "分类名称不能为空" }
        val now = System.currentTimeMillis()
        val folder = LibraryFolder(
            id = "fld_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = clean,
            parentId = null,
            createdAt = now,
            updatedAt = now
        )
        withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO folders (id, name, parent_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?)"
            ).use { ps ->
                ps.setString(1, folder.id)
                ps.setString(2, folder.name)
                ps.setString(3, folder.parentId)
                ps.setLong(4, folder.createdAt)
                ps.setLong(5, folder.updatedAt)
                ps.executeUpdate()
            }
        }
        return folder
    }

    fun deleteFolder(folderId: String) {
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM book_folders WHERE folder_id = ?").use {
                it.setString(1, folderId)
                it.executeUpdate()
            }
            conn.prepareStatement("DELETE FROM folders WHERE id = ?").use {
                it.setString(1, folderId)
                it.executeUpdate()
            }
        }
    }

    fun getAllBookFolderLinks(): List<BookFolderLink> = withConnection { conn ->
        conn.prepareStatement("SELECT book_id, folder_id, updated_at FROM book_folders").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(BookFolderLink(rs.getString("book_id"), rs.getString("folder_id"), rs.getLong("updated_at")))
                    }
                }
            }
        }
    }

    fun assignBookToFolder(bookId: String, folderId: String, assigned: Boolean) {
        val now = System.currentTimeMillis()
        withConnection { conn ->
            if (assigned) {
                conn.prepareStatement(
                    "INSERT INTO book_folders (book_id, folder_id, updated_at) VALUES (?, ?, ?) ON CONFLICT(book_id, folder_id) DO UPDATE SET updated_at = excluded.updated_at"
                ).use { ps ->
                    ps.setString(1, bookId)
                    ps.setString(2, folderId)
                    ps.setLong(3, now)
                    ps.executeUpdate()
                }
            } else {
                conn.prepareStatement("DELETE FROM book_folders WHERE book_id = ? AND folder_id = ?").use { ps ->
                    ps.setString(1, bookId)
                    ps.setString(2, folderId)
                    ps.executeUpdate()
                }
            }
        }
    }

    fun getAllTags(): List<LibraryTag> = withConnection { conn ->
        conn.prepareStatement("SELECT id, name, created_at, updated_at FROM tags ORDER BY name COLLATE NOCASE ASC").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            LibraryTag(
                                id = rs.getString("id"),
                                name = rs.getString("name"),
                                createdAt = rs.getLong("created_at"),
                                updatedAt = rs.getLong("updated_at")
                            )
                        )
                    }
                }
            }
        }
    }

    fun createTag(name: String): LibraryTag {
        val clean = name.trim().take(20)
        require(clean.isNotEmpty()) { "标签名称不能为空" }
        val now = System.currentTimeMillis()
        val tag = LibraryTag(
            id = "tag_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = clean,
            createdAt = now,
            updatedAt = now
        )
        withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO tags (id, name, created_at, updated_at) VALUES (?, ?, ?, ?)"
            ).use { ps ->
                ps.setString(1, tag.id)
                ps.setString(2, tag.name)
                ps.setLong(3, tag.createdAt)
                ps.setLong(4, tag.updatedAt)
                ps.executeUpdate()
            }
        }
        return tag
    }

    fun deleteTag(tagId: String) {
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM book_tags WHERE tag_id = ?").use {
                it.setString(1, tagId)
                it.executeUpdate()
            }
            conn.prepareStatement("DELETE FROM tags WHERE id = ?").use {
                it.setString(1, tagId)
                it.executeUpdate()
            }
        }
    }

    fun getAllBookTagLinks(): List<BookTagLink> = withConnection { conn ->
        conn.prepareStatement("SELECT book_id, tag_id, updated_at FROM book_tags").use { ps ->
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(BookTagLink(rs.getString("book_id"), rs.getString("tag_id"), rs.getLong("updated_at")))
                    }
                }
            }
        }
    }

    fun assignBookTag(bookId: String, tagId: String, assigned: Boolean) {
        val now = System.currentTimeMillis()
        withConnection { conn ->
            if (assigned) {
                conn.prepareStatement(
                    "INSERT INTO book_tags (book_id, tag_id, updated_at) VALUES (?, ?, ?) ON CONFLICT(book_id, tag_id) DO UPDATE SET updated_at = excluded.updated_at"
                ).use { ps ->
                    ps.setString(1, bookId)
                    ps.setString(2, tagId)
                    ps.setLong(3, now)
                    ps.executeUpdate()
                }
            } else {
                conn.prepareStatement("DELETE FROM book_tags WHERE book_id = ? AND tag_id = ?").use { ps ->
                    ps.setString(1, bookId)
                    ps.setString(2, tagId)
                    ps.executeUpdate()
                }
            }
        }
    }

    // ── Bookmarks & Notes ────────────────────────────────────────────────────

    fun getBookmarksForBook(bookId: String): List<Bookmark> = withConnection { conn ->
        conn.prepareStatement(
            "SELECT id, book_id, chapter_index, position, locator_json, title, created_at, sync_id, updated_at, remark, is_stale FROM bookmarks WHERE book_id = ? ORDER BY chapter_index ASC, created_at DESC"
        ).use { ps ->
            ps.setString(1, bookId)
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            Bookmark(
                                id = rs.getLong("id"),
                                bookId = rs.getString("book_id"),
                                chapterIndex = rs.getInt("chapter_index"),
                                position = rs.getFloat("position"),
                                locatorJson = rs.getString("locator_json"),
                                title = rs.getString("title"),
                                createdAt = rs.getLong("created_at"),
                                syncId = rs.getString("sync_id"),
                                updatedAt = rs.getLong("updated_at"),
                                remark = rs.getString("remark"),
                                isStale = rs.getInt("is_stale") != 0
                            )
                        )
                    }
                }
            }
        }
    }

    fun addBookmark(bookmark: Bookmark): Bookmark {
        val syncId = bookmark.syncId.ifBlank { UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val insertedId = withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO bookmarks (book_id, chapter_index, position, locator_json, title, created_at, sync_id, updated_at, remark, is_stale) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS
            ).use { ps ->
                ps.setString(1, bookmark.bookId)
                ps.setInt(2, bookmark.chapterIndex)
                ps.setFloat(3, bookmark.position)
                ps.setString(4, bookmark.locatorJson)
                ps.setString(5, bookmark.title)
                ps.setLong(6, bookmark.createdAt)
                ps.setString(7, syncId)
                ps.setLong(8, if (bookmark.updatedAt > 0) bookmark.updatedAt else now)
                ps.setString(9, bookmark.remark)
                ps.setInt(10, if (bookmark.isStale) 1 else 0)
                ps.executeUpdate()
                ps.generatedKeys.use { keys -> if (keys.next()) keys.getLong(1) else 0L }
            }
        }
        return bookmark.copy(id = insertedId, syncId = syncId)
    }

    fun replaceBookmarksForBook(bookId: String, bookmarks: List<Bookmark>) {
        withConnection { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement("DELETE FROM bookmarks WHERE book_id = ?").use {
                    it.setString(1, bookId)
                    it.executeUpdate()
                }
                conn.prepareStatement(
                    "INSERT INTO bookmarks (book_id, chapter_index, position, locator_json, title, created_at, sync_id, updated_at, remark, is_stale) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                ).use { ps ->
                    for (b in bookmarks) {
                        ps.setString(1, bookId)
                        ps.setInt(2, b.chapterIndex)
                        ps.setFloat(3, b.position)
                        ps.setString(4, b.locatorJson)
                        ps.setString(5, b.title)
                        ps.setLong(6, b.createdAt)
                        ps.setString(7, b.syncId.ifBlank { UUID.randomUUID().toString() })
                        ps.setLong(8, b.updatedAt.coerceAtLeast(b.createdAt))
                        ps.setString(9, b.remark)
                        ps.setInt(10, if (b.isStale) 1 else 0)
                        ps.addBatch()
                    }
                    ps.executeBatch()
                }
                conn.commit()
            } catch (e: Throwable) {
                conn.rollback()
                throw e
            } finally {
                conn.autoCommit = true
            }
        }
    }

    fun deleteBookmark(id: Long) {
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM bookmarks WHERE id = ?").use {
                it.setLong(1, id)
                it.executeUpdate()
            }
        }
    }

    fun getAllNotes(): List<Note> = queryNotes(null)

    fun getNotesForBook(bookId: String): List<Note> = queryNotes(bookId)

    private fun queryNotes(bookId: String?): List<Note> = withConnection { conn ->
        val sql = if (bookId == null) {
            "SELECT id, book_id, chapter_index, start_position, end_position, selected_text, note, color, created_at, type, sync_id, updated_at, is_stale FROM notes ORDER BY created_at DESC"
        } else {
            "SELECT id, book_id, chapter_index, start_position, end_position, selected_text, note, color, created_at, type, sync_id, updated_at, is_stale FROM notes WHERE book_id = ? ORDER BY chapter_index ASC, start_position ASC, created_at DESC"
        }
        conn.prepareStatement(sql).use { ps ->
            if (bookId != null) ps.setString(1, bookId)
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            Note(
                                id = rs.getLong("id"),
                                bookId = rs.getString("book_id"),
                                chapterIndex = rs.getInt("chapter_index"),
                                startPosition = rs.getInt("start_position"),
                                endPosition = rs.getInt("end_position"),
                                selectedText = rs.getString("selected_text"),
                                note = rs.getString("note"),
                                color = rs.getString("color"),
                                createdAt = rs.getLong("created_at"),
                                type = rs.getString("type"),
                                syncId = rs.getString("sync_id"),
                                updatedAt = rs.getLong("updated_at"),
                                isStale = rs.getInt("is_stale") != 0
                            )
                        )
                    }
                }
            }
        }
    }

    fun addNote(note: Note): Note {
        val syncId = note.syncId.ifBlank { UUID.randomUUID().toString() }
        val now = System.currentTimeMillis()
        val id = withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO notes (book_id, chapter_index, start_position, end_position, selected_text, note, color, created_at, type, sync_id, updated_at, is_stale) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                java.sql.Statement.RETURN_GENERATED_KEYS
            ).use { ps ->
                ps.setString(1, note.bookId)
                ps.setInt(2, note.chapterIndex)
                ps.setInt(3, note.startPosition)
                ps.setInt(4, note.endPosition)
                ps.setString(5, note.selectedText)
                ps.setString(6, note.note)
                ps.setString(7, note.color)
                ps.setLong(8, note.createdAt)
                ps.setString(9, note.type)
                ps.setString(10, syncId)
                ps.setLong(11, if (note.updatedAt > 0) note.updatedAt else now)
                ps.setInt(12, if (note.isStale) 1 else 0)
                ps.executeUpdate()
                ps.generatedKeys.use { keys -> if (keys.next()) keys.getLong(1) else 0L }
            }
        }
        return note.copy(id = id, syncId = syncId)
    }

    fun replaceNotesForBook(bookId: String, notes: List<Note>) {
        withConnection { conn ->
            conn.autoCommit = false
            try {
                conn.prepareStatement("DELETE FROM notes WHERE book_id = ?").use {
                    it.setString(1, bookId)
                    it.executeUpdate()
                }
                conn.prepareStatement(
                    "INSERT INTO notes (book_id, chapter_index, start_position, end_position, selected_text, note, color, created_at, type, sync_id, updated_at, is_stale) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                ).use { ps ->
                    for (n in notes) {
                        ps.setString(1, bookId)
                        ps.setInt(2, n.chapterIndex)
                        ps.setInt(3, n.startPosition)
                        ps.setInt(4, n.endPosition)
                        ps.setString(5, n.selectedText)
                        ps.setString(6, n.note)
                        ps.setString(7, n.color)
                        ps.setLong(8, n.createdAt)
                        ps.setString(9, n.type)
                        ps.setString(10, n.syncId.ifBlank { UUID.randomUUID().toString() })
                        ps.setLong(11, n.updatedAt.coerceAtLeast(n.createdAt))
                        ps.setInt(12, if (n.isStale) 1 else 0)
                        ps.addBatch()
                    }
                    ps.executeBatch()
                }
                conn.commit()
            } catch (e: Throwable) {
                conn.rollback()
                throw e
            } finally {
                conn.autoCommit = true
            }
        }
    }

    fun updateNoteContent(id: Long, noteText: String) {
        val now = System.currentTimeMillis()
        withConnection { conn ->
            conn.prepareStatement("UPDATE notes SET note = ?, type = ?, updated_at = ? WHERE id = ?").use { ps ->
                ps.setString(1, noteText)
                ps.setString(2, if (noteText.isNotBlank()) "note" else "highlight")
                ps.setLong(3, now)
                ps.setLong(4, id)
                ps.executeUpdate()
            }
        }
    }

    fun deleteNote(id: Long) {
        withConnection { conn ->
            conn.prepareStatement("DELETE FROM notes WHERE id = ?").use {
                it.setLong(1, id)
                it.executeUpdate()
            }
        }
    }

    // ── Reading Statistics ───────────────────────────────────────────────────

    fun recordReadingSession(bookId: String, durationMs: Long, startTimeMs: Long, endTimeMs: Long) {
        if (durationMs < 1_000L) return
        val dateStr = Instant.ofEpochMilli(startTimeMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO reading_records (book_id, date, duration, start_time, end_time, updated_at) VALUES (?, ?, ?, ?, ?, ?)"
            ).use { ps ->
                ps.setString(1, bookId)
                ps.setString(2, dateStr)
                ps.setLong(3, durationMs)
                ps.setLong(4, startTimeMs)
                ps.setLong(5, endTimeMs)
                ps.setLong(6, endTimeMs)
                ps.executeUpdate()
            }
        }
    }

    fun getDailyTotals(days: Int = 14): List<DailyTotal> {
        val today = LocalDate.now()
        val startDate = today.minusDays((days - 1).coerceAtLeast(0).toLong())
        val startStr = startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val totalsByDate = mutableMapOf<String, Long>()
        withConnection { conn ->
            conn.prepareStatement(
                "SELECT date, SUM(duration) AS total FROM reading_records WHERE date >= ? GROUP BY date ORDER BY date ASC"
            ).use { ps ->
                ps.setString(1, startStr)
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        totalsByDate[rs.getString("date")] = rs.getLong("total")
                    }
                }
            }
        }
        return (0 until days).map { offset ->
            val date = startDate.plusDays(offset.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            DailyTotal(date = date, totalDuration = totalsByDate[date] ?: 0L)
        }
    }

    fun getTotalReadingDurationMs(): Long = withConnection { conn ->
        conn.createStatement().use { stmt ->
            stmt.executeQuery("SELECT COALESCE(SUM(duration), 0) FROM reading_records").use { rs ->
                if (rs.next()) rs.getLong(1) else 0L
            }
        }
    }

    fun getReadingDurationByBook(): Map<String, Long> = withConnection { conn ->
        conn.createStatement().use { stmt ->
            stmt.executeQuery("SELECT book_id, SUM(duration) AS total FROM reading_records GROUP BY book_id ORDER BY total DESC").use { rs ->
                buildMap {
                    while (rs.next()) {
                        put(rs.getString("book_id"), rs.getLong("total"))
                    }
                }
            }
        }
    }

    // ── Preferences ──────────────────────────────────────────────────────────

    fun getPreference(key: String): String? = withConnection { conn ->
        conn.prepareStatement("SELECT pref_value FROM preferences WHERE pref_key = ?").use { ps ->
            ps.setString(1, key)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }
    }

    fun setPreference(key: String, value: String) {
        withConnection { conn ->
            conn.prepareStatement(
                "INSERT INTO preferences (pref_key, pref_value) VALUES (?, ?) ON CONFLICT(pref_key) DO UPDATE SET pref_value = excluded.pref_value"
            ).use { ps ->
                ps.setString(1, key)
                ps.setString(2, value)
                ps.executeUpdate()
            }
        }
    }

    fun getReflowSettings(): ReadFlowReflowSettings = ReadFlowReflowSettings(
        mode = ReadFlowReflowMode.fromKey(getPreference(KEY_REFLOW_MODE)),
        rhythm = ReadFlowCascadeRhythm.fromKey(getPreference(KEY_REFLOW_RHYTHM)),
        cascadeIndent = getPreference(KEY_REFLOW_INDENT)?.toBooleanStrictOrNull() ?: true,
        paraMarkerStyle = ReadFlowParaMarkerStyle.fromKey(getPreference(KEY_REFLOW_MARKER))
    )

    fun saveReflowSettings(settings: ReadFlowReflowSettings) {
        setPreference(KEY_REFLOW_MODE, settings.mode.key)
        setPreference(KEY_REFLOW_RHYTHM, settings.rhythm.key)
        setPreference(KEY_REFLOW_INDENT, settings.cascadeIndent.toString())
        setPreference(KEY_REFLOW_MARKER, settings.paraMarkerStyle.key)
    }

    fun getCustomFonts(): List<CustomFontPreset> =
        CustomFontPresetCodec.decode(getPreference(KEY_CUSTOM_FONTS))

    fun saveCustomFonts(presets: List<CustomFontPreset>) {
        setPreference(KEY_CUSTOM_FONTS, CustomFontPresetCodec.encode(presets))
    }

    fun getActiveFontType(): String = getPreference(KEY_ACTIVE_FONT) ?: "system"

    fun saveActiveFontType(fontType: String) {
        setPreference(KEY_ACTIVE_FONT, fontType)
    }

    fun getDarkMode(): Boolean = getPreference(KEY_DARK_MODE)?.toBooleanStrictOrNull() ?: false

    fun saveDarkMode(dark: Boolean) {
        setPreference(KEY_DARK_MODE, dark.toString())
    }

    fun getAccentHex(): String = normalizeAppAccentHex(getPreference(KEY_ACCENT_HEX) ?: DEFAULT_APP_ACCENT_HEX)

    fun saveAccentHex(hex: String) {
        setPreference(KEY_ACCENT_HEX, normalizeAppAccentHex(hex))
    }

    fun getBookshelfLayout(): String = getPreference(KEY_BOOKSHELF_LAYOUT) ?: "grid"

    fun saveBookshelfLayout(layout: String) {
        setPreference(KEY_BOOKSHELF_LAYOUT, layout)
    }

    fun getReaderThemeId(): String = getPreference(KEY_READER_THEME) ?: "paper_white"

    fun saveReaderThemeId(id: String) {
        setPreference(KEY_READER_THEME, id)
    }

    fun getReaderLayoutMode(): String = getPreference(KEY_READER_LAYOUT_MODE) ?: "scroll"

    fun saveReaderLayoutMode(mode: String) {
        setPreference(KEY_READER_LAYOUT_MODE, mode)
    }

    fun getReaderLineHeight(): Float = getPreference(KEY_READER_LINE_HEIGHT)?.toFloatOrNull()?.coerceIn(1.2f, 2.4f) ?: 1.65f

    fun saveReaderLineHeight(value: Float) {
        setPreference(KEY_READER_LINE_HEIGHT, value.coerceIn(1.2f, 2.4f).toString())
    }

    fun getUseWebReaderEngine(): Boolean = getPreference(KEY_USE_WEB_READER)?.toBooleanStrictOrNull() ?: true

    fun saveUseWebReaderEngine(enabled: Boolean) {
        setPreference(KEY_USE_WEB_READER, enabled.toString())
    }

    fun getWebdavConfig(): WebdavConfig = WebdavConfig(
        enabled = getPreference(KEY_WEBDAV_ENABLED)?.toBooleanStrictOrNull() ?: false,
        serverUrl = getPreference(KEY_WEBDAV_URL).orEmpty(),
        username = getPreference(KEY_WEBDAV_USER).orEmpty(),
        syncPath = getPreference(KEY_WEBDAV_PATH)?.ifBlank { "LumiBooks" } ?: "LumiBooks",
        lastSyncTime = getPreference(KEY_WEBDAV_LAST_SYNC)?.toLongOrNull() ?: 0L,
        syncBookFiles = getPreference(KEY_WEBDAV_SYNC_BOOKS)?.toBooleanStrictOrNull() ?: true,
        syncReadingData = getPreference(KEY_WEBDAV_SYNC_DATA)?.toBooleanStrictOrNull() ?: true
    ).normalized()

    fun saveWebdavConfig(config: WebdavConfig) {
        val norm = config.normalized()
        setPreference(KEY_WEBDAV_ENABLED, norm.enabled.toString())
        setPreference(KEY_WEBDAV_URL, norm.serverUrl)
        setPreference(KEY_WEBDAV_USER, norm.username)
        setPreference(KEY_WEBDAV_PATH, norm.syncPath)
        setPreference(KEY_WEBDAV_LAST_SYNC, norm.lastSyncTime.toString())
        setPreference(KEY_WEBDAV_SYNC_BOOKS, norm.syncBookFiles.toString())
        setPreference(KEY_WEBDAV_SYNC_DATA, norm.syncReadingData.toString())
    }

    fun getWebdavPassword(): String {
        val encoded = getPreference(KEY_WEBDAV_SECRET) ?: return ""
        return runCatching {
            val bytes = Base64.getDecoder().decode(encoded)
            val mask = OBFUSCATION_KEY.toByteArray(Charsets.UTF_8)
            ByteArray(bytes.size) { i -> (bytes[i].toInt() xor mask[i % mask.size].toInt()).toByte() }
                .toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun saveWebdavPassword(password: String) {
        val raw = password.toByteArray(Charsets.UTF_8)
        val mask = OBFUSCATION_KEY.toByteArray(Charsets.UTF_8)
        val xored = ByteArray(raw.size) { i -> (raw[i].toInt() xor mask[i % mask.size].toInt()).toByte() }
        setPreference(KEY_WEBDAV_SECRET, Base64.getEncoder().encodeToString(xored))
    }

    private fun readBook(rs: ResultSet): Book {
        val formatName = rs.getString("format")
        val format = runCatching { BookFormat.valueOf(formatName) }.getOrDefault(BookFormat.TXT)
        return Book(
            id = rs.getString("id"),
            title = rs.getString("title"),
            author = rs.getString("author"),
            filePath = rs.getString("file_path"),
            coverPath = rs.getString("cover_path"),
            format = format,
            lastReadTime = rs.getLong("last_read_time"),
            readingProgress = rs.getFloat("reading_progress"),
            locatorJson = rs.getString("locator_json"),
            createdAt = rs.getLong("created_at"),
            isFavorite = rs.getInt("is_favorite") != 0,
            isPinned = rs.getInt("is_pinned") != 0,
            isCloudOnly = rs.getInt("is_cloud_only") != 0,
            remoteFileName = rs.getString("remote_file_name"),
            metadataUpdatedAt = rs.getLong("metadata_updated_at"),
            sourceSha256 = rs.getString("source_sha256"),
            sourceDisplayName = rs.getString("source_display_name"),
            sourceLastModified = rs.getLong("source_last_modified"),
            isArchived = rs.getInt("is_archived") != 0,
            isManuallyMarkedRead = rs.getInt("is_manually_marked_read") != 0
        )
    }

    private companion object {
        const val KEY_REFLOW_MODE = "reflow_mode"
        const val KEY_REFLOW_RHYTHM = "reflow_rhythm"
        const val KEY_REFLOW_INDENT = "reflow_indent"
        const val KEY_REFLOW_MARKER = "reflow_marker"
        const val KEY_CUSTOM_FONTS = "custom_fonts"
        const val KEY_ACTIVE_FONT = "active_font"
        const val KEY_DARK_MODE = "dark_mode"
        const val KEY_ACCENT_HEX = "accent_hex"
        const val KEY_BOOKSHELF_LAYOUT = "bookshelf_layout"
        const val KEY_READER_THEME = "reader_theme_id"
        const val KEY_READER_LAYOUT_MODE = "reader_layout_mode"
        const val KEY_READER_LINE_HEIGHT = "reader_line_height"
        const val KEY_USE_WEB_READER = "use_web_reader_engine"
        const val KEY_WEBDAV_ENABLED = "webdav_enabled"
        const val KEY_WEBDAV_URL = "webdav_url"
        const val KEY_WEBDAV_USER = "webdav_user"
        const val KEY_WEBDAV_PATH = "webdav_path"
        const val KEY_WEBDAV_LAST_SYNC = "webdav_last_sync"
        const val KEY_WEBDAV_SYNC_BOOKS = "webdav_sync_books"
        const val KEY_WEBDAV_SYNC_DATA = "webdav_sync_data"
        const val KEY_WEBDAV_SECRET = "webdav_secret_v1"
        const val OBFUSCATION_KEY = "ReadFlowDesktopWebDAV#2026"
    }
}
