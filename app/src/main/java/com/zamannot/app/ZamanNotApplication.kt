package com.zamannot.app

import android.app.Application
import com.zamannot.app.service.DailyBriefingScheduler
import com.zamannot.app.service.NotionSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ZamanNotApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotionSyncWorker.schedulePeriodic(this)
        CoroutineScope(Dispatchers.IO).launch {
            val s = container.appPreferences.getSettings()
            DailyBriefingScheduler.scheduleNext(
                context = this@ZamanNotApplication,
                hour = s.dailyBriefingHour,
                minute = s.dailyBriefingMinute,
                enabled = s.dailyBriefingEnabled
            )
        }
    }
}
