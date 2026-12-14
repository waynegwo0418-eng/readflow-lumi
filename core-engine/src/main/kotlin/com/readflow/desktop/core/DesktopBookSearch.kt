package com.readflow.desktop.core

data class DesktopSearchHit(
    val chapterIndex: Int,
    val chapterTitle: String,
    val matchOffset: Int,
    val matchLength: Int,
    val snippet: String
)

object DesktopBookSearch {
    fun search(
        chapters: List<LoadedChapter>,
        query: String,
        maxResults: Int = 200
    ): List<DesktopSearchHit> {
        val needle = query.trim()
        if (needle.isEmpty() || maxResults <= 0) return emptyList()

        val hits = ArrayList<DesktopSearchHit>()
        for (chapter in chapters) {
            val text = chapter.plainText
            if (text.isEmpty()) continue
            var cursor = 0
            while (cursor <= text.length - needle.length) {
                val found = text.indexOf(needle, cursor, ignoreCase = true)
                if (found < 0) break

                val startCtx = (found - 28).coerceAtLeast(0)
                val endCtx = (found + needle.length + 28).coerceAtMost(text.length)
                val snippetRaw = text.substring(startCtx, endCtx)
                    .replace('\n', ' ')
                    .replace('\r', ' ')
                    .trim()
                val prefix = if (startCtx > 0) "…" else ""
                val suffix = if (endCtx < text.length) "…" else ""

                hits += DesktopSearchHit(
                    chapterIndex = chapter.index,
                    chapterTitle = chapter.title,
                    matchOffset = found,
                    matchLength = needle.length,
                    snippet = "$prefix$snippetRaw$suffix"
                )
                if (hits.size >= maxResults) return hits
                cursor = found + needle.length.coerceAtLeast(1)
            }
        }
        return hits
    }
}
