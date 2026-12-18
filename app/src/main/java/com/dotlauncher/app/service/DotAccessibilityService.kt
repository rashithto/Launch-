package com.dotlauncher.app.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

class DotAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        instance = WeakReference(this)
    }

    override fun onDestroy() {
        if (instance?.get() === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: WeakReference<DotAccessibilityService>? = null
        fun perform(action: Int): Boolean = instance?.get()?.performGlobalAction(action) == true
        fun isEnabled(): Boolean = instance?.get() != null
    }
}
