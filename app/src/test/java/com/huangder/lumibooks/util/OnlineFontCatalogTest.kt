package com.huangder.lumibooks.util

import com.huangder.lumibooks.domain.model.OnlineFontCatalogCodec
import com.huangder.lumibooks.domain.model.OnlineFontCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnlineFontCatalogTest {

    @Test
    fun `bundled and docs font catalogs exist, match, and parse all curated fonts`() {
        val docsFile = resolveRepoFile("docs/fonts-catalog.json")
        val assetFile = resolveRepoFile("app/src/main/assets/readflow/fonts_catalog.json")

        assertTrue("Missing docs/fonts-catalog.json at ${docsFile.absolutePath}", docsFile.isFile)
        assertTrue("Missing bundled fonts_catalog.json at ${assetFile.absolutePath}", assetFile.isFile)

        val docsJson = docsFile.readText(Charsets.UTF_8)
        val assetJson = assetFile.readText(Charsets.UTF_8)
        assertEquals("docs catalog and bundled asset catalog must match", docsJson.trim(), assetJson.trim())

        val fonts = OnlineFontCatalogCodec.parse(assetJson)
        assertEquals(13, fonts.size)
        assertTrue(fonts.any { it.id == "noto_serif_sc" && it.category == OnlineFontCategory.SERIF })
        assertTrue(fonts.any { it.id == "lxgw_wenkai_screen" && it.category == OnlineFontCategory.KAI })
        assertTrue(fonts.any { it.id == "misans" && it.category == OnlineFontCategory.SANS })
        assertTrue(fonts.any { it.id == "literata" && it.category == OnlineFontCategory.LATIN })
        fonts.forEach { item ->
            assertTrue("Expected positive sizeBytes for ${item.id}", item.sizeBytes > 0L)
            assertTrue("Expected https URLs for ${item.id}", item.urls.isNotEmpty())
            item.urls.forEach { url ->
                assertTrue("Invalid URL for ${item.id}: $url", OnlineFontUrlValidator.validateHttpsUrl(url).isSuccess)
            }
        }
    }

    @Test
    fun `url validator enforces https and blocks loopback or private network hosts`() {
        assertTrue(
            OnlineFontUrlValidator.validateHttpsUrl("https://cdn.jsdelivr.net/gh/lxgw/LxgwWenKai-Lite@main/fonts/TTF/LXGWWenKaiLite-Regular.ttf").isSuccess
        )
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("http://example.com/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("file:///sdcard/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://localhost/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://127.0.0.1/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://10.0.0.5/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://192.168.1.10/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://172.16.0.1/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://172.31.255.1/font.ttf").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://169.254.169.254/latest").isSuccess)
        assertFalse(OnlineFontUrlValidator.validateHttpsUrl("https://[::1]/font.ttf").isSuccess)
        assertTrue(OnlineFontUrlValidator.validateHttpsUrl("https://172.32.0.1/font.ttf").isSuccess)
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
            File("app", relativePath)
        )
        return candidates.firstOrNull { it.isFile } ?: File(relativePath)
    }
}
