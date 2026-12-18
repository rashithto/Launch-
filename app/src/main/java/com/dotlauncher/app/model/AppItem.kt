package com.dotlauncher.app.model

import android.content.ComponentName
import android.os.UserHandle

data class AppItem(
    val key: String,
    val packageName: String,
    val activityName: String,
    val label: String,
    val userSerial: Long,
    val user: UserHandle
) {
    val componentName: ComponentName get() = ComponentName(packageName, activityName)
}
