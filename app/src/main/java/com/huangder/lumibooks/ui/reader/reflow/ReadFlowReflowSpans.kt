package com.huangder.lumibooks.ui.reader.reflow

import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.style.LeadingMarginSpan
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle

/**
 * Pure Canvas indentation span for Cascade sense-group chunks.
 * Never inserts whitespace into chapter text so selection, search, and copy remain pristine.
 */
internal class ReadFlowIndentSpan(
    val indentPx: Int
) : LeadingMarginSpan {

    override fun getLeadingMargin(first: Boolean): Int = indentPx

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout
    ) = Unit
}

/**
 * Paragraph origin marker span (`bar`, `dot`, or `divider`) paired with optional left gutter margin.
 * Drawn directly by [com.huangder.lumibooks.ui.reader.engine.ReaderTextPainter] on the first line
 * of an original paragraph.
 */
internal class ReadFlowParaMarkerSpan(
    val style: ReadFlowParaMarkerStyle,
    val leadingMarginPx: Int,
    val textSizePx: Float,
    val drawGlyph: Boolean = true
) : LeadingMarginSpan {

    fun withoutGlyph(): ReadFlowParaMarkerSpan =
        if (!drawGlyph) this else ReadFlowParaMarkerSpan(style, leadingMarginPx, textSizePx, drawGlyph = false)

    override fun getLeadingMargin(first: Boolean): Int = leadingMarginPx

    override fun drawLeadingMargin(
        c: Canvas,
        p: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout
    ) = Unit

    fun drawMarker(
        canvas: Canvas,
        basePaint: Paint,
        lineTop: Int,
        lineBaseline: Int,
        lineBottom: Int
    ) {
        if (!drawGlyph || style == ReadFlowParaMarkerStyle.NONE) return
        val baseColor = basePaint.color
        val prevColor = basePaint.color
        val prevStyle = basePaint.style
        val prevStrokeWidth = basePaint.strokeWidth
        try {
            val baseAlpha = android.graphics.Color.alpha(baseColor)
            val scaledAlpha = { factor: Float ->
                (baseAlpha * factor).toInt().coerceIn(24, 255)
            }
            basePaint.style = Paint.Style.FILL
            when (style) {
                ReadFlowParaMarkerStyle.BAR -> {
                    val left = textSizePx * 0.14f
                    val width = (textSizePx * 0.11f).coerceAtLeast(2f)
                    val topY = (lineBaseline - textSizePx * 0.78f).coerceAtLeast(lineTop.toFloat())
                    val bottomY = (lineBaseline + textSizePx * 0.14f).coerceAtMost(lineBottom.toFloat())
                    basePaint.color = android.graphics.Color.argb(
                        scaledAlpha(0.38f),
                        android.graphics.Color.red(baseColor),
                        android.graphics.Color.green(baseColor),
                        android.graphics.Color.blue(baseColor)
                    )
                    canvas.drawRoundRect(
                        left,
                        topY,
                        left + width,
                        bottomY,
                        width / 2f,
                        width / 2f,
                        basePaint
                    )
                }

                ReadFlowParaMarkerStyle.DOT -> {
                    val cx = textSizePx * 0.28f
                    val cy = lineBaseline - textSizePx * 0.32f
                    val radius = (textSizePx * 0.12f).coerceAtLeast(2f)
                    basePaint.color = android.graphics.Color.argb(
                        scaledAlpha(0.45f),
                        android.graphics.Color.red(baseColor),
                        android.graphics.Color.green(baseColor),
                        android.graphics.Color.blue(baseColor)
                    )
                    canvas.drawCircle(cx, cy, radius, basePaint)
                }

                ReadFlowParaMarkerStyle.DIVIDER -> {
                    val left = 0f
                    val width = textSizePx * 1.6f
                    val thickness = (textSizePx * 0.08f).coerceAtLeast(1.5f)
                    val y = (lineTop - textSizePx * 0.12f).coerceAtLeast(0f)
                    basePaint.color = android.graphics.Color.argb(
                        scaledAlpha(0.24f),
                        android.graphics.Color.red(baseColor),
                        android.graphics.Color.green(baseColor),
                        android.graphics.Color.blue(baseColor)
                    )
                    canvas.drawRoundRect(
                        left,
                        y,
                        left + width,
                        y + thickness,
                        thickness / 2f,
                        thickness / 2f,
                        basePaint
                    )
                }

                ReadFlowParaMarkerStyle.NONE -> Unit
            }
        } finally {
            basePaint.color = prevColor
            basePaint.style = prevStyle
            basePaint.strokeWidth = prevStrokeWidth
        }
    }
}
