package com.readflow.desktop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBookSearchTest {
    private val chapters = listOf(
        LoadedChapter(0, "第一章", "清晨的薄雾笼罩在河谷上。ReadFlow 让阅读更有节奏。", ""),
        LoadedChapter(1, "第二章", "夜色降临时，READFLOW 的意群阶梯模式格外清晰。", "")
    )

    @Test
    fun `finds case-insensitive hits across chapters with snippets`() {
        val hits = DesktopBookSearch.search(chapters, "readflow")
        assertEquals(2, hits.size)
        assertEquals(0, hits[0].chapterIndex)
        assertTrue(hits[0].snippet.contains("ReadFlow"))
        assertEquals(1, hits[1].chapterIndex)
        assertTrue(hits[1].snippet.contains("READFLOW"))
    }

    @Test
    fun `honors maxResults cap and blank queries`() {
        assertTrue(DesktopBookSearch.search(chapters, "   ").isEmpty())
        val limited = DesktopBookSearch.search(chapters, "readflow", maxResults = 1)
        assertEquals(1, limited.size)
    }
}
