package com.zamannot.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zamannot.app.ZamanNotApplication
import java.util.concurrent.TimeUnit

class NotionSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ZamanNotApplication ?: return Result.failure()
        val now = System.currentTimeMillis()
        app.container.database.meetingNoteDao().expirePastMeetings(now, now - 15 * 60_000L)
        app.container.notionSyncRepository.syncNow()
        app.container.notionSyncRepository.checkDeadlineReminders(now)
        app.container.syncWhatsAppBridgeOnce()
        com.zamannot.app.widget.WidgetUpdater.refreshAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "zamannot_periodic_notion_sync"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<NotionSyncWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
