package com.dotlauncher.app.model

data class FolderItem(
    val id: String,
    var title: String,
    val appKeys: MutableList<String>
)
