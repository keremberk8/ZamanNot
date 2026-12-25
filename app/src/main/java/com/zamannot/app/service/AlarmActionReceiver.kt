package com.zamannot.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val app = context.applicationContext as? ZamanNotApplication ?: return

        when (intent.action) {
            NotificationHelper.ACTION_SET_MEETING_ALARM -> {
                val meetingId = intent.getLongExtra(AlarmScheduler.EXTRA_MEETING_ID, -1L)
                val leadMinutes = intent.getIntExtra(NotificationHelper.EXTRA_LEAD_MINUTES, 0)
                val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)
                if (meetingId <= 0L) return

                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val meeting = app.container.database.meetingNoteDao().getById(meetingId) ?: return@launch
                        val res = AlarmScheduler.scheduleOneTapMeetingAlarm(context, meeting, leadMinutes)
                        if (res.success) {
                            app.container.database.meetingNoteDao().markAlarmSet(
                                id = meeting.id,
                                alarmSet = true,
                                alarmTimeMillis = res.alarmTimeMillis,
                                leadMinutes = leadMinutes,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        }
                        if (notificationId > 0) {
                            app.container.notificationHelper.cancel(notificationId)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            AlarmScheduler.ACTION_FIRE_EXACT_ALARM -> {
                val title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "Toplantı Zamanı"
                val body = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_BODY) ?: "Planlanmış toplantı hatırlatıcısı"
                app.container.notificationHelper.showExactAlarmFiringNotification(title, body)
            }
        }
    }
}
