package com.dotlauncher.app.ui

import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

class HomeGestureHelper(
    view: View,
    private val onSwipeDown: () -> Unit,
    private val onDoubleTap: () -> Unit,
    private val onSwipeUp: () -> Unit
) {
    private val detector = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleTap()
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null || abs(velocityY) < abs(velocityX) * 1.2f) return false
            if (velocityY < 0) onSwipeUp() else onSwipeDown()
            return true
        }
    })

    init {
        view.setOnTouchListener { _, event -> detector.onTouchEvent(event) }
    }
}
