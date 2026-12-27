package com.strangertalk.app

import android.app.Application
import com.strangertalk.app.data.di.AppContainer

class StrangerTalkApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppContainer.initializeFirebase(this)
        container = AppContainer(this, AppContainer.hasFirebaseConfig(this))
    }
}
