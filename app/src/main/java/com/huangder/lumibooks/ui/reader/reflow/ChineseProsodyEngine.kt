package com.huangder.lumibooks.ui.reader.reflow

import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

enum class CascadeSplitStrategy {
    SYNTAX,
    PUNCTUATION
}

data class BreathLine(
    val text: String,
    val start: Int,
    val end: Int,
    val level: Int
)

/**
 * Chinese Semantic Breath Cascade Engine (1:1 Kotlin port of ReadFlow ChineseProsodyEngine).
 */
object ChineseProsodyEngine {

    private val CHINESE_RHYTHM_CAPS = mapOf(
        ReadFlowCascadeRhythm.BALANCED to 19,
        ReadFlowCascadeRhythm.RELAXED to 23,
        ReadFlowCascadeRhythm.WIDE to 28,
        ReadFlowCascadeRhythm.EXPANSIVE to 35
    )

    private val INVISIBLE_CHARS_RE = Regex("""[\u200B-\u200F\u2028-\u202F\u2060-\u206F\uFEFF\u00AD\u034F]""")
    private fun isInvisibleChar(ch: Char): Boolean {
        val c = ch.code
        return (c in 0x200B..0x200F) ||
            (c in 0x2028..0x202F) ||
            (c in 0x2060..0x206F) ||
            c == 0xFEFF || c == 0x00AD || c == 0x034F
    }

    private val CLOSING_PUNCT_RE =
        Regex("""^(?:[”’"'』」》】）\])。！？!?；;：:，,、…—]+|\[\d{1,3}]|【\d{1,3}】|[①-⑳㉑-㉟])""")
    private val TRAILING_PUNCT_ONLY_RE =
        Regex("""^(?:[”’"'』」》】）\])。！？!?；;：:，,、…—\s]|\[\d{1,3}]|【\d{1,3}】|[①-⑳㉑-㉟])+$""")
    private val SINGLE_CJK_RE = Regex("""^[\u4e00-\u9fff]$""")
    private val ALL_CJK_RE = Regex("""^[\u4e00-\u9fff]+$""")
    private val YEAR_PAREN_RE = Regex("""^[（(]\d{2,4}[)）]$""")
    private val MONTH_DAY_RE = Regex("""^(?:[一二三四五六七八九十正腊冬春夏秋初]+[月日]?|\d+月)$""")
    private val NUM_PREFIX_RE = Regex("""^(?:[0-9]+(?:\.[0-9]+)?|[一二三四五六七八九十百千万亿两几每第]+)$""")
    private val NUM_UNIT_RE =
        Regex("""^(?:年|月|日|天|岁|次|个|条|件|位|名|人|回|章|节|卷|本|页|层|步|分|秒|元|两|里|丈|尺|寸|斤|世纪|年代|元年|余|多)$""")

    private val PIVOT_BEFORE = setOf(
        "是", "就是", "正是", "不是", "也是", "却是", "便是", "还是", "都是", "乃是",
        "把", "被", "将", "向", "从", "对", "对于", "给", "为", "为了", "由于", "关于", "按照", "通过",
        "在", "于", "与", "同", "跟", "而", "而且", "并", "并且", "却", "就", "才", "便",
        "也", "都", "还", "又", "再", "甚至", "或者",
        "但", "但是", "不过", "然而", "可是", "只是",
        "所以", "因此", "于是", "因为", "如果", "只要", "虽然", "即使", "无论", "尽管",
        "可以", "能够", "应该", "必须", "需要",
        "已经", "正在", "终于", "立刻", "突然", "逐渐", "开始", "继续", "准备", "决定",
        "试图", "企图", "正式", "连忙", "赶紧",
        "觉得", "认为", "希望", "发现", "知道", "以为", "相信", "明白", "记得",
        "看到", "听到", "感到", "问道", "说道", "告诉",
        "那些", "这些", "那个", "这个", "这样", "那样", "所有", "一切"
    )

    private val PIVOT_AFTER = setOf("的", "地", "得", "了", "着", "过", "时", "后", "中", "里")

    private val CLAUSE_RESET_RE = Regex(
        """^(?:但是|可是|然而|不过|但|却|所以|因此|于是|因而|其实|事实上|而且|并且|此外|另外|同时|因为|由于|如果|假如|要是|只要|虽然|尽管|即使|哪怕|我觉得|我认为|我希望|我以为|我想|他说|她说|换句话说|也就是说|总之|归根结底)"""
    )

    private val WORD_FALLBACK_RE =
        Regex("""[A-Za-z0-9]+(?:[.'-][A-Za-z0-9]+)*|[\u4e00-\u9fff]+|[^\u4e00-\u9fffA-Za-z0-9]""")

    private data class WordSegment(
        var text: String,
        var start: Int,
        var end: Int,
        var atomic: Boolean = false
    )

    private data class MutableSeg(var start: Int, var end: Int)
    private data class SyntaxPart(val start: Int, val end: Int, val isSubSplit: Boolean)

    fun stripInvisibleChars(str: String): String = INVISIBLE_CHARS_RE.replace(str, "")

    private fun segmentWords(clause: String): List<WordSegment> {
        val icu = runCatching {
            android.icu.text.BreakIterator.getWordInstance(Locale.SIMPLIFIED_CHINESE)
        }.getOrNull()
        if (icu != null) {
            val out = mutableListOf<WordSegment>()
            icu.setText(clause)
            var start = icu.first()
            var end = icu.next()
            while (end != android.icu.text.BreakIterator.DONE) {
                if (end > start) {
                    out.add(WordSegment(clause.substring(start, end), start, end))
                }
                start = end
                end = icu.next()
            }
            if (out.isNotEmpty()) return out
        }

        val jvm = runCatching { BreakIterator.getWordInstance(Locale.SIMPLIFIED_CHINESE) }.getOrNull()
        if (jvm != null) {
            val out = mutableListOf<WordSegment>()
            jvm.setText(clause)
            var start = jvm.first()
            var end = jvm.next()
            while (end != BreakIterator.DONE) {
                if (end > start) {
                    out.add(WordSegment(clause.substring(start, end), start, end))
                }
                start = end
                end = jvm.next()
            }
            if (out.isNotEmpty()) return out
        }

        return WORD_FALLBACK_RE.findAll(clause).map { m ->
            WordSegment(m.value, m.range.first, m.range.last + 1)
        }.toList()
    }

    private fun glueAtomicTokens(rawWords: List<WordSegment>): List<WordSegment> {
        if (rawWords.size <= 1) return rawWords

        val closeMap = mapOf(
            "（" to "）",
            "(" to ")",
            "《" to "》",
            "【" to "】",
            "“" to "”",
            "『" to "』",
            "「" to "」"
        )

        // Pass 1: brackets, book titles, and short quotes
        val bracketGlued = mutableListOf<WordSegment>()
        var i = 0
        while (i < rawWords.size) {
            val cur = rawWords[i]
            val ch = cur.text
            val expectedClose = closeMap[ch]
            if (expectedClose != null) {
                var j = i + 1
                var accText = cur.text
                var foundClose = false
                val isQuote = ch == "“" || ch == "『" || ch == "「"
                while (j < rawWords.size) {
                    accText += rawWords[j].text
                    if (rawWords[j].text.contains(expectedClose)) {
                        foundClose = true
                        break
                    }
                    if (isQuote && accText.length > 14) break
                    j++
                }
                if (foundClose && (!isQuote || accText.length <= 14)) {
                    bracketGlued.add(
                        WordSegment(
                            text = accText,
                            start = cur.start,
                            end = rawWords[j].end,
                            atomic = true
                        )
                    )
                    i = j + 1
                    continue
                }
            }
            bracketGlued.add(cur.copy())
            i++
        }

        // Pass 2: year parentheses + numeral-unit gluing
        val numGlued = mutableListOf<WordSegment>()
        for (tok in bracketGlued) {
            val prev = numGlued.lastOrNull()
            if (prev != null) {
                if (YEAR_PAREN_RE.matches(tok.text)) {
                    prev.text += tok.text
                    prev.end = tok.end
                    prev.atomic = true
                    continue
                }
                if ((prev.text.endsWith(")") || prev.text.endsWith("）")) &&
                    MONTH_DAY_RE.matches(tok.text)
                ) {
                    prev.text += tok.text
                    prev.end = tok.end
                    prev.atomic = true
                    continue
                }
                if (NUM_PREFIX_RE.matches(prev.text) && NUM_UNIT_RE.matches(tok.text)) {
                    prev.text += tok.text
                    prev.end = tok.end
                    prev.atomic = true
                    continue
                }
            }
            numGlued.add(tok.copy())
        }

        // Pass 3: glue consecutive non-pivot single CJK characters
        val out = mutableListOf<WordSegment>()
        fun isSingleSolid(s: String): Boolean =
            SINGLE_CJK_RE.matches(s) && s !in PIVOT_BEFORE && s !in PIVOT_AFTER

        for (tok in numGlued) {
            val prev = out.lastOrNull()
            if (prev != null &&
                !prev.atomic &&
                !tok.atomic &&
                isSingleSolid(tok.text) &&
                (isSingleSolid(prev.text) ||
                    (prev.text.length <= 3 &&
                        ALL_CJK_RE.matches(prev.text) &&
                        prev.text !in PIVOT_BEFORE &&
                        prev.text !in PIVOT_AFTER))
            ) {
                prev.text += tok.text
                prev.end = tok.end
                continue
            }
            out.add(tok.copy())
        }

        return out
    }

    internal fun visualLength(s: String): Double {
        var len = 0.0
        for (ch in s) {
            val code = ch.code
            len += when {
                code in 0x4e00..0x9fff || code in 0x3000..0x303f || code in 0xff00..0xffef -> 1.0
                ch.isWhitespace() -> 0.35
                else -> 0.55
            }
        }
        return len
    }

    private fun splitByClausePunctuation(text: String, maxVisualLen: Int): List<MutableSeg> {
        val raw = mutableListOf<MutableSeg>()
        var segStart = 0
        var quoteDepth = 0
        var parenDepth = 0
        var quoteStartIdx = -1

        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '“' || ch == '『' || ch == '「') {
                if (quoteDepth == 0) quoteStartIdx = i
                quoteDepth++
                i++
                continue
            }
            if (ch == '”' || ch == '』' || ch == '」') {
                quoteDepth = maxOf(0, quoteDepth - 1)
                if (quoteDepth == 0) quoteStartIdx = -1
                i++
                continue
            }
            if (ch == '（' || ch == '(' || ch == '《' || ch == '【') {
                parenDepth++
                i++
                continue
            }
            if (ch == '）' || ch == ')' || ch == '》' || ch == '】') {
                parenDepth = maxOf(0, parenDepth - 1)
                i++
                continue
            }
            if (parenDepth > 0) {
                i++
                continue
            }
            val insideShortQuote = quoteDepth > 0 && quoteStartIdx != -1 && i - quoteStartIdx < 12
            if (insideShortQuote) {
                i++
                continue
            }

            var breakEnd = -1
            if (ch == '，' || ch == '；' || ch == '：') {
                if (ch == '：' && i + 1 < text.length && text[i + 1] in "“『「\"'") {
                    val prefixLen = visualLength(text.substring(segStart, i + 1))
                    if (prefixLen >= 8.0) {
                        breakEnd = i + 1
                    }
                } else {
                    breakEnd = i + 1
                }
            } else if ((ch == '—' && i + 1 < text.length && text[i + 1] == '—') ||
                (ch == '…' && i + 1 < text.length && text[i + 1] == '…')
            ) {
                var j = i + 2
                while (j < text.length && text[j] == ch) j++
                breakEnd = j
                i = j - 1
            }

            if (breakEnd != -1) {
                while (breakEnd < text.length && text[breakEnd] in "”’\"'』」》】）])") {
                    breakEnd++
                }
                if (breakEnd > segStart) {
                    raw.add(MutableSeg(segStart, breakEnd))
                    segStart = breakEnd
                    i = breakEnd - 1
                }
            }
            i++
        }

        if (segStart < text.length) {
            raw.add(MutableSeg(segStart, text.length))
        }
        if (raw.size <= 1) return raw

        val cleaned = mutableListOf<MutableSeg>()
        for (item in raw) {
            val piece = text.substring(item.start, item.end)
            if (cleaned.isNotEmpty() && TRAILING_PUNCT_ONLY_RE.matches(piece)) {
                cleaned.last().end = item.end
            } else {
                cleaned.add(item.copy())
            }
        }

        val mergedForward = mutableListOf<MutableSeg>()
        var idx = 0
        while (idx < cleaned.size) {
            val cur = cleaned[idx]
            val curStr = text.substring(cur.start, cur.end)
            val vLen = visualLength(curStr)
            val isShortLeadIn = vLen <= 4.8 && idx < cleaned.size - 1 &&
                !curStr.endsWith('；') && !curStr.endsWith('：')
            if (isShortLeadIn) {
                cleaned[idx + 1] = MutableSeg(cur.start, cleaned[idx + 1].end)
                idx++
                continue
            }
            mergedForward.add(cur)
            idx++
        }

        val mergeLimit = min(14.5, maxVisualLen - 2.0)
        val balanced = mutableListOf<MutableSeg>()
        for (seg in mergedForward) {
            if (balanced.isEmpty()) {
                balanced.add(seg.copy())
                continue
            }
            val prev = balanced.last()
            val prevText = text.substring(prev.start, prev.end)
            val curText = text.substring(seg.start, seg.end)
            val combinedLen = visualLength(prevText) + visualLength(curText)
            val prevEndsHard = prevText.lastOrNull()?.let { it == '；' || it == '：' || it == '—' || it == '…' } == true
            val curStartsReset = CLAUSE_RESET_RE.containsMatchIn(curText)

            if (!prevEndsHard &&
                !curStartsReset &&
                (combinedLen <= mergeLimit || (visualLength(curText) <= 4.2 && combinedLen <= maxVisualLen))
            ) {
                prev.end = seg.end
            } else {
                balanced.add(seg.copy())
            }
        }
        return balanced
    }

    private fun splitLongClauseBySyntax(
        fullText: String,
        start: Int,
        end: Int,
        maxVisualLen: Int = 19
    ): List<SyntaxPart> {
        val clause = fullText.substring(start, end)
        val totalVLen = visualLength(clause)
        if (totalVLen <= maxVisualLen) {
            return listOf(SyntaxPart(start, end, false))
        }

        val words = glueAtomicTokens(segmentWords(clause))
        if (words.size <= 2) {
            return listOf(SyntaxPart(start, end, false))
        }

        val idealMid = totalVLen / 2.0
        var bestWordIdx = -1
        var bestScore = Double.NEGATIVE_INFINITY
        var leftVLen = 0.0
        var quoteDepth = 0
        var parenDepth = 0

        for (i in 0 until words.size - 1) {
            val w = words[i]
            for (ch in w.text) {
                when (ch) {
                    '“', '『', '「' -> quoteDepth++
                    '”', '』', '」' -> quoteDepth = maxOf(0, quoteDepth - 1)
                    '（', '(', '《', '【' -> parenDepth++
                    '）', ')', '》', '】' -> parenDepth = maxOf(0, parenDepth - 1)
                }
            }
            leftVLen += visualLength(w.text)
            val rightVLen = totalVLen - leftVLen
            val nextW = words[i + 1]

            if (parenDepth > 0 || quoteDepth > 0) continue
            if (CLOSING_PUNCT_RE.containsMatchIn(nextW.text)) continue
            if (leftVLen < 5.0 || rightVLen < 5.0) continue
            if (w.text in PIVOT_BEFORE) continue
            if (nextW.text in PIVOT_AFTER) continue

            var pivotBonus = 0.0
            if (nextW.text in PIVOT_BEFORE) {
                pivotBonus = 14.0
            } else if (w.text == "、") {
                pivotBonus = 11.0
            } else if (w.text in PIVOT_AFTER) {
                if (!SINGLE_CJK_RE.matches(nextW.text)) {
                    pivotBonus = 9.0
                }
            }
            if (pivotBonus == 0.0) continue

            var score = pivotBonus + (10.0 - abs(leftVLen - idealMid) * 0.85)
            if (leftVLen >= 6.0 && leftVLen <= maxVisualLen && rightVLen >= 6.0 && rightVLen <= maxVisualLen) {
                score += 3.0
            }
            if (score > bestScore) {
                bestScore = score
                bestWordIdx = i
            }
        }

        if (bestWordIdx == -1) {
            return listOf(SyntaxPart(start, end, false))
        }

        val splitOffset = start + words[bestWordIdx].end
        val leftParts = splitLongClauseBySyntax(fullText, start, splitOffset, maxVisualLen)
        val rightParts = splitLongClauseBySyntax(fullText, splitOffset, end, maxVisualLen).mapIndexed { idx, p ->
            if (idx == 0) p.copy(isSubSplit = true) else p
        }
        return leftParts + rightParts
    }

    fun splitSentenceIntoBreathLines(
        rawText: String,
        maxVisualLen: Int = 19,
        strategy: CascadeSplitStrategy = CascadeSplitStrategy.SYNTAX
    ): List<BreathLine> {
        val text = stripInvisibleChars(rawText)
        if (text.isEmpty()) return emptyList()

        val clampedMax = maxVisualLen.coerceIn(8, 35)
        val shortSentenceLimit = (clampedMax - 1.5).coerceIn(7.0, 30.0)
        if (visualLength(text) <= shortSentenceLimit) {
            return listOf(BreathLine(text, 0, text.length, 0))
        }

        val clauses = splitByClausePunctuation(text, clampedMax)
        val out = mutableListOf<BreathLine>()

        for (clause in clauses) {
            val subParts = if (strategy == CascadeSplitStrategy.PUNCTUATION) {
                listOf(SyntaxPart(clause.start, clause.end, false))
            } else {
                splitLongClauseBySyntax(text, clause.start, clause.end, clampedMax)
            }

            for ((sIdx, part) in subParts.withIndex()) {
                val partText = text.substring(part.start, part.end)
                if (partText.isEmpty()) continue
                val level = when {
                    out.isEmpty() -> 0
                    sIdx > 0 || part.isSubSplit -> if (out.last().level == 0) 1 else 2
                    CLAUSE_RESET_RE.containsMatchIn(partText) -> 1
                    else -> 1
                }
                out.add(BreathLine(partText, part.start, part.end, level))
            }
        }

        return if (out.isNotEmpty()) out else listOf(BreathLine(text, 0, text.length, 0))
    }

    fun alignBreathLinesToOriginalSpans(
        originalSentence: String,
        lines: List<BreathLine>
    ): List<SenseGroupChunk> {
        if (originalSentence.isEmpty()) return emptyList()
        if (lines.isEmpty()) {
            return listOf(SenseGroupChunk(0, originalSentence.length, originalSentence, 0))
        }

        val cleanToOrig = ArrayList<Int>(originalSentence.length)
        for (i in originalSentence.indices) {
            if (!isInvisibleChar(originalSentence[i])) {
                cleanToOrig.add(i)
            }
        }

        val chunks = mutableListOf<SenseGroupChunk>()
        var cursor = 0

        for (idx in lines.indices) {
            val line = lines[idx]
            val isLast = idx == lines.lastIndex
            val origEnd = if (isLast) {
                originalSentence.length
            } else {
                val nextCleanStart = lines[idx + 1].start
                if (nextCleanStart in cleanToOrig.indices) {
                    maxOf(cursor, cleanToOrig[nextCleanStart])
                } else {
                    originalSentence.length
                }
            }
            if (origEnd > cursor) {
                chunks.add(
                    SenseGroupChunk(
                        start = cursor,
                        end = origEnd,
                        text = originalSentence.substring(cursor, origEnd),
                        indentLevel = if (chunks.isEmpty()) 0 else line.level
                    )
                )
                cursor = origEnd
            }
        }

        if (cursor < originalSentence.length) {
            val last = chunks.lastOrNull()
            if (last != null) {
                chunks[chunks.lastIndex] = last.copy(
                    end = originalSentence.length,
                    text = originalSentence.substring(last.start, originalSentence.length)
                )
            } else {
                chunks.add(SenseGroupChunk(0, originalSentence.length, originalSentence, 0))
            }
        }

        if (chunks.isNotEmpty()) {
            chunks[0].indentLevel = 0
        }
        return chunks
    }

    fun segmentChineseProsodyDP(
        sentence: String,
        rhythm: ReadFlowCascadeRhythm = ReadFlowCascadeRhythm.BALANCED,
        viewportChars: Double? = null
    ): List<SenseGroupChunk> {
        if (sentence.isBlank()) return emptyList()
        val tierCap = CHINESE_RHYTHM_CAPS[rhythm] ?: 19
        val maxVisualLen = if (viewportChars != null && viewportChars.isFinite() && viewportChars >= 8.0) {
            min(tierCap, floor((viewportChars - 2.35) / 1.04).toInt()).coerceAtLeast(8)
        } else {
            tierCap
        }
        val breathLines = splitSentenceIntoBreathLines(
            rawText = sentence,
            maxVisualLen = maxVisualLen,
            strategy = CascadeSplitStrategy.SYNTAX
        )
        return alignBreathLinesToOriginalSpans(sentence, breathLines)
    }
}
