package com.huangder.lumibooks.ui.reader.reflow

import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.ui.reader.HighlightAnchorResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReadFlowReflowFormatterTest {

    @Test
    fun `original mode returns input unchanged`() {
        val input = "第一句结束了。第二句紧随其后。"
        val output = ReadFlowReflowFormatter.format(
            text = input,
            settings = ReadFlowReflowSettings(mode = ReadFlowReflowMode.ORIGINAL),
            textSizePx = 42f
        )
        assertEquals(input, output.toString())
    }

    @Test
    fun `sentence mode splits paragraphs into one sentence per line and adds marker span`() {
        val input = "第一句话很清晰。第二句话也非常自然。第三句收尾。"
        val output = ReadFlowReflowFormatter.format(
            text = input,
            settings = ReadFlowReflowSettings(
                mode = ReadFlowReflowMode.SENTENCE,
                paraMarkerStyle = ReadFlowParaMarkerStyle.BAR
            ),
            textSizePx = 40f
        ) as Spanned

        val lines = output.toString().lines().filter { it.isNotBlank() }
        assertEquals(3, lines.size)
        val markers = output.getSpans(0, output.length, ReadFlowParaMarkerSpan::class.java)
        assertEquals(1, markers.size)
    }

    @Test
    fun `cascade mode applies indentation spans while preserving highlight anchor normalization`() {
        val original = "当微风轻轻吹过寂静的湖面时，岸边的芦苇便随着水波缓缓摇曳。"
        val spanned = SpannableStringBuilder(original).apply {
            setSpan(ForegroundColorSpan(Color.BLUE), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        val output = ReadFlowReflowFormatter.format(
            text = spanned,
            settings = ReadFlowReflowSettings(
                mode = ReadFlowReflowMode.CASCADE,
                rhythm = ReadFlowCascadeRhythm.BALANCED,
                cascadeIndent = true,
                paraMarkerStyle = ReadFlowParaMarkerStyle.DOT
            ),
            textSizePx = 42f
        ) as Spanned

        val indents = output.getSpans(0, output.length, ReadFlowIndentSpan::class.java)
        assertTrue("Expected ReadFlowIndentSpan instances for cascade reflow", indents.isNotEmpty())
        assertTrue(output.getSpans(0, output.length, ForegroundColorSpan::class.java).isNotEmpty())

        // Verify HighlightAnchorResolver resolves spans across reflowed newlines accurately.
        val excerpt = "湖面时，岸边的芦苇"
        val origStart = original.indexOf(excerpt)
        val resolved = HighlightAnchorResolver.resolve(
            chapterText = output,
            storedStart = origStart,
            storedEnd = origStart + excerpt.length,
            selectedText = excerpt
        )
        assertNotNull("Expected HighlightAnchorResolver to relocate excerpt after cascade reflow", resolved)
        val matched = output.subSequence(resolved!!.start, resolved.end).toString()
            .filterNot(Char::isWhitespace)
        assertEquals(excerpt, matched)
    }
}
