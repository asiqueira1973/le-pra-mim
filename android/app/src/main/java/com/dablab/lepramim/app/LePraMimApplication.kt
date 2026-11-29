package com.dablab.lepramim.app

import android.app.Application

/** Application: dono do contêiner de serviços (AppServices). */
class LePraMimApplication : Application() {
    lateinit var services: AppServices
        private set

    override fun onCreate() {
        super.onCreate()
        services = AppServices(this)
    }
}
