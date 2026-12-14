package com.huangder.lumibooks.ui.reader.reflow

import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.text.style.LeadingMarginSpan
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.domain.model.ReaderWritingMode
import com.huangder.lumibooks.util.parser.EpubParser
import kotlin.math.roundToInt

/**
 * Applies ReadFlow Sentence-per-line or Sense-Group Cascade reflow cleanly onto
 * native Android Spanned / CharSequence chapter text without altering existing inline spans.
 */
object ReadFlowReflowFormatter {

    fun estimateViewportChars(
        contentWidthPx: Int?,
        textSizePx: Float
    ): Double? {
        if (contentWidthPx == null || contentWidthPx <= 0 || textSizePx <= 0f) return null
        return (contentWidthPx.toDouble() / textSizePx.toDouble()).coerceAtLeast(8.0)
    }

    fun format(
        text: CharSequence,
        settings: ReadFlowReflowSettings,
        textSizePx: Float,
        viewportChars: Double? = null,
        writingMode: ReaderWritingMode = ReaderWritingMode.HORIZONTAL,
        titleParagraphEnd: Int = 0
    ): CharSequence {
        if (!settings.isActive || writingMode.isVertical || text.isEmpty() || textSizePx <= 0f) {
            return text
        }

        val result = SpannableStringBuilder(text)

        // Strip previous first-line / reflow leading margins so cascade indentation does not fight them.
        result.getSpans(0, result.length, LeadingMarginSpan.Standard::class.java)
            .forEach(result::removeSpan)
        result.getSpans(0, result.length, ReadFlowIndentSpan::class.java)
            .forEach(result::removeSpan)
        result.getSpans(0, result.length, ReadFlowParaMarkerSpan::class.java)
            .forEach(result::removeSpan)

        // Collect \n-delimited paragraphs while preserving ParagraphLineHeightSpan spacer lines.
        data class ParaRange(val start: Int, val end: Int)
        val paragraphs = mutableListOf<ParaRange>()
        var paraStart = 0
        for (i in 0..result.length) {
            if (i == result.length || result[i] == '\n') {
                if (i > paraStart && paraStart >= titleParagraphEnd) {
                    val isSpacer = result.getSpans(
                        paraStart,
                        i,
                        EpubParser.ParagraphLineHeightSpan::class.java
                    ).isNotEmpty()
                    val hasImage = result.getSpans(paraStart, i, ImageSpan::class.java).isNotEmpty()
                    if (!isSpacer && !hasImage && result.subSequence(paraStart, i).isNotBlank()) {
                        paragraphs.add(ParaRange(paraStart, i))
                    }
                }
                paraStart = i + 1
            }
        }

        if (paragraphs.isEmpty()) return result

        val markerMarginPx = when (settings.paraMarkerStyle) {
            ReadFlowParaMarkerStyle.BAR, ReadFlowParaMarkerStyle.DOT -> (textSizePx * 0.72f).roundToInt()
            ReadFlowParaMarkerStyle.DIVIDER, ReadFlowParaMarkerStyle.NONE -> 0
        }
        val indent1Px = (textSizePx * 1.25f).roundToInt()
        val indent2Px = (textSizePx * 2.35f).roundToInt()
        val sentenceGapPx = (textSizePx * 0.50f).roundToInt().coerceAtLeast(4)

        data class ReflowPiece(
            val localStart: Int,
            val localEnd: Int,
            val indentLevel: Int,
            val sentenceStartBefore: Boolean,
            val chunkBreakBefore: Boolean
        )

        // Process paragraphs in reverse so mutations never shift earlier paragraph offsets.
        for (para in paragraphs.asReversed()) {
            val paraPlain = result.subSequence(para.start, para.end).toString()
            val sentences = SenseGroupEngine.splitSentencesBilingual(paraPlain)
            if (sentences.isEmpty()) continue

            val pieces = mutableListOf<ReflowPiece>()
            for ((sIdx, sSpan) in sentences.withIndex()) {
                val sentenceBreakBefore = sIdx > 0
                if (settings.mode == ReadFlowReflowMode.SENTENCE) {
                    pieces.add(
                        ReflowPiece(
                            localStart = sSpan.start,
                            localEnd = sSpan.end,
                            indentLevel = 0,
                            sentenceStartBefore = sentenceBreakBefore,
                            chunkBreakBefore = false
                        )
                    )
                } else {
                    val chunks = SenseGroupEngine.segmentSenseGroupsDP(
                        sentence = sSpan.text,
                        rhythm = settings.rhythm,
                        viewportChars = viewportChars
                    )
                    if (chunks.isEmpty()) {
                        pieces.add(
                            ReflowPiece(
                                localStart = sSpan.start,
                                localEnd = sSpan.end,
                                indentLevel = 0,
                                sentenceStartBefore = sentenceBreakBefore,
                                chunkBreakBefore = false
                            )
                        )
                    } else {
                        for ((cIdx, chunk) in chunks.withIndex()) {
                            val absChunkStart = sSpan.start + chunk.start
                            val absChunkEnd = sSpan.start + chunk.end
                            val indent = if (settings.cascadeIndent) chunk.indentLevel else 0
                            pieces.add(
                                ReflowPiece(
                                    localStart = absChunkStart,
                                    localEnd = absChunkEnd,
                                    indentLevel = indent,
                                    sentenceStartBefore = sentenceBreakBefore && cIdx == 0,
                                    chunkBreakBefore = cIdx > 0
                                )
                            )
                        }
                    }
                }
            }

            if (pieces.isEmpty()) continue

            // Trim leading horizontal spaces on each break piece and insert \n / \n\n in reverse.
            val finalBounds = ArrayList<Pair<Int, Int>>(pieces.size)
            val trimAdjustments = IntArray(pieces.size)
            for (k in pieces.indices) {
                val p = pieces[k]
                var s = p.localStart
                if (k > 0) {
                    while (s < p.localEnd && isHorizontalSpace(paraPlain[s])) s++
                }
                trimAdjustments[k] = s - p.localStart
            }

            // Track length delta per piece for reverse mutation
            val breakInsertPositions = IntArray(pieces.size)
            val breakStrings = arrayOfNulls<String>(pieces.size)
            var totalInserted = 0
            for (k in pieces.indices) {
                val trimLead = trimAdjustments[k]
                val posInOrigPara = pieces[k].localStart
                if (k > 0) {
                    val sep = if (pieces[k].sentenceStartBefore) "\n\n" else "\n"
                    breakInsertPositions[k] = para.start + posInOrigPara
                    breakStrings[k] = sep
                    // Apply later in reverse loop
                }
            }

            // Build start/end span bounds sequentially in final coordinates, applying breaks in reverse
            var deltaBefore = 0
            for (k in pieces.indices) {
                val p = pieces[k]
                val trimLead = trimAdjustments[k]
                val sepLen = breakStrings[k]?.length ?: 0
                if (k > 0) {
                    deltaBefore += sepLen - trimLead
                }
                val startInFinal = para.start + p.localStart + trimLead + deltaBefore
                val endInFinal = para.start + p.localEnd + deltaBefore
                finalBounds.add(startInFinal to endInFinal)
            }

            // Execute reverse mutations inside this paragraph so inline spans shift cleanly
            for (k in pieces.lastIndex downTo 1) {
                val p = pieces[k]
                val trimLead = trimAdjustments[k]
                val sep = breakStrings[k] ?: continue
                val replaceStart = para.start + p.localStart
                val replaceEnd = replaceStart + trimLead
                result.replace(replaceStart, replaceEnd, sep)
                if (p.sentenceStartBefore && sep == "\n\n") {
                    result.setSpan(
                        EpubParser.ParagraphLineHeightSpan(sentenceGapPx),
                        replaceStart + 1,
                        replaceStart + 2,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            val totalDelta = deltaBefore
            val newParaEnd = (para.end + totalDelta).coerceIn(para.start, result.length)
            if (settings.paraMarkerStyle != ReadFlowParaMarkerStyle.NONE && newParaEnd > para.start) {
                result.setSpan(
                    ReadFlowParaMarkerSpan(
                        style = settings.paraMarkerStyle,
                        leadingMarginPx = markerMarginPx,
                        textSizePx = textSizePx,
                        drawGlyph = true
                    ),
                    para.start,
                    newParaEnd,
                    Spannable.SPAN_INCLUSIVE_INCLUSIVE
                )
            }

            if (settings.mode == ReadFlowReflowMode.CASCADE && settings.cascadeIndent) {
                for (k in pieces.indices) {
                    val indentLevel = pieces[k].indentLevel
                    if (indentLevel <= 0) continue
                    val indentPx = if (indentLevel == 1) indent1Px else indent2Px
                    val (s, e) = finalBounds[k]
                    val safeS = s.coerceIn(para.start, newParaEnd)
                    val safeE = e.coerceIn(safeS, newParaEnd)
                    if (safeE > safeS) {
                        result.setSpan(
                            ReadFlowIndentSpan(indentPx),
                            safeS,
                            safeE,
                            Spannable.SPAN_INCLUSIVE_INCLUSIVE
                        )
                    }
                }
            }
        }

        return result
    }

    private fun isHorizontalSpace(ch: Char): Boolean =
        ch == ' ' || ch == '\t' || ch == '\u00A0' || ch == '\u3000'
}
