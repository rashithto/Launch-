package com.dotlauncher.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BackupManager(private val context: Context, private val prefs: LauncherPrefs) {
    suspend fun write(uri: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(prefs.exportJson()) }
            ?: error("Unable to open the selected backup destination")
    }

    suspend fun read(uri: Uri) = withContext(Dispatchers.IO) {
        val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("Unable to open the selected backup")
        prefs.importJson(json)
    }
}
