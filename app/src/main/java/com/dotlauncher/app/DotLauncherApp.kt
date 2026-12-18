package com.dotlauncher.app

import android.app.Application
import com.dotlauncher.app.data.LauncherPrefs

class DotLauncherApp : Application() {
    lateinit var launcherPrefs: LauncherPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        launcherPrefs = LauncherPrefs(this)
    }
}
