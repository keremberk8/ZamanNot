package com.zamannot.app

import android.app.Application
import com.zamannot.app.service.NotionSyncWorker

class ZamanNotApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotionSyncWorker.schedulePeriodic(this)
    }
}
