package com.layarid.gametranslator.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import com.layarid.gametranslator.translator.TranslatedOverlayBlock

class OverlayResultView(
    context: Context,
    private val blocks: List<TranslatedOverlayBlock>,
    private val onDismiss: () -> Unit
) : View(context) {

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(232, 15, 23, 42)
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 16, 185, 129)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14f * resources.displayMetrics.scaledDensity
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 16f

        for (block in blocks) {
            val maxWidth = maxOf(block.bounds.width(), 260)
            val layout = StaticLayout.Builder
                .obtain(block.translatedText, 0, block.translatedText.length, textPaint, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.15f)
                .build()

            val left = block.bounds.left.toFloat().coerceAtLeast(16f)
            val top = block.bounds.top.toFloat().coerceAtLeast(16f)
            val rect = RectF(
                left,
                top,
                (left + maxWidth + pad * 2).coerceAtMost(width - 16f),
                (top + layout.height + pad * 2).coerceAtMost(height - 16f)
            )

            canvas.drawRoundRect(rect, 18f, 18f, boxPaint)
            canvas.drawRoundRect(rect, 18f, 18f, borderPaint)

            canvas.save()
            canvas.translate(rect.left + pad, rect.top + pad)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            onDismiss()
            return true
        }
        return true
    }
}
