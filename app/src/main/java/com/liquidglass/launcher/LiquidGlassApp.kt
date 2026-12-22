package com.liquidglass.launcher

import android.app.Application

class LiquidGlassApp : Application() {
    lateinit var prefs: LauncherPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = LauncherPrefs(this)
    }

    companion object {
        lateinit var instance: LiquidGlassApp
            private set
    }
}
