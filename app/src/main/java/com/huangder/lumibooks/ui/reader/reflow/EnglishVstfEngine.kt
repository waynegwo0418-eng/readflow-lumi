package com.huangder.lumibooks.ui.reader.reflow

import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class EnglishRhythmPreset(
    val id: ReadFlowCascadeRhythm,
    val minWords: Int,
    val maxWords: Int,
    val hardMaxWords: Int
)

/**
 * English VSTF (Visual-Syntactic Text Formatting / LiveInk) Engine (1:1 Kotlin port).
 */
object EnglishVstfEngine {

    val ENGLISH_RHYTHM_PRESETS: Map<ReadFlowCascadeRhythm, EnglishRhythmPreset> = mapOf(
        ReadFlowCascadeRhythm.BALANCED to EnglishRhythmPreset(ReadFlowCascadeRhythm.BALANCED, 3, 5, 6),
        ReadFlowCascadeRhythm.RELAXED to EnglishRhythmPreset(ReadFlowCascadeRhythm.RELAXED, 4, 7, 8),
        ReadFlowCascadeRhythm.WIDE to EnglishRhythmPreset(ReadFlowCascadeRhythm.WIDE, 6, 9, 11),
        ReadFlowCascadeRhythm.EXPANSIVE to EnglishRhythmPreset(ReadFlowCascadeRhythm.EXPANSIVE, 8, 12, 14)
    )

    private data class EnToken(
        val start: Int,
        val end: Int,
        val text: String,
        val trimmed: String,
        val lowerClean: String,
        val wordCount: Int,
        val visualWidth: Double,
        val endsWithStrongBreak: Boolean,
        val endsWithCommaBreak: Boolean,
        val endsWithPunct: Boolean,
        val startsWithClosingPunct: Boolean,
        val endsWithOpeningPunct: Boolean,
        val isCitation: Boolean
    )

    private val CLOSING_PUNCT = ",.!?;:”’)]>—…".toSet()
    private val OPENING_PUNCT = "“‘([<".toSet()
    private val STRONG_BREAK_CHARS = setOf(';', ':', '—')
    private val COMMA_BREAK_CHARS = setOf(',')

    private val EN_DETERMINERS = setOf(
        "the", "a", "an", "this", "that", "these", "those", "my", "your", "his", "her", "its",
        "our", "their", "some", "any", "every", "each", "no", "such"
    )

    private val EN_AUXILIARIES = setOf(
        "is", "are", "was", "were", "be", "been", "being", "am", "has", "have", "had",
        "will", "would", "can", "could", "should", "may", "might", "must", "do", "does", "did", "not"
    )

    private val EN_SUBORDINATE_OPENERS = setOf(
        "because", "although", "though", "while", "whereas", "since", "unless", "until", "if",
        "when", "whenever", "where", "wherever", "whether", "which", "who", "whom", "whose",
        "that", "whatever", "however", "therefore", "moreover", "furthermore", "nevertheless",
        "meanwhile", "instead"
    )

    private val EN_COORDINATING_CONJ = setOf("and", "but", "or", "nor", "yet", "so")

    private val EN_PREP_OPENERS = setOf(
        "in", "on", "at", "for", "with", "by", "from", "about", "into", "through", "throughout",
        "during", "before", "after", "under", "over", "above", "below", "between", "among",
        "without", "within", "against", "across", "despite", "toward", "towards", "beyond",
        "around", "upon"
    )

    private val EN_TINY_PRONOUNS = setOf("it", "him", "her", "them", "me", "us", "you", "this", "that")

    private val LEADING_EDGE_PUNCT_RE = Regex("""^[\s"'“‘(\[<]+""")
    private val TRAILING_EDGE_PUNCT_RE = Regex("""[\s"'”’)\]>.,!?;:—…]+$""")
    private val CITATION_START_RE = Regex("""^(\[[0-9a-zA-Z]{1,4}]|\([0-9]{1,3}\))""")

    private fun isAsciiAlphaNum(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

    private fun computeEnglishVisualWidth(text: String): Double {
        var w = 0.0
        for (ch in text) {
            val code = ch.code
            w += when {
                ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' -> 0.32
                code in 0x21..0x7e -> 0.52
                else -> 0.9
            }
        }
        return w
    }

    private fun stripEdgePunctLower(s: String): String {
        val noLead = LEADING_EDGE_PUNCT_RE.replaceFirst(s.trim(), "")
        val noTrail = TRAILING_EDGE_PUNCT_RE.replaceFirst(noLead, "")
        return noTrail.lowercase(Locale.ROOT)
    }

    private fun tokenizeEnglishWords(sentence: String): List<EnToken> {
        data class MutableRaw(var start: Int, var end: Int, var text: String)

        val raw = mutableListOf<MutableRaw>()
        var i = 0
        while (i < sentence.length) {
            val ch = sentence[i]
            if (ch.isWhitespace()) {
                var j = i + 1
                while (j < sentence.length && sentence[j].isWhitespace()) j++
                if (raw.isNotEmpty()) {
                    val prev = raw.last()
                    prev.end = j
                    prev.text = sentence.substring(prev.start, prev.end)
                }
                i = j
                continue
            }
            if (isAsciiAlphaNum(ch)) {
                var j = i + 1
                while (j < sentence.length) {
                    val cur = sentence[j]
                    val next = sentence.getOrNull(j + 1)
                    if (isAsciiAlphaNum(cur)) {
                        j++
                    } else if ((cur == '\'' || cur == '’' || cur == '-' || cur == '.') &&
                        next != null && isAsciiAlphaNum(next)
                    ) {
                        j++
                    } else {
                        break
                    }
                }
                raw.add(MutableRaw(i, j, sentence.substring(i, j)))
                i = j
                continue
            }
            if ((ch == '[' || ch == '(') && i + 2 < sentence.length) {
                val m = CITATION_START_RE.find(sentence.substring(i))
                val matched = m?.groupValues?.getOrNull(1)
                if (!matched.isNullOrEmpty()) {
                    val end = i + matched.length
                    if (raw.isNotEmpty()) {
                        val prev = raw.last()
                        prev.end = end
                        prev.text = sentence.substring(prev.start, end)
                    } else {
                        raw.add(MutableRaw(i, end, matched))
                    }
                    i = end
                    continue
                }
            }
            if (ch == '-' && sentence.getOrNull(i + 1) == '-') {
                if (raw.isNotEmpty()) {
                    val prev = raw.last()
                    prev.end = i + 2
                    prev.text = sentence.substring(prev.start, prev.end)
                } else {
                    raw.add(MutableRaw(i, i + 2, "--"))
                }
                i += 2
                continue
            }
            if (ch in CLOSING_PUNCT && raw.isNotEmpty()) {
                val prev = raw.last()
                prev.end = i + 1
                prev.text = sentence.substring(prev.start, prev.end)
            } else if (ch in OPENING_PUNCT) {
                var j = i + 1
                while (j < sentence.length && !sentence[j].isWhitespace() && sentence[j] !in CLOSING_PUNCT) {
                    if (isAsciiAlphaNum(sentence[j])) {
                        while (j < sentence.length &&
                            (isAsciiAlphaNum(sentence[j]) ||
                                sentence[j] == '\'' || sentence[j] == '’' || sentence[j] == '-' ||
                                (sentence[j] == '.' && sentence.getOrNull(j + 1)?.let(::isAsciiAlphaNum) == true))
                        ) {
                            j++
                        }
                        break
                    }
                    j++
                }
                raw.add(MutableRaw(i, j, sentence.substring(i, j)))
                i = j
                continue
            } else {
                raw.add(MutableRaw(i, i + 1, ch.toString()))
            }
            i++
        }

        return raw.filter { it.text.isNotBlank() }.map { r ->
            val trimmed = r.text.trim()
            val lastChar = trimmed.lastOrNull()
            val firstChar = trimmed.firstOrNull()
            val lowerClean = stripEdgePunctLower(trimmed)
            EnToken(
                start = r.start,
                end = r.end,
                text = r.text,
                trimmed = trimmed,
                lowerClean = lowerClean,
                wordCount = if (lowerClean.isNotEmpty()) 1 else 0,
                visualWidth = computeEnglishVisualWidth(r.text),
                endsWithStrongBreak = (lastChar != null && lastChar in STRONG_BREAK_CHARS) ||
                    trimmed.endsWith("--") || trimmed.endsWith("—"),
                endsWithCommaBreak = lastChar != null && lastChar in COMMA_BREAK_CHARS,
                endsWithPunct = lastChar != null && lastChar in CLOSING_PUNCT,
                startsWithClosingPunct = (firstChar != null && firstChar in CLOSING_PUNCT) ||
                    SenseGroupEngine.isCitationChunk(trimmed),
                endsWithOpeningPunct = lastChar != null && lastChar in OPENING_PUNCT,
                isCitation = SenseGroupEngine.isCitationChunk(trimmed)
            )
        }
    }

    private fun scoreEnglishBoundary(
        tokens: List<EnToken>,
        breakIdx: Int,
        leftWords: Int,
        preset: EnglishRhythmPreset
    ): Double {
        val prev = tokens[breakIdx - 1]
        val cur = tokens[breakIdx]
        if (cur.startsWithClosingPunct || cur.isCitation || prev.endsWithOpeningPunct) {
            return -10000.0
        }
        var score = 0.0
        if (prev.endsWithStrongBreak) {
            score += 180.0
        } else if (prev.endsWithCommaBreak) {
            score += if (leftWords >= 2) 140.0 else 40.0
        }

        if (!prev.endsWithPunct && prev.lowerClean in EN_DETERMINERS) score -= 140.0
        if (!prev.endsWithPunct && prev.lowerClean in EN_AUXILIARIES) score -= 115.0
        if (!prev.endsWithPunct && prev.lowerClean == "of") score -= 80.0

        when {
            cur.lowerClean in EN_SUBORDINATE_OPENERS -> score += if (leftWords >= 2) 85.0 else 25.0
            cur.lowerClean in EN_COORDINATING_CONJ -> score += if (leftWords >= 2) 75.0 else 20.0
            cur.lowerClean in EN_PREP_OPENERS -> {
                val nextTok = tokens.getOrNull(breakIdx + 1)
                if (nextTok != null && nextTok.lowerClean in EN_TINY_PRONOUNS) {
                    score -= 35.0
                } else if (leftWords >= 2) {
                    score += 55.0
                }
            }
            cur.lowerClean == "to" -> {
                val nextTok = tokens.getOrNull(breakIdx + 1)
                if (nextTok != null && nextTok.lowerClean in EN_TINY_PRONOUNS) {
                    score -= 40.0
                } else if (leftWords >= max(2, preset.minWords - 1)) {
                    score += 42.0
                } else {
                    score -= 25.0
                }
            }
        }
        return score
    }

    fun segmentEnglishVstfDP(
        sentence: String,
        rhythm: ReadFlowCascadeRhythm = ReadFlowCascadeRhythm.BALANCED,
        viewportChars: Double? = null
    ): List<SenseGroupChunk> {
        if (sentence.isBlank()) return emptyList()
        val preset = ENGLISH_RHYTHM_PRESETS[rhythm] ?: ENGLISH_RHYTHM_PRESETS.getValue(ReadFlowCascadeRhythm.BALANCED)
        val tokens = tokenizeEnglishWords(sentence)
        val n = tokens.size
        if (n <= 1) {
            return listOf(SenseGroupChunk(0, sentence.length, sentence, 0))
        }

        val prefixWords = IntArray(n + 1)
        val prefixWidth = DoubleArray(n + 1)
        for (i in 0 until n) {
            prefixWords[i + 1] = prefixWords[i] + tokens[i].wordCount
            prefixWidth[i + 1] = prefixWidth[i] + tokens[i].visualWidth
        }

        val totalWords = prefixWords[n]
        val totalWidth = prefixWidth[n]
        val safeViewport = if (viewportChars != null && viewportChars >= 8.0) viewportChars else Double.POSITIVE_INFINITY
        val baseWidthCap = if (safeViewport.isFinite()) max(10.0, safeViewport - 0.8) else Double.POSITIVE_INFINITY
        val indentedWidthCap = if (safeViewport.isFinite()) max(9.5, safeViewport - 2.1 - 0.8) else Double.POSITIVE_INFINITY

        if (totalWords <= preset.maxWords && totalWidth <= baseWidthCap) {
            return listOf(SenseGroupChunk(0, sentence.length, sentence, 0))
        }

        val idealWords = (preset.minWords + preset.maxWords) / 2.0
        val inf = 1e12
        val dp = DoubleArray(n + 1) { inf }
        val prevChoice = IntArray(n + 1) { -1 }
        val segWords = IntArray(n + 1)
        dp[0] = 0.0

        for (j in 1..n) {
            for (i in j - 1 downTo 0) {
                if (dp[i] >= inf) continue
                val words = prefixWords[j] - prefixWords[i]
                val width = prefixWidth[j] - prefixWidth[i]
                val isSingle = j == i + 1
                val widthCap = if (i == 0) baseWidthCap else indentedWidthCap

                if (j < n && (words > preset.hardMaxWords || width > widthCap) && !isSingle) {
                    break
                }
                val startBonus = if (i == 0) 0.0 else scoreEnglishBoundary(tokens, i, segWords[i], preset)
                if (startBonus <= -5000.0 && !isSingle) {
                    continue
                }

                val isLast = j == n
                var cost = 0.0
                if (width > widthCap) {
                    cost += 650.0 + (width - widthCap).pow(2) * 35.0
                }
                if (words > preset.hardMaxWords) {
                    cost += 400.0 + (words - preset.hardMaxWords).toDouble().pow(2) * 40.0
                } else if (words > preset.maxWords) {
                    cost += (words - preset.maxWords).toDouble().pow(2) * 18.0
                } else if (words < preset.minWords) {
                    if (isLast) {
                        cost += (preset.minWords - words).toDouble().pow(2) * 2.5
                        if (words <= 1 && totalWords >= preset.minWords + 1) {
                            cost += 260.0
                        } else if (words == 2 && totalWords >= preset.maxWords + 2) {
                            cost += 55.0
                        }
                    } else {
                        cost += (preset.minWords - words).toDouble().pow(2) * 14.0
                        if (words <= 1) cost += 220.0
                    }
                } else {
                    cost += (words - idealWords).pow(2) * 2.2
                }

                val endBreakBonus = if (j < n) -scoreEnglishBoundary(tokens, j, words, preset) else 0.0
                val candidateCost = dp[i] + cost + endBreakBonus - (if (i > 0) startBonus * 0.28 else 0.0)
                if (candidateCost < dp[j]) {
                    dp[j] = candidateCost
                    prevChoice[j] = i
                    segWords[j] = words
                }
            }
        }

        if (prevChoice[n] == -1) {
            return listOf(SenseGroupChunk(0, sentence.length, sentence, 0))
        }

        val ranges = mutableListOf<Pair<Int, Int>>()
        var cur = n
        while (cur > 0) {
            val start = prevChoice[cur]
            ranges.add(start to cur)
            cur = start
        }
        ranges.reverse()

        val chunks = mutableListOf<SenseGroupChunk>()
        var curIndent = 0
        for (idx in ranges.indices) {
            val (tokStart, tokEnd) = ranges[idx]
            val firstTok = tokens[tokStart]
            if (idx == 0) {
                curIndent = 0
            } else {
                val prevLast = tokens[ranges[idx - 1].second - 1]
                val headLower = firstTok.lowerClean
                curIndent = when {
                    prevLast.endsWithStrongBreak ||
                        headLower == "but" || headLower == "yet" || headLower == "however" ||
                        headLower == "therefore" || headLower == "meanwhile" || headLower == "instead" -> 0
                    headLower in EN_COORDINATING_CONJ && prevLast.endsWithCommaBreak -> 0
                    headLower in EN_SUBORDINATE_OPENERS || headLower in EN_PREP_OPENERS ->
                        min(2, max(1, curIndent + 1))
                    prevLast.endsWithCommaBreak && curIndent == 2 -> 1
                    else -> min(2, curIndent + 1)
                }
            }

            // Contiguous offsets [0..sentence.length] so leading/trailing whitespace is preserved
            val sliceStart = if (idx == 0) 0 else chunks.last().end
            val sliceEnd = if (idx == ranges.lastIndex) sentence.length else tokens[tokEnd - 1].end
            if (sliceEnd > sliceStart) {
                chunks.add(
                    SenseGroupChunk(
                        start = sliceStart,
                        end = sliceEnd,
                        text = sentence.substring(sliceStart, sliceEnd),
                        indentLevel = curIndent
                    )
                )
            }
        }

        if (chunks.isEmpty()) {
            return listOf(SenseGroupChunk(0, sentence.length, sentence, 0))
        }
        chunks[0].indentLevel = 0
        return chunks
    }
}
