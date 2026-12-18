package com.dotlauncher.app.data

import android.content.Context
import android.content.SharedPreferences
import com.dotlauncher.app.model.FolderItem
import com.dotlauncher.app.model.WidgetEntry
import org.json.JSONArray
import org.json.JSONObject

class LauncherPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("dot_launcher", Context.MODE_PRIVATE)

    var columns: Int
        get() = prefs.getInt("columns", 4)
        set(value) = prefs.edit().putInt("columns", value.coerceIn(3, 5)).apply()
    var rows: Int
        get() = prefs.getInt("rows", 5)
        set(value) = prefs.edit().putInt("rows", value.coerceIn(4, 6)).apply()
    var dockSlots: Int
        get() = prefs.getInt("dock_slots", 5)
        set(value) = prefs.edit().putInt("dock_slots", value.coerceIn(4, 5)).apply()
    var widgetViewportHeightDp: Int
        get() = prefs.getInt("widget_viewport_height_dp", 180)
        set(value) = prefs.edit().putInt("widget_viewport_height_dp", value.coerceIn(140, 400)).apply()
    var iconSizeDp: Int
        get() = prefs.getInt("icon_size_dp", 52)
        set(value) = prefs.edit().putInt("icon_size_dp", value.coerceIn(40, 76)).apply()
    var showHomeLabels: Boolean
        get() = prefs.getBoolean("home_labels", true)
        set(value) = prefs.edit().putBoolean("home_labels", value).apply()
    var showDrawerLabels: Boolean
        get() = prefs.getBoolean("drawer_labels", true)
        set(value) = prefs.edit().putBoolean("drawer_labels", value).apply()
    var monochrome: Boolean
        get() = prefs.getBoolean("monochrome", true)
        set(value) = prefs.edit().putBoolean("monochrome", value).apply()
    var contrast: Float
        get() = prefs.getFloat("contrast", 1.15f)
        set(value) = prefs.edit().putFloat("contrast", value.coerceIn(0.8f, 1.6f)).apply()
    var autoKeyboard: Boolean
        get() = prefs.getBoolean("auto_keyboard", true)
        set(value) = prefs.edit().putBoolean("auto_keyboard", value).apply()
    var swipeDownNotifications: Boolean
        get() = prefs.getBoolean("swipe_notifications", true)
        set(value) = prefs.edit().putBoolean("swipe_notifications", value).apply()
    var doubleTapLock: Boolean
        get() = prefs.getBoolean("double_tap_lock", false)
        set(value) = prefs.edit().putBoolean("double_tap_lock", value).apply()
    var iconPack: String?
        get() = prefs.getString("icon_pack", null)
        set(value) = prefs.edit().putString("icon_pack", value).apply()
    var pinHash: String?
        get() = prefs.getString("vault_pin_hash", null)
        set(value) = prefs.edit().putString("vault_pin_hash", value).apply()
    var pinSalt: String?
        get() = prefs.getString("vault_pin_salt", null)
        set(value) = prefs.edit().putString("vault_pin_salt", value).apply()

    fun pinned(): MutableList<String> = stringList("pinned")
    fun dock(): MutableList<String> = stringList("dock")
    fun hidden(): MutableSet<String> = prefs.getStringSet("hidden", emptySet())?.toMutableSet() ?: mutableSetOf()
    fun savePinned(value: List<String>) = saveList("pinned", value)
    fun saveDock(value: List<String>) = saveList("dock", value)
    fun saveHidden(value: Set<String>) = prefs.edit().putStringSet("hidden", value).apply()
    fun customLabel(key: String): String? = prefs.getString("label:$key", null)
    fun setCustomLabel(key: String, label: String?) {
        prefs.edit().apply {
            if (label.isNullOrBlank()) remove("label:$key") else putString("label:$key", label)
        }.apply()
    }

    fun folders(): MutableList<FolderItem> {
        val result = mutableListOf<FolderItem>()
        val array = runCatching { JSONArray(prefs.getString("folders", "[]")) }.getOrDefault(JSONArray())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val apps = item.optJSONArray("apps") ?: JSONArray()
            result += FolderItem(
                item.optString("id"),
                item.optString("title", "Folder"),
                MutableList(apps.length()) { index -> apps.optString(index) }
            )
        }
        return result
    }

    fun saveFolders(folders: List<FolderItem>) {
        val array = JSONArray()
        folders.forEach { folder ->
            array.put(JSONObject().put("id", folder.id).put("title", folder.title)
                .put("apps", JSONArray(folder.appKeys)))
        }
        prefs.edit().putString("folders", array.toString()).apply()
    }

    fun widgets(): MutableList<WidgetEntry> {
        val result = mutableListOf<WidgetEntry>()
        val array = runCatching { JSONArray(prefs.getString("widgets", "[]")) }.getOrDefault(JSONArray())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optInt("id", -1)
            if (id >= 0) result += WidgetEntry(id, item.optInt("height", 180).coerceIn(100, 600))
        }
        return result
    }

    fun saveWidgets(widgets: List<WidgetEntry>) {
        val array = JSONArray()
        widgets.forEach { array.put(JSONObject().put("id", it.appWidgetId).put("height", it.heightDp)) }
        prefs.edit().putString("widgets", array.toString()).apply()
    }

    fun exportJson(): String {
        val json = JSONObject()
        json.put("version", 1)
        json.put("pinned", JSONArray(pinned()))
        json.put("dock", JSONArray(dock()))
        json.put("hidden", JSONArray(hidden()))
        json.put("folders", JSONArray().also { out ->
            folders().forEach { out.put(JSONObject().put("id", it.id).put("title", it.title).put("apps", JSONArray(it.appKeys))) }
        })
        json.put("widgets", JSONArray().also { out ->
            widgets().forEach { out.put(JSONObject().put("id", it.appWidgetId).put("height", it.heightDp)) }
        })
        json.put("settings", JSONObject()
            .put("columns", columns).put("rows", rows).put("dockSlots", dockSlots)
            .put("widgetViewportHeightDp", widgetViewportHeightDp)
            .put("iconSizeDp", iconSizeDp)
            .put("homeLabels", showHomeLabels).put("drawerLabels", showDrawerLabels)
            .put("monochrome", monochrome).put("contrast", contrast)
            .put("autoKeyboard", autoKeyboard).put("swipeNotifications", swipeDownNotifications)
            .put("doubleTapLock", doubleTapLock).put("iconPack", iconPack))
        val labels = JSONObject()
        prefs.all.filterKeys { it.startsWith("label:") }.forEach { (key, value) -> labels.put(key.removePrefix("label:"), value as? String) }
        json.put("labels", labels)
        return json.toString(2)
    }

    fun importJson(source: String) {
        val json = JSONObject(source)
        require(json.optInt("version", -1) == 1) { "Unsupported backup version" }
        val settings = json.optJSONObject("settings") ?: JSONObject()
        columns = settings.optInt("columns", columns)
        rows = settings.optInt("rows", rows)
        dockSlots = settings.optInt("dockSlots", dockSlots)
        widgetViewportHeightDp = settings.optInt("widgetViewportHeightDp", widgetViewportHeightDp)
        iconSizeDp = settings.optInt("iconSizeDp", iconSizeDp)
        showHomeLabels = settings.optBoolean("homeLabels", showHomeLabels)
        showDrawerLabels = settings.optBoolean("drawerLabels", showDrawerLabels)
        monochrome = settings.optBoolean("monochrome", monochrome)
        contrast = settings.optDouble("contrast", contrast.toDouble()).toFloat()
        autoKeyboard = settings.optBoolean("autoKeyboard", autoKeyboard)
        swipeDownNotifications = settings.optBoolean("swipeNotifications", swipeDownNotifications)
        doubleTapLock = settings.optBoolean("doubleTapLock", doubleTapLock)
        iconPack = settings.optString("iconPack").takeIf { it.isNotBlank() && it != "null" }
        savePinned(json.arrayStrings("pinned"))
        saveDock(json.arrayStrings("dock"))
        saveHidden(json.arrayStrings("hidden").toSet())
        json.optJSONArray("folders")?.let { array ->
            val parsed = (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { obj ->
                    FolderItem(obj.optString("id"), obj.optString("title", "Folder"), obj.arrayStrings("apps"))
                }
            }
            saveFolders(parsed)
        }
        json.optJSONArray("widgets")?.let { array ->
            val parsed = (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { WidgetEntry(it.optInt("id", -1), it.optInt("height", 180)) }
                    ?.takeIf { it.appWidgetId >= 0 }
            }
            saveWidgets(parsed)
        }
        prefs.edit().apply {
            json.optJSONObject("labels")?.let { labels ->
                for (i in 0 until labels.length()) {
                    val key = labels.names()?.optString(i) ?: continue
                    putString("label:$key", labels.optString(key))
                }
            }
        }.apply()
    }

    private fun JSONObject.arrayStrings(name: String): MutableList<String> {
        val array = optJSONArray(name) ?: JSONArray()
        return MutableList(array.length()) { array.optString(it) }.filter { it.isNotBlank() }.toMutableList()
    }

    private fun stringList(key: String): MutableList<String> =
        prefs.getString(key, null)?.let { runCatching { JSONArray(it) }.getOrNull() }
            ?.let { array -> MutableList(array.length()) { array.optString(it) }.filter { it.isNotBlank() }.toMutableList() }
            ?: mutableListOf()

    private fun saveList(key: String, list: List<String>) {
        prefs.edit().putString(key, JSONArray(list).toString()).apply()
    }
}
