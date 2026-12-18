package com.dotlauncher.app.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.LruCache
import androidx.core.graphics.drawable.DrawableCompat
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

object IconProcessor {
    private val cache = object : LruCache<String, Drawable>(128) {}

    suspend fun icon(context: Context, item: AppItem, prefs: LauncherPrefs): Drawable =
        withContext(Dispatchers.IO) {
            val mode = if (prefs.monochrome) "mono" else "color"
            val key = "${item.key}:$mode:${prefs.iconPack}:${prefs.contrast}"
            cache.get(key)?.constantState?.newDrawable(context.resources)?.mutate()?.let { return@withContext it }
            val launcherApps = context.getSystemService(android.content.pm.LauncherApps::class.java)
            val original = launcherApps.getActivityList(item.packageName, item.user)
                .firstOrNull { it.componentName == item.componentName }?.getBadgedIcon(0)
                ?: context.packageManager.getApplicationIcon(item.packageName)

            val packDrawable = prefs.iconPack?.let { loadPackIcon(context, it, item) }
            val rendered = when {
                packDrawable != null -> packDrawable
                prefs.monochrome && android.os.Build.VERSION.SDK_INT >= 33 &&
                    original is AdaptiveIconDrawable && original.monochrome != null ->
                    monochromeIcon(original.monochrome!!)
                prefs.monochrome -> grayscaleIcon(original, prefs.contrast)
                else -> original
            }
            val wrapped = if (rendered === original && !prefs.monochrome) rendered
                else squircle(context, rendered)
            cache.put(key, wrapped.constantState?.newDrawable(context.resources)?.mutate() ?: wrapped)
            wrapped
        }

    private fun loadPackIcon(context: Context, packageName: String, item: AppItem): Drawable? {
        return runCatching {
            val resources = context.packageManager.getResourcesForApplication(packageName)
            val xmlId = resources.getIdentifier("appfilter", "xml", packageName)
            if (xmlId == 0) return null
            val parser = resources.getXml(xmlId)
            var drawableName: String? = null
            val component = "ComponentInfo{${item.packageName}/${item.activityName}}"
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "item" &&
                    parser.getAttributeValue(null, "component") == component) {
                    drawableName = parser.getAttributeValue(null, "drawable")
                    if (drawableName != null) break
                }
                parser.next()
            }
            parser.close()
            drawableName?.let { resources.getDrawable(resources.getIdentifier(it, "drawable", packageName), context.theme) }
        }.getOrNull()
    }

    private fun monochromeIcon(source: Drawable): Drawable {
        val tint = DrawableCompat.wrap(source.constantState?.newDrawable()?.mutate() ?: source.mutate())
        DrawableCompat.setTint(tint, 0xFFF2F2F2.toInt())
        return tint
    }

    private fun grayscaleIcon(source: Drawable, contrast: Float): Drawable {
        val width = 128
        val bitmap = android.graphics.Bitmap.createBitmap(width, width, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        source.setBounds(0, 0, width, width)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val matrix = ColorMatrix().apply { setSaturation(0f) }
            val scale = contrast.coerceIn(0.8f, 1.6f)
            val offset = 128f * (1f - scale)
            val contrastMatrix = ColorMatrix(floatArrayOf(
                scale, 0f, 0f, 0f, offset, 0f, scale, 0f, 0f, offset,
                0f, 0f, scale, 0f, offset, 0f, 0f, 0f, 1f, 0f
            ))
            matrix.postConcat(contrastMatrix)
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawColor(Color.TRANSPARENT)
        source.draw(canvas)
        val filtered = android.graphics.Bitmap.createBitmap(width, width, android.graphics.Bitmap.Config.ARGB_8888)
        Canvas(filtered).drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()
        return BitmapDrawable(null, filtered)
    }

    private fun squircle(context: Context, icon: Drawable): Drawable {
        val density = context.resources.displayMetrics.density
        val radius = 20f * density
        val bg = GradientDrawable().apply {
            setColor(0xFF161618.toInt())
            cornerRadius = radius
            setStroke(density.toInt().coerceAtLeast(1), 0xFF2A2A2F.toInt())
        }
        return LayerDrawable(arrayOf(bg, icon)).apply {
            setLayerInset(1, (5 * density).toInt(), (5 * density).toInt(),
                (5 * density).toInt(), (5 * density).toInt())
        }
    }
}
