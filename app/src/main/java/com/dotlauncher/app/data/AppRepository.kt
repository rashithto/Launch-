package com.dotlauncher.app.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserManager
import com.dotlauncher.app.model.AppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppRepository(context: Context) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val userManager = appContext.getSystemService(UserManager::class.java)

    suspend fun loadApps(): List<AppItem> = withContext(Dispatchers.IO) {
        val profiles = runCatching { userManager.userProfiles }.getOrDefault(emptyList())
        profiles.flatMap { user ->
            runCatching {
                launcherApps.getActivityList(null, user).mapNotNull { activity ->
                    val component = activity.componentName
                    val serial = userManager.getSerialNumberForUser(user)
                    val packageName = component.packageName
                    val activityName = component.className
                    AppItem("$serial|$packageName/$activityName", packageName, activityName,
                        activity.label?.toString().orEmpty(), serial, user)
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
    }
}
