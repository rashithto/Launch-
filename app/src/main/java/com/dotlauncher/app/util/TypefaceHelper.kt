package com.dotlauncher.app.util

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

object TypefaceHelper {
    fun dot(context: Context): Typeface {
        val id = context.resources.getIdentifier("doto", "font", context.packageName)
        return if (id != 0) runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
            ?: Typeface.MONOSPACE else Typeface.MONOSPACE
    }

    fun hasDotFont(context: Context): Boolean =
        context.resources.getIdentifier("doto", "font", context.packageName) != 0
}
