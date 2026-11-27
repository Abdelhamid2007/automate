package com.declic.app

import android.app.Application
import com.declic.app.data.Repository
import com.declic.app.engine.Notifier

class DeclicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Repository.init(this)
        Notifier.createChannels(this)
    }
}
