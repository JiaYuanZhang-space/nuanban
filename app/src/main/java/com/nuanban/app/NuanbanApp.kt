package com.nuanban.app

import android.app.Application

class NuanbanApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        com.nuanban.app.rtc.RtcFactory.init(this)
    }
}
