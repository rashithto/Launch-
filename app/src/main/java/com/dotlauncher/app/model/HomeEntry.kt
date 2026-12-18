package com.dotlauncher.app.model

data class HomeEntry(
    val key: String,
    val appKey: String? = null,
    val folder: FolderItem? = null
) {
    val isFolder: Boolean get() = folder != null
}
