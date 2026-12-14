package com.huangder.lumibooks.ui.reader.reflow

import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import java.text.BreakIterator
import java.util.Locale

data class SentenceSpan(
    val start: Int,
    val end: Int,
    val text: String
)

data class SenseGroupChunk(
    val start: Int,
    val end: Int,
    var text: String,
    var indentLevel: Int
)

object SenseGroupEngine {

    private val CJK_FULL_PUNCT: Set<Char> =
        "，。！？；：、（）《》「」『』“”’‘—…·【】〔〕〈〉".toSet()

    private val ENGLISH_ABBREVIATIONS = setOf(
        "dr.", "mr.", "mrs.", "ms.", "prof.", "sr.", "jr.", "st.", "vs.",
        "etc.", "e.g.", "i.e.", "fig.", "no.", "vol.", "ch.", "pp.",
        "inc.", "ltd.", "co.", "u.s.", "u.s.a.", "u.k."
    )

    private val CITATION_RE_BRACKET = Regex("""^\[[0-9a-zA-Z]{1,4}]$""")
    private val CITATION_RE_PAREN = Regex("""^\([0-9]{1,3}\)$""")
    private val CITATION_RE_CIRCLED = Regex("""^[\u2460-\u2473]$""")
    private val CITATION_RE_SUPER = Regex("""^[¹²³⁴⁵⁶⁷⁸⁹⁰]+$""")

    private val INITIAL_SURNAME_RE = Regex("""^[a-z]\.$""")
    private val NEXT_CAP_RE = Regex("""^\s*[A-Z]""")
    private val DECIMAL_END_RE = Regex("""[0-9]\.$""")
    private val CLOSING_PREFIX_RE = Regex("""^[”’」』）)\]>》]+""")
    private val CLOSING_STRIP_RE = Regex("""^[”’」』）)\]>》\s]+""")
    private val TRAILING_CITATION_ONLY_RE = Regex("""^(\[[0-9a-zA-Z]{1,4}]|\([0-9]{1,3}\)|[\u2460-\u2473])\s*$""")
    private val DIALOGUE_ATTR_RE = Regex("""(?:说|道|问|笑|叹|答|喊|叫|想|补|接)[。！!？?]*$""")
    private val TRAILING_QUOTE_END_RE = Regex("""[”’」』"']$""")

    private val INLINE_CIT_AFTER_OPEN_RE = Regex("""^([0-9a-zA-Z]{1,4}[\])]\s*)""")
    private val INLINE_CIT_LEAD_RE = Regex("""^(\s*(?:\[[0-9a-zA-Z]{1,4}]|\([0-9]{1,3}\)|[\u2460-\u2473])+)""")
    private val TRAILING_OPEN_QUOTE_RE = Regex("""([“‘「『《（]+)\s*$""")

    fun hasCjk(text: String): Boolean = text.any { ch ->
        ch in '\u4e00'..'\u9fff' || ch in '\u3400'..'\u4dbf' || ch in '\uf900'..'\ufaff'
    }

    fun isCitationChunk(text: String): Boolean {
        val s = text.trim()
        if (s.isEmpty()) return false
        return CITATION_RE_BRACKET.matches(s) ||
            CITATION_RE_PAREN.matches(s) ||
            CITATION_RE_CIRCLED.matches(s) ||
            CITATION_RE_SUPER.matches(s)
    }

    /**
     * Unified visual width (vw) across Chinese, English, and mixed text.
     * CJK ideographs = 1.0, fullwidth punct = 0.85, ASCII printable = 0.52, whitespace = 0.38.
     */
    fun computeVisualWidth(text: String): Double {
        var width = 0.0
        for (ch in text) {
            val code = ch.code
            width += when {
                ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' -> 0.38
                code in 0x21..0x7e -> 0.52
                ch in CJK_FULL_PUNCT -> 0.85
                else -> 1.0
            }
        }
        return width
    }

    fun detectParagraphScript(text: String, bookLang: String? = null): String {
        var cjkCount = 0
        var latinCount = 0
        for (ch in text) {
            val code = ch.code
            if (code in 0x4e00..0x9fff || code in 0x3400..0x4dbf || code in 0xf900..0xfaff) {
                cjkCount++
            } else if (code in 0x41..0x5a || code in 0x61..0x7a) {
                latinCount++
            }
        }
        val letters = cjkCount + latinCount
        if (letters > 0) {
            if (cjkCount.toDouble() / letters >= 0.15) return "zh"
            if (latinCount.toDouble() / letters >= 0.5) return "en"
        }
        if (!bookLang.isNullOrBlank() && bookLang.trim().startsWith("zh", ignoreCase = true)) {
            return "zh"
        }
        return "en"
    }

    private fun getSentenceLocale(text: String, lang: String?): Locale {
        if (hasCjk(text)) return Locale.SIMPLIFIED_CHINESE
        if (Regex("[a-zA-Z]{2,}").containsMatchIn(text)) return Locale.ENGLISH
        if (!lang.isNullOrBlank()) {
            return Locale.forLanguageTag(lang.trim())
        }
        return Locale.ENGLISH
    }

    private fun endsWithAbbreviationOrDecimal(segment: String, nextSegment: String): Boolean {
        val s = segment.trimEnd()
        if (s.isEmpty()) return false
        val lastSpace = maxOf(s.lastIndexOf(' '), s.lastIndexOf('\n'), s.lastIndexOf('\t'))
        val tail = (if (lastSpace >= 0) s.substring(lastSpace + 1) else s).lowercase(Locale.ROOT)
        if (tail in ENGLISH_ABBREVIATIONS) return true
        if (INITIAL_SURNAME_RE.matches(tail) && NEXT_CAP_RE.containsMatchIn(nextSegment)) return true
        if (DECIMAL_END_RE.containsMatchIn(tail) && nextSegment.trimStart().firstOrNull()?.isDigit() == true) {
            return true
        }
        return false
    }

    private fun startsWithGluedClosingOrCitation(segment: String): Boolean {
        val trimmed = segment.trim()
        if (trimmed.isEmpty()) return true
        if (isCitationChunk(trimmed)) return true
        if (CLOSING_PREFIX_RE.containsMatchIn(trimmed)) {
            val rest = CLOSING_STRIP_RE.replaceFirst(trimmed, "")
            if (rest.isEmpty() || isCitationChunk(rest)) return true
        }
        if (TRAILING_CITATION_ONLY_RE.matches(trimmed)) return true
        return false
    }

    private fun isShortDialogueAttribution(prevText: String, nextText: String): Boolean {
        val p = prevText.trimEnd()
        if (!TRAILING_QUOTE_END_RE.containsMatchIn(p)) return false
        val n = nextText.trim()
        if (n.isEmpty() || n.length > 8) return false
        return DIALOGUE_ATTR_RE.containsMatchIn(n)
    }

    internal inline fun <T> segmentWithAndroidIcu(
        factoryMethod: String,
        locale: Locale,
        text: String,
        crossinline buildItem: (start: Int, end: Int) -> T
    ): List<T>? = runCatching {
        val cls = Class.forName("android.icu.text.BreakIterator")
        val done = cls.getField("DONE").getInt(null)
        val instance = cls.getMethod(factoryMethod, Locale::class.java).invoke(null, locale)
        cls.getMethod("setText", String::class.java).invoke(instance, text)
        val firstM = cls.getMethod("first")
        val nextM = cls.getMethod("next")
        val out = mutableListOf<T>()
        var start = firstM.invoke(instance) as Int
        var end = nextM.invoke(instance) as Int
        while (end != done) {
            if (end > start) out.add(buildItem(start, end))
            start = end
            end = nextM.invoke(instance) as Int
        }
        out.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun segmentRawSentences(text: String, locale: Locale): MutableList<SentenceSpan> {
        segmentWithAndroidIcu(
            factoryMethod = "getSentenceInstance",
            locale = locale,
            text = text
        ) { s, e -> SentenceSpan(s, e, text.substring(s, e)) }?.let { return it.toMutableList() }

        val rawSpans = mutableListOf<SentenceSpan>()

        val jvmIterator = runCatching { BreakIterator.getSentenceInstance(locale) }.getOrNull()
        if (jvmIterator != null) {
            jvmIterator.setText(text)
            var start = jvmIterator.first()
            var end = jvmIterator.next()
            while (end != BreakIterator.DONE) {
                if (end > start) {
                    rawSpans.add(SentenceSpan(start, end, text.substring(start, end)))
                }
                start = end
                end = jvmIterator.next()
            }
            if (rawSpans.isNotEmpty()) return rawSpans
        }

        // Pure fallback
        var start = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            val isEndPunct = ch == '。' || ch == '！' || ch == '？' || ch == '!' || ch == '?'
            val isEnPeriod = ch == '.' && (i == text.length - 1 || text[i + 1].isWhitespace())
            if (isEndPunct || isEnPeriod) {
                var j = i + 1
                while (j < text.length && (text[j] in "”’」』）)]" || text[j].isWhitespace())) {
                    j++
                }
                rawSpans.add(SentenceSpan(start, j, text.substring(start, j)))
                start = j
                i = j - 1
            }
            i++
        }
        if (start < text.length) {
            rawSpans.add(SentenceSpan(start, text.length, text.substring(start)))
        }
        return rawSpans
    }

    /**
     * Split paragraph plain text into exact contiguous bilingual sentences while protecting
     * abbreviations, decimals, closing quotes, and inline citations like [1] so citations never stand alone.
     */
    fun splitSentencesBilingual(text: String, lang: String? = null): List<SentenceSpan> {
        if (text.isBlank()) return emptyList()
        val locale = getSentenceLocale(text, lang)
        val rawSpans = segmentRawSentences(text, locale)

        data class MutableSpan(var start: Int, var end: Int, var text: String)

        val merged = mutableListOf<MutableSpan>()
        for (span in rawSpans) {
            if (merged.isEmpty()) {
                merged.add(MutableSpan(span.start, span.end, span.text))
                continue
            }
            val prev = merged.last()
            val shouldMerge =
                span.text.isBlank() ||
                    startsWithGluedClosingOrCitation(span.text) ||
                    endsWithAbbreviationOrDecimal(prev.text, span.text) ||
                    isShortDialogueAttribution(prev.text, span.text)

            if (shouldMerge) {
                prev.end = span.end
                prev.text = text.substring(prev.start, prev.end)
            } else {
                merged.add(MutableSpan(span.start, span.end, span.text))
            }
        }

        for (i in 1 until merged.size) {
            val prev = merged[i - 1]
            val cur = merged[i]
            val prevEndsOpenBracket = prev.text.endsWith('[') || prev.text.endsWith('(')
            val citMatch = if (prevEndsOpenBracket) {
                INLINE_CIT_AFTER_OPEN_RE.find(cur.text)
            } else {
                INLINE_CIT_LEAD_RE.find(cur.text)
            }
            val citGroup = citMatch?.groupValues?.getOrNull(1)
            if (!citGroup.isNullOrEmpty()) {
                val citLen = citGroup.length
                if (cur.start + citLen <= cur.end) {
                    prev.end += citLen
                    prev.text = text.substring(prev.start, prev.end)
                    cur.start += citLen
                    cur.text = text.substring(cur.start, cur.end)
                }
            }
            val openMatch = TRAILING_OPEN_QUOTE_RE.find(prev.text)
            if (openMatch != null) {
                val shiftLen = openMatch.value.length
                if (shiftLen < prev.text.length && cur.start - shiftLen >= prev.start) {
                    prev.end -= shiftLen
                    prev.text = text.substring(prev.start, prev.end)
                    cur.start -= shiftLen
                    cur.text = text.substring(cur.start, cur.end)
                }
            }
        }

        return merged
            .filter { it.text.isNotBlank() && it.end > it.start }
            .map { SentenceSpan(it.start, it.end, it.text) }
    }

    /**
     * Dynamically segments a single sentence into syntactically cohesive sense-group lines.
     */
    fun segmentSenseGroupsDP(
        sentence: String,
        rhythm: ReadFlowCascadeRhythm = ReadFlowCascadeRhythm.BALANCED,
        lang: String? = null,
        viewportChars: Double? = null
    ): List<SenseGroupChunk> {
        if (sentence.isBlank()) return emptyList()
        val script = detectParagraphScript(sentence, lang)
        return if (script == "zh") {
            ChineseProsodyEngine.segmentChineseProsodyDP(sentence, rhythm, viewportChars)
        } else {
            EnglishVstfEngine.segmentEnglishVstfDP(sentence, rhythm, viewportChars)
        }
    }
}
