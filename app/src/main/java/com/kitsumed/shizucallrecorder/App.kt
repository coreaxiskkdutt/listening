package com.kitsumed.shizucallrecorder

import android.app.Application
import com.kitsumed.shizucallrecorder.core.ShizukuController

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ShizukuController.init(this)
    }
}
