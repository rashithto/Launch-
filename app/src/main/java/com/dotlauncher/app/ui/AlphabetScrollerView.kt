package com.dotlauncher.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class AlphabetScrollerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    var onLetterSelected: ((Char) -> Unit)? = null
    var onSelectionEnded: (() -> Unit)? = null
    private val letters = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ".toList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8E8E93.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 10f * resources.displayMetrics.density
    }
    private var selected = -1

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rowHeight = height.toFloat() / letters.size
        letters.forEachIndexed { index, c ->
            paint.color = if (index == selected) 0xFFD71921.toInt() else 0xFF8E8E93.toInt()
            canvas.drawText(c.toString(), width / 2f, rowHeight * (index + 0.72f), paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
            selected = -1
            invalidate()
            onSelectionEnded?.invoke()
            return true
        }
        val next = ((event.y / height.coerceAtLeast(1)) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        if (selected != next) {
            selected = next
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onLetterSelected?.invoke(letters[next])
            invalidate()
        }
        return true
    }
}
