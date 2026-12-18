package com.dotlauncher.app.ui

import android.content.Context
import android.widget.GridLayout
import android.widget.ImageView
import androidx.lifecycle.LifecycleCoroutineScope
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.model.FolderItem
import com.dotlauncher.app.util.IconProcessor
import kotlinx.coroutines.launch

object FolderPreviewHelper {
    fun bind(
        context: Context,
        grid: GridLayout,
        folder: FolderItem,
        apps: Map<String, AppItem>,
        prefs: LauncherPrefs,
        scope: LifecycleCoroutineScope
    ) {
        grid.removeAllViews()
        folder.appKeys.take(4).forEach { key ->
            val app = apps[key] ?: return@forEach
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(1, 1, 1, 1)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                tag = key
            }
            grid.addView(image)
            scope.launch {
                runCatching { IconProcessor.icon(context, app, prefs) }.getOrNull()?.let { drawable ->
                    if (image.tag == key) image.setImageDrawable(drawable)
                }
            }
        }
    }
}
