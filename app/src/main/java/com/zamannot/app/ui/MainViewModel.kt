package com.zamannot.app.ui

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zamannot.app.ZamanNotApplication
import com.zamannot.app.data.db.AlarmEntity
import com.zamannot.app.data.db.CalendarEventEntity
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.notion.NotionConnectionReport
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.NotionUserInfo
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.AlarmScheduler
import com.zamannot.app.service.MonitoringForegroundService
import com.zamannot.app.service.WhatsAppNotificationListenerService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class PermissionSnapshot(
    val notificationAccessGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val exactAlarmGranted: Boolean = true,
    val fullScreenIntentGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val isOnline: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ZamanNotApplication
    private val container = app.container
    private val json = Json { ignoreUnknownKeys = true }
    private val zoneId: ZoneId get() = ZoneId.systemDefault()

    val settings: StateFlow<AppSettings> = container.appPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val meetings: StateFlow<List<MeetingNoteEntity>> = container.meetingNoteDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notionTasks: StateFlow<List<NotionTaskEntity>> = container.notionTaskDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val unreadNotionCount: StateFlow<Int> = container.notionTaskDao.observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val groups: StateFlow<List<TrackedGroupEntity>> = container.trackedGroupDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val alarms: StateFlow<List<AlarmEntity>> = container.alarmDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val calendarEvents: StateFlow<List<CalendarEventEntity>> = container.calendarEventDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _isSyncingNotion = MutableStateFlow(false)
    val isSyncingNotion: StateFlow<Boolean> = _isSyncingNotion.asStateFlow()

    private val _isCheckingAi = MutableStateFlow(false)
    val isCheckingAi: StateFlow<Boolean> = _isCheckingAi.asStateFlow()

    private val _notionUsers = MutableStateFlow<List<NotionUserInfo>>(emptyList())
    val notionUsers: StateFlow<List<NotionUserInfo>> = _notionUsers.asStateFlow()

    private val _notionConnectionReport = MutableStateFlow<NotionConnectionReport?>(null)
    val notionConnectionReport: StateFlow<NotionConnectionReport?> = _notionConnectionReport.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>()
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    init {
        refreshPermissions()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.meetingNoteDao.expirePastMeetings(now, now - 15 * 60_000L)
        }
    }

    fun refreshPermissions() {
        val ctx = app.applicationContext
        val notifAccess = WhatsAppNotificationListenerService.isNotificationAccessEnabled(ctx)
        val postGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val exactAlarm = AlarmScheduler.canScheduleExactAlarms(ctx)
        val fullScreenIntent = AlarmScheduler.canUseFullScreenIntent(ctx)
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryExempt = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        val online = container.isNetworkAvailable()
        _permissions.value = PermissionSnapshot(
            notificationAccessGranted = notifAccess,
            postNotificationsGranted = postGranted,
            exactAlarmGranted = exactAlarm,
            fullScreenIntentGranted = fullScreenIntent,
            ignoringBatteryOptimizations = batteryExempt,
            isOnline = online
        )
    }

    fun emitMessage(msg: String) {
        viewModelScope.launch { _snackbarMessages.emit(msg) }
    }

    fun decodeStringList(raw: String): List<String> {
        return try {
            json.decodeFromString<List<String>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    // --- Meetings Actions ---
    fun setMeetingAlarm(meeting: MeetingNoteEntity, leadMinutes: Int) {
        viewModelScope.launch {
            val result = AlarmScheduler.createAndScheduleMeetingAlarm(
                context = app,
                alarmDao = container.alarmDao,
                meetingNoteDao = container.meetingNoteDao,
                meeting = meeting,
                leadMinutes = leadMinutes
            )
            emitMessage(result.methodDescription)
        }
    }

    fun updateMeetingNoteText(meetingId: Long, newText: String) {
        viewModelScope.launch {
            container.meetingNoteDao.updateNoteText(meetingId, newText.trim(), System.currentTimeMillis())
            emitMessage("Toplantı notu kaydedildi.")
        }
    }

    fun manuallyConfirmDiscussingMeeting(meeting: MeetingNoteEntity, candidateLabel: String) {
        viewModelScope.launch {
            val parsedMillis = parseCandidateLabelManual(candidateLabel)
            if (parsedMillis == null) {
                emitMessage("Saat '$candidateLabel' çözümlenemedi.")
                return@launch
            }
            val now = System.currentTimeMillis()
            val formatted = Instant.ofEpochMilli(parsedMillis).atZone(zoneId)
                .format(DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE))
            val updated = meeting.copy(
                status = MeetingStatus.CONFIRMED.name,
                meetingTimeMillis = parsedMillis,
                noteText = "${meeting.groupDisplayName} · ${meeting.title} — $formatted (elle onaylandı)",
                updatedAtMillis = now
            )
            container.meetingNoteDao.update(updated)
            emitMessage("Toplantı $formatted olarak kesinleştirildi.")
        }
    }

    private fun parseCandidateLabelManual(label: String): Long? {
        val nowZdt = Instant.now().atZone(zoneId)
        val hhmm = Regex("""(\d{1,2})[:.](\d{2})""").find(label) ?: return null
        val hour = hhmm.groupValues[1].toIntOrNull() ?: return null
        val minute = hhmm.groupValues[2].toIntOrNull() ?: return null
        var candidate = nowZdt.toLocalDate()
            .atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
            .atZone(zoneId)
        if (candidate.isBefore(nowZdt)) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    fun deleteMeeting(meetingId: Long) {
        viewModelScope.launch {
            container.alarmDao.getBySource(AlarmScheduler.SOURCE_MEETING, meetingId.toString())?.let { linked ->
                AlarmScheduler.deleteAlarm(
                    context = app,
                    alarmDao = container.alarmDao,
                    alarmId = linked.id,
                    meetingNoteDao = container.meetingNoteDao,
                    notionTaskDao = container.notionTaskDao
                )
            }
            container.meetingNoteDao.deleteById(meetingId)
            emitMessage("Kayıt silindi.")
        }
    }

    // --- Standalone Built-in Alarms ---
    fun addManualAlarm(title: String, subtitle: String, triggerTimeMillis: Long, vibrate: Boolean) {
        viewModelScope.launch {
            val result = AlarmScheduler.createAndScheduleManualAlarm(
                context = app,
                alarmDao = container.alarmDao,
                title = title,
                subtitle = subtitle,
                triggerMillis = triggerTimeMillis,
                vibrate = vibrate
            )
            emitMessage(result.methodDescription)
        }
    }

    fun toggleAlarm(alarm: AlarmEntity, enabled: Boolean) {
        viewModelScope.launch {
            val result = AlarmScheduler.toggleAlarm(
                context = app,
                alarmDao = container.alarmDao,
                alarmId = alarm.id,
                enabled = enabled
            )
            emitMessage(result.methodDescription)
        }
    }

    fun deleteAlarm(alarmId: Long) {
        viewModelScope.launch {
            AlarmScheduler.deleteAlarm(
                context = app,
                alarmDao = container.alarmDao,
                alarmId = alarmId,
                meetingNoteDao = container.meetingNoteDao,
                notionTaskDao = container.notionTaskDao
            )
            emitMessage("Alarm silindi.")
        }
    }

    // --- Standalone Built-in Calendar Events ---
    fun addPersonalCalendarEvent(
        title: String,
        notes: String,
        startTimeMillis: Long,
        createAlarm: Boolean,
        leadMinutes: Int
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            var linkedAlarmId: Long? = null
            var alarmNote = ""

            if (createAlarm) {
                val rawTrigger = startTimeMillis - leadMinutes * 60_000L
                val triggerMillis = if (startTimeMillis > now && rawTrigger < now + 15_000L) {
                    (now + 15_000L).coerceAtMost(startTimeMillis)
                } else {
                    rawTrigger
                }
                if (triggerMillis > now) {
                    val res = AlarmScheduler.createAndScheduleManualAlarm(
                        context = app,
                        alarmDao = container.alarmDao,
                        title = cleanTitle,
                        subtitle = notes.trim().ifBlank { "Takvim etkinliği" },
                        triggerMillis = triggerMillis,
                        vibrate = true
                    )
                    if (res.success && res.alarmId > 0L) {
                        linkedAlarmId = res.alarmId
                        alarmNote = " ve alarm kuruldu"
                    }
                } else {
                    alarmNote = " (geçmiş saat olduğu için alarm kurulmadı)"
                }
            }

            container.calendarEventDao.insert(
                CalendarEventEntity(
                    title = cleanTitle,
                    notes = notes.trim(),
                    startTimeMillis = startTimeMillis,
                    category = "PERSONAL",
                    alarmId = linkedAlarmId,
                    createdAtMillis = now
                )
            )
            emitMessage("Etkinlik takvime eklendi$alarmNote.")
        }
    }

    fun deletePersonalCalendarEvent(event: CalendarEventEntity) {
        viewModelScope.launch {
            event.alarmId?.let { alarmId ->
                AlarmScheduler.deleteAlarm(
                    context = app,
                    alarmDao = container.alarmDao,
                    alarmId = alarmId,
                    meetingNoteDao = container.meetingNoteDao,
                    notionTaskDao = container.notionTaskDao
                )
            }
            container.calendarEventDao.deleteById(event.id)
            emitMessage("Etkinlik silindi.")
        }
    }

    // --- Notion Actions ---
    fun syncNotionNow() {
        if (_isSyncingNotion.value) return
        viewModelScope.launch {
            _isSyncingNotion.value = true
            try {
                val outcome = container.notionSyncRepository.syncNow()
                emitMessage(outcome.message)
            } finally {
                _isSyncingNotion.value = false
            }
        }
    }

    fun markNotionTaskRead(pageId: String) {
        viewModelScope.launch {
            container.notionTaskDao.markRead(pageId)
        }
    }

    fun markAllNotionRead() {
        viewModelScope.launch {
            container.notionTaskDao.markAllRead()
            emitMessage("Tüm Notion görevleri okundu olarak işaretlendi.")
        }
    }

    fun toggleNotionTaskCompleted(pageId: String, completed: Boolean) {
        viewModelScope.launch {
            container.notionTaskDao.setCompleted(pageId, completed)
            if (completed) {
                container.notionTaskDao.markRead(pageId)
            }
        }
    }

    fun setNotionTaskAlarm(task: NotionTaskEntity) {
        viewModelScope.launch {
            val lead = settings.value.defaultAlarmLeadMinutes
            val res = AlarmScheduler.createAndScheduleNotionAlarm(
                context = app,
                alarmDao = container.alarmDao,
                notionTaskDao = container.notionTaskDao,
                task = task,
                leadMinutes = lead
            )
            emitMessage(res.methodDescription)
        }
    }

    // --- WhatsApp Tracking & Keywords ---
    fun setWhatsAppTrackAll(enabled: Boolean) {
        viewModelScope.launch {
            container.appPreferences.setWhatsAppTrackAll(enabled, System.currentTimeMillis())
            emitMessage(
                if (enabled) "Tüm WhatsApp grup ve kişi mesajları takip ediliyor."
                else "Yalnızca seçtiğin grup ve kişiler takip edilecek."
            )
        }
    }

    fun toggleGroupTracking(group: TrackedGroupEntity, enabled: Boolean) {
        viewModelScope.launch {
            val enabledAt = if (enabled) System.currentTimeMillis() else 0L
            container.trackedGroupDao.setTracking(group.groupKey, enabled, enabledAt)
            emitMessage(
                if (enabled) "${group.displayName} takibe alındı."
                else "${group.displayName} takipten çıkarıldı."
            )
        }
    }

    fun toggleGroupMuted(group: TrackedGroupEntity, muted: Boolean) {
        viewModelScope.launch {
            container.trackedGroupDao.setMuted(group.groupKey, muted)
            emitMessage(
                if (muted) "${group.displayName} sessize alındı."
                else "${group.displayName} tekrar takibe alındı."
            )
        }
    }

    fun addChatManually(displayName: String, isGroup: Boolean) {
        val cleaned = TurkishTextUtils.cleanGroupDisplayName(displayName)
        if (cleaned.isBlank()) return
        viewModelScope.launch {
            val key = TurkishTextUtils.normalizeGroupKey(cleaned)
            val now = System.currentTimeMillis()
            val entity = TrackedGroupEntity(
                groupKey = key,
                displayName = cleaned,
                packageName = "com.whatsapp",
                isTracked = true,
                enabledAtMillis = now,
                isGroup = isGroup,
                isMuted = false
            )
            container.trackedGroupDao.upsert(entity)
            val label = if (isGroup) "grubu" else "kişisi"
            emitMessage("$cleaned $label eklendi ve takibe alındı.")
        }
    }

    fun deleteGroup(group: TrackedGroupEntity) {
        viewModelScope.launch {
            container.trackedGroupDao.deleteByKey(group.groupKey)
            container.chatMessageDao.deleteForGroup(group.groupKey)
            emitMessage("${group.displayName} silindi.")
        }
    }

    fun addWhatsAppKeyword(keyword: String) {
        val clean = TurkishTextUtils.lowercaseTr(keyword.trim())
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = settings.value.whatsAppKeywords + clean
            container.appPreferences.setWhatsAppKeywords(updated)
            emitMessage("'$clean' anahtar kelimesi eklendi.")
        }
    }

    fun removeWhatsAppKeyword(keyword: String) {
        viewModelScope.launch {
            val updated = settings.value.whatsAppKeywords - keyword
            container.appPreferences.setWhatsAppKeywords(updated)
        }
    }

    fun resetWhatsAppKeywords() {
        viewModelScope.launch {
            container.appPreferences.resetWhatsAppKeywordsToDefaults()
            emitMessage("Varsayılan toplantı kelimeleri geri yüklendi.")
        }
    }

    // --- Notion & System Settings ---
    fun saveNotionToken(token: String) {
        viewModelScope.launch {
            container.appPreferences.setNotionToken(token)
            container.appPreferences.resetNotionBaseline()
            emitMessage("Notion anahtarı güvenli olarak kaydedildi.")
        }
    }

    fun fetchNotionUsers(token: String) {
        val effectiveToken = token.trim().ifBlank { settings.value.notionToken }
        if (effectiveToken.isBlank()) {
            emitMessage("Önce Notion Integration Token gir.")
            return
        }
        viewModelScope.launch {
            _isSyncingNotion.value = true
            try {
                container.appPreferences.setNotionToken(effectiveToken)
                val report = container.notionApiClient.testConnection(effectiveToken)
                _notionConnectionReport.value = report
                if (report.users.isNotEmpty()) {
                    _notionUsers.value = report.users
                } else if (report.success) {
                    _notionUsers.value = emptyList()
                }
                emitMessage(report.message)
            } catch (e: Exception) {
                val errMsg = "Notion bağlantı hatası: ${e.message ?: "Bilinmeyen hata"}"
                _notionConnectionReport.value = NotionConnectionReport(
                    success = false,
                    databaseNames = emptyList(),
                    pageCount = 0,
                    users = emptyList(),
                    message = errMsg
                )
                emitMessage(errMsg)
            } finally {
                _isSyncingNotion.value = false
            }
        }
    }

    fun selectNotionUser(id: String, name: String, email: String) {
        viewModelScope.launch {
            container.appPreferences.setNotionUser(id, name, email)
            emitMessage("Notion kullanıcısı ayarlandı: $name")
        }
    }

    fun addInterestKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val updated = settings.value.notionInterestKeywords + clean
            container.appPreferences.setNotionInterestKeywords(updated)
        }
    }

    fun removeInterestKeyword(keyword: String) {
        viewModelScope.launch {
            val updated = settings.value.notionInterestKeywords - keyword
            container.appPreferences.setNotionInterestKeywords(updated)
        }
    }

    fun setNotionNotifyAll(enabled: Boolean) {
        viewModelScope.launch {
            container.appPreferences.setNotionNotifyAll(enabled)
        }
    }

    fun setNotionDeadlineReminderMinutes(minutes: Int) {
        viewModelScope.launch {
            container.appPreferences.setNotionDeadlineReminderMinutes(minutes)
        }
    }

    fun setNotionSyncInterval(minutes: Int) {
        viewModelScope.launch {
            container.appPreferences.setNotionSyncIntervalMinutes(minutes)
            if (settings.value.foregroundMonitoringEnabled) {
                MonitoringForegroundService.start(app, minutes)
            }
        }
    }

    fun saveGeminiSettings(apiKey: String, model: String, enabled: Boolean) {
        viewModelScope.launch {
            val trimmed = apiKey.trim()
            val previousKey = settings.value.geminiApiKey
            val shouldEnable = when {
                trimmed.isEmpty() -> false
                previousKey.isBlank() || trimmed != previousKey -> true
                else -> enabled
            }
            container.appPreferences.setGeminiApiKey(trimmed)
            container.appPreferences.setGeminiModel(model)
            container.appPreferences.setAiEnabled(shouldEnable)
            emitMessage(
                if (shouldEnable) "Gemini AI + Çevrimdışı Yedek aktif edildi."
                else "Çevrimdışı anahtar kelime motoru aktif."
            )
        }
    }

    fun verifyGeminiConnection(apiKey: String, model: String) {
        val effectiveKey = apiKey.trim().ifBlank { settings.value.geminiApiKey }
        if (effectiveKey.isBlank()) {
            emitMessage("Doğrulama için önce Gemini API anahtarı gir.")
            return
        }
        viewModelScope.launch {
            _isCheckingAi.value = true
            try {
                val res = container.geminiRestClient.testConnection(effectiveKey, model)
                res.onSuccess { emitMessage(it) }
                    .onFailure { emitMessage("Bağlantı doğrulanamadı: ${it.message}") }
            } finally {
                _isCheckingAi.value = false
            }
        }
    }

    fun setDefaultAlarmLeadMinutes(minutes: Int) {
        viewModelScope.launch {
            container.appPreferences.setDefaultAlarmLeadMinutes(minutes)
        }
    }

    fun toggleForegroundMonitoring(enabled: Boolean) {
        viewModelScope.launch {
            container.appPreferences.setForegroundMonitoringEnabled(enabled)
            if (enabled) {
                MonitoringForegroundService.start(app, settings.value.notionSyncIntervalMinutes)
                emitMessage("Canlı takip servisi başlatıldı.")
            } else {
                MonitoringForegroundService.stop(app)
                emitMessage("Canlı takip servisi durduruldu (15 dk arka plan kontrolü sürer).")
            }
        }
    }
}
