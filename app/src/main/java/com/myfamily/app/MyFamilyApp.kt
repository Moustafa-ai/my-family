package com.myfamily.app

import android.app.Application
import org.osmdroid.config.Configuration
import java.io.File

class MyFamilyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        com.myfamily.app.ui.themeIndex = com.myfamily.app.data.Prefs.theme(this)
        Notifier.ensureChannels(this)
        Crypto.init(this)
        Thread { Crypto.warm() }.start()
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
    }
}
