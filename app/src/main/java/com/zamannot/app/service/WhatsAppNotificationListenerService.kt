package com.zamannot.app.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zamannot.app.ZamanNotApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WhatsAppNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        ingest(sbn ?: return)
    }

    private fun ingest(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg !in WhatsAppNotificationParser.WHATSAPP_PACKAGES) return

        val messages = WhatsAppNotificationParser.extractFromNotification(
            packageName = pkg,
            notification = sbn.notification ?: return,
            postTimeMillis = sbn.postTime
        )
        if (messages.isEmpty()) return

        val app = applicationContext as? ZamanNotApplication ?: return
        serviceScope.launch {
            for (msg in messages) {
                app.container.meetingIngestionCoordinator.ingestMessage(msg)
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val app = applicationContext as? ZamanNotApplication ?: return
        serviceScope.launch {
            val settings = app.container.appPreferences.getSettings()
            if (settings.whatsAppTrackAll && settings.whatsAppGlobalEnabledAtMillis <= 0L) {
                app.container.appPreferences.ensureGlobalEnabledTimestamp()
            }
        }
        // Catch up on messages that arrived while the listener was disconnected (deduplicated on insert)
        runCatching { activeNotifications }.getOrNull()?.sortedBy { it.postTime }?.forEach(::ingest)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            val cn = ComponentName(context, WhatsAppNotificationListenerService::class.java)
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            return !flat.isNullOrBlank() && flat.contains(cn.flattenToString())
        }

        fun requestRebindSafe(context: Context) {
            try {
                if (isNotificationAccessEnabled(context)) {
                    val cn = ComponentName(context, WhatsAppNotificationListenerService::class.java)
                    requestRebind(cn)
                }
            } catch (_: Exception) {
                // Ignore if OS restricts rebind before listener binding completes
            }
        }
    }
}
