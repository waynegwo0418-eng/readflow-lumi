package com.huangder.lumibooks.ui.reader.reflow

import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SenseGroupEngineTest {

    @Test
    fun `splits Chinese sentences while preserving closing quotes and dialogue attribution`() {
        val paragraph = "春天来了。“风很柔和，”他说。“我们一起去山上看日出吧！”这就是清晨的约定。"
        val sentences = SenseGroupEngine.splitSentencesBilingual(paragraph, lang = "zh")

        assertTrue("Expected at least 3 sentences, got ${sentences.size}", sentences.size >= 3)
        // Reconstructed text preserves every non-whitespace character in order.
        val rejoined = sentences.joinToString("") { it.text }.filterNot(Char::isWhitespace)
        assertEquals(paragraph.filterNot(Char::isWhitespace), rejoined)
        // Ensure a short dialogue attribution doesn't sit stranded by itself.
        assertTrue(sentences.none { it.text.trim() == "”他说。" })
    }

    @Test
    fun `protects English abbreviations and decimals from false sentence breaks`() {
        val paragraph =
            "Dr. Smith spent \$3.14 on coffee at 8 a.m. vs. \$5.50 at noon. Then he walked home."
        val sentences = SenseGroupEngine.splitSentencesBilingual(paragraph, lang = "en")

        assertEquals(2, sentences.size)
        assertTrue(sentences[0].text.contains("Dr. Smith"))
        assertTrue(sentences[0].text.contains("3.14"))
        assertTrue(sentences[1].text.contains("Then he walked home."))
    }

    @Test
    fun `segments Chinese long sentence into cohesive sense groups with cascade indent levels`() {
        val sentence =
            "当夜幕渐渐降临在安静的山谷时，远处的灯火沿着蜿蜒的小路一盏接一盏地亮了起来。"
        val chunks = SenseGroupEngine.segmentSenseGroupsDP(
            sentence = sentence,
            rhythm = ReadFlowCascadeRhythm.BALANCED,
            lang = "zh"
        )

        assertTrue("Expected multi-line cascade for long Chinese sentence, got ${chunks.size}", chunks.size >= 2)
        assertEquals(0, chunks.first().indentLevel)
        assertTrue(chunks.drop(1).all { it.indentLevel in 1..2 })
        val rebuilt = chunks.joinToString("") { it.text }.filterNot(Char::isWhitespace)
        assertEquals(sentence.filterNot(Char::isWhitespace), rebuilt)
    }

    @Test
    fun `segments English clause into balanced VSTF chunks`() {
        val sentence =
            "Although the morning mist lingered over the quiet river valley, the travelers packed their satchels and resumed the climb toward the ridge."
        val chunks = SenseGroupEngine.segmentSenseGroupsDP(
            sentence = sentence,
            rhythm = ReadFlowCascadeRhythm.BALANCED,
            lang = "en"
        )

        assertTrue("Expected multi-line cascade for long English sentence, got ${chunks.size}", chunks.size >= 2)
        assertEquals(0, chunks.first().indentLevel)
        val rebuilt = chunks.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
        assertEquals(sentence.replace(Regex("\\s+"), " ").trim(), rebuilt)
    }
}
