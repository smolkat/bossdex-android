package com.smolkat.bossdex.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * Circular completion ring used on Progression tier cards and Boss readiness headers.
 */
class ProgressArcView(context: Context) : View(context) {

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var trackColor: Int = 0xFF2A3042.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var arcColor: Int = 0xFFF5B841.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var textColor: Int = 0xFFF2F4F8.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var centerText: String = "0%"
        set(value) {
            field = value
            invalidate()
        }

    var strokeDp: Float = 4.5f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        fontFeatureSettings = "tnum"
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = UiTheme.dp(context, strokeDp).toFloat().coerceAtLeast(3f)
        val pad = stroke / 2f + 2f
        val size = minOf(width, height).toFloat()
        val left = (width - size) / 2f + pad
        val top = (height - size) / 2f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        trackPaint.strokeWidth = stroke
        trackPaint.color = trackColor
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)

        if (progress > 0f) {
            arcPaint.strokeWidth = stroke
            arcPaint.color = arcColor
            canvas.drawArc(rect, -90f, progress * 360f, false, arcPaint)
        }

        textPaint.color = textColor
        textPaint.textSize = (size * 0.27f).coerceAtLeast(18f)
        val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(centerText, width / 2f, y, textPaint)
    }
}

/**
 * Stacked horizontal bar visualizing Owned Gear Value vs To-Buy Spend vs Remaining Budget.
 */
class BudgetBarView(context: Context) : View(context) {

    var ownedFraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var buyFraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var trackColor: Int = 0xFF2A3042.toInt()
    var ownedColor: Int = 0xFF34D399.toInt()
    var buyColor: Int = 0xFFF5B841.toInt()
    var overBudget: Boolean = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h / 2f

        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)

        val ownedW = (ownedFraction * w).coerceIn(0f, w)
        if (ownedW > 1f) {
            paint.color = ownedColor
            rect.set(0f, 0f, ownedW, h)
            canvas.drawRoundRect(rect, r, r, paint)
        }

        val buyW = (buyFraction * w).coerceIn(0f, (w - ownedW).coerceAtLeast(0f))
        if (buyW > 1f) {
            paint.color = if (overBudget) 0xFFF87171.toInt() else buyColor
            val start = if (ownedW > r) ownedW - r else ownedW
            rect.set(start.coerceAtLeast(0f), 0f, (ownedW + buyW).coerceAtMost(w), h)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }
}
