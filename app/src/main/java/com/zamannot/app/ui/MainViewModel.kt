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
import com.zamannot.app.data.db.MeetingNoteEntity
import com.zamannot.app.data.db.NotionTaskEntity
import com.zamannot.app.data.db.TrackedGroupEntity
import com.zamannot.app.data.prefs.AppSettings
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.NotionUserInfo
import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.AlarmScheduler
import com.zamannot.app.service.MonitoringForegroundService
import com.zamannot.app.service.ParsedWhatsAppMessage
import com.zamannot.app.service.WhatsAppNotificationListenerService
import com.zamannot.app.service.WhatsAppNotificationParser
import kotlinx.coroutines.delay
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
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class PermissionSnapshot(
    val notificationAccessGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val exactAlarmGranted: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val isOnline: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ZamanNotApplication
    private val container = app.container
    private val json = Json { ignoreUnknownKeys = true }
    private val zoneId = ZoneId.of("Europe/Istanbul")

    val settings: StateFlow<AppSettings> = container.appPreferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val meetings: StateFlow<List<MeetingNoteEntity>> = container.database.meetingNoteDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notionTasks: StateFlow<List<NotionTaskEntity>> = container.database.notionTaskDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val unreadNotionCount: StateFlow<Int> = container.database.notionTaskDao().observeUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val groups: StateFlow<List<TrackedGroupEntity>> = container.database.trackedGroupDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _isSyncingNotion = MutableStateFlow(false)
    val isSyncingNotion: StateFlow<Boolean> = _isSyncingNotion.asStateFlow()

    private val _isTestingAi = MutableStateFlow(false)
    val isTestingAi: StateFlow<Boolean> = _isTestingAi.asStateFlow()

    private val _notionUsers = MutableStateFlow<List<NotionUserInfo>>(emptyList())
    val notionUsers: StateFlow<List<NotionUserInfo>> = _notionUsers.asStateFlow()

    private val _simulatorLog = MutableStateFlow<List<String>>(emptyList())
    val simulatorLog: StateFlow<List<String>> = _simulatorLog.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>()
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    init {
        refreshPermissions()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.database.meetingNoteDao().expirePastMeetings(now, now - 15 * 60_000L)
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
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryExempt = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        val online = container.isNetworkAvailable()
        _permissions.value = PermissionSnapshot(
            notificationAccessGranted = notifAccess,
            postNotificationsGranted = postGranted,
            exactAlarmGranted = exactAlarm,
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
            val result = AlarmScheduler.scheduleOneTapMeetingAlarm(app, meeting, leadMinutes)
            if (result.success) {
                container.database.meetingNoteDao().markAlarmSet(
                    id = meeting.id,
                    alarmSet = true,
                    alarmTimeMillis = result.alarmTimeMillis,
                    leadMinutes = leadMinutes,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
            emitMessage(result.methodDescription)
        }
    }

    fun updateMeetingNoteText(meetingId: Long, newText: String) {
        viewModelScope.launch {
            container.database.meetingNoteDao().updateNoteText(meetingId, newText.trim(), System.currentTimeMillis())
            emitMessage("Toplantı notu kaydedildi.")
        }
    }

    fun manuallyConfirmDiscussingMeeting(meeting: MeetingNoteEntity, candidateLabel: String) {
        viewModelScope.launch {
            val parsedMillis = parseCandidateLabelManual(candidateLabel)
            if (parsedMillis == null) {
                emitMessage("Saat '$candidateLabel' çözümlenemedi veya geçmişte kaldı.")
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
            container.database.meetingNoteDao().update(updated)
            emitMessage("Toplantı $formatted olarak onaylandı. İstersen tek tuşla alarm kurabilirsin.")
        }
    }

    private fun parseCandidateLabelManual(label: String): Long? {
        val nowZdt = Instant.now().atZone(zoneId)
        val hhmm = Regex("""(\d{1,2})[:.](\d{2})""").find(label) ?: return null
        val hour = hhmm.groupValues[1].toIntOrNull() ?: return null
        val minute = hhmm.groupValues[2].toIntOrNull() ?: return null
        var candidate = nowZdt.toLocalDate().atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))).atZone(zoneId)
        if (candidate.isBefore(nowZdt)) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant().toEpochMilli()
    }

    fun deleteMeeting(meetingId: Long) {
        viewModelScope.launch {
            container.database.meetingNoteDao().deleteById(meetingId)
            emitMessage("Kayıt silindi.")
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
            container.database.notionTaskDao().markRead(pageId)
        }
    }

    fun markAllNotionRead() {
        viewModelScope.launch {
            container.database.notionTaskDao().markAllRead()
            emitMessage("Tüm Notion görevleri okundu olarak işaretlendi.")
        }
    }

    fun setNotionTaskAlarm(task: NotionTaskEntity) {
        viewModelScope.launch {
            val lead = settings.value.defaultAlarmLeadMinutes
            val res = AlarmScheduler.scheduleOneTapNotionAlarm(app, task, lead)
            if (res.success) {
                container.database.notionTaskDao().markAlarmSet(task.pageId, true)
            }
            emitMessage(res.methodDescription)
        }
    }

    // --- Groups Actions ---
    fun toggleGroupTracking(group: TrackedGroupEntity, enabled: Boolean) {
        viewModelScope.launch {
            val enabledAt = if (enabled) System.currentTimeMillis() else 0L
            container.database.trackedGroupDao().setTracking(group.groupKey, enabled, enabledAt)
            emitMessage(
                if (enabled) "${group.displayName} takibe alındı (yalnızca bundan sonraki mesajlar)."
                else "${group.displayName} takipten çıkarıldı."
            )
        }
    }

    fun addGroupManually(displayName: String) {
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
                enabledAtMillis = now
            )
            container.database.trackedGroupDao().upsert(entity)
            emitMessage("$cleaned grubu eklendi ve takibe alındı.")
        }
    }

    fun deleteGroup(group: TrackedGroupEntity) {
        viewModelScope.launch {
            container.database.trackedGroupDao().deleteByKey(group.groupKey)
            container.database.chatMessageDao().deleteForGroup(group.groupKey)
            emitMessage("${group.displayName} silindi.")
        }
    }

    // --- Settings Actions ---
    fun saveNotionToken(token: String) {
        viewModelScope.launch {
            container.appPreferences.setNotionToken(token)
            container.appPreferences.resetNotionBaseline()
            emitMessage("Notion anahtarı güvenli olarak kaydedildi.")
        }
    }

    fun testNotionAndFetchUsers(token: String) {
        val effectiveToken = token.trim().ifBlank { settings.value.notionToken }
        if (effectiveToken.isBlank()) {
            emitMessage("Önce Notion Integration Token gir.")
            return
        }
        viewModelScope.launch {
            _isSyncingNotion.value = true
            try {
                container.appPreferences.setNotionToken(effectiveToken)
                val users = container.notionApiClient.fetchUsers(effectiveToken)
                _notionUsers.value = users
                if (users.isEmpty()) {
                    emitMessage("Bağlantı başarılı ama çalışma alanında kullanıcı bulunamadı.")
                } else {
                    emitMessage("Bağlantı başarılı! ${users.size} Notion kullanıcısı getirildi.")
                }
            } catch (e: Exception) {
                emitMessage("Notion bağlantı hatası: ${e.message}")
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
            container.appPreferences.setGeminiApiKey(apiKey)
            container.appPreferences.setGeminiModel(model)
            container.appPreferences.setAiEnabled(enabled)
            emitMessage("Hibrit analiz ayarları kaydedildi.")
        }
    }

    fun testGeminiConnection(apiKey: String, model: String) {
        val effectiveKey = apiKey.trim().ifBlank { settings.value.geminiApiKey }
        if (effectiveKey.isBlank()) {
            emitMessage("Test için önce Gemini API anahtarı gir.")
            return
        }
        viewModelScope.launch {
            _isTestingAi.value = true
            try {
                val res = container.geminiRestClient.testConnection(effectiveKey, model)
                res.onSuccess { emitMessage(it) }
                    .onFailure { emitMessage("Gemini testi başarısız: ${it.message}") }
            } finally {
                _isTestingAi.value = false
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
                emitMessage("Canlı arka plan takip servisi başlatıldı.")
            } else {
                MonitoringForegroundService.stop(app)
                emitMessage("Canlı takip servisi durduruldu (15 dk WorkManager devam eder).")
            }
        }
    }

    // --- Built-in Simulator / Live Test Lab ---
    fun sendSimulatedMessage(groupName: String, sender: String, text: String) {
        val cleanGroup = TurkishTextUtils.cleanGroupDisplayName(groupName).ifBlank { "Bilgisayarcılar Test" }
        val cleanSender = sender.trim().ifBlank { "Ahmet" }
        val cleanText = text.trim()
        if (cleanText.isBlank()) return

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val groupKey = TurkishTextUtils.normalizeGroupKey(cleanGroup)
            val parsed = ParsedWhatsAppMessage(
                groupKey = groupKey,
                groupDisplayName = cleanGroup,
                senderName = cleanSender,
                messageText = cleanText,
                timestampMillis = now,
                dedupKey = WhatsAppNotificationParser.buildDedupKey(groupKey, cleanSender, cleanText, now) + "|sim$now",
                packageName = "com.whatsapp"
            )
            val outcome = container.meetingIngestionCoordinator.ingestMessage(parsed, isSimulated = true, nowMillis = now)
            val engineTag = outcome.engineUsed ?: "-"
            val entry = "$cleanSender: \"$cleanText\" → ${outcome.status} [$engineTag]"
            _simulatorLog.value = (listOf(entry) + _simulatorLog.value).take(12)
            emitMessage(outcome.status)
        }
    }

    fun runScenarioDiscussionThenConfirm() {
        viewModelScope.launch {
            val groupName = "Bilgisayarcılar Test"
            val nowZdt = LocalDateTime.now(zoneId)
            val futureLabel1 = nowZdt.plusHours(2).format(DateTimeFormatter.ofPattern("HH:00"))
            val futureLabel2 = nowZdt.plusHours(3).format(DateTimeFormatter.ofPattern("HH:00"))
            sendSimulatedMessage(groupName, "Kerem", "Yarınki proje toplantısı $futureLabel1 mı olsun $futureLabel2 mü?")
            delay(1400)
            sendSimulatedMessage(groupName, "Ayşe", "Bana $futureLabel2 daha uygun, $futureLabel1'da dersim var.")
            delay(1400)
            sendSimulatedMessage(groupName, "Mehmet", "Tamam anlaştık yarın $futureLabel2 olsun, herkes katılsın.")
        }
    }

    fun runScenarioPastMeetingRejected() {
        sendSimulatedMessage("Bilgisayarcılar Test", "Ali", "Dünkü toplantı çok güzel geçti, sunumu bitirdik.")
    }

    fun runScenarioReschedule() {
        viewModelScope.launch {
            val nextTime = LocalDateTime.now(zoneId).plusHours(4).format(DateTimeFormatter.ofPattern("HH:00"))
            sendSimulatedMessage("Bilgisayarcılar Test", "Zeynep", "Pardon arkadaşlar toplantıyı yarın $nextTime'a aldık.")
        }
    }

    fun runScenarioCancel() {
        sendSimulatedMessage("Bilgisayarcılar Test", "Kerem", "Arkadaşlar toplantı iptal, bugün yapmıyoruz.")
    }

    fun clearSimulatorLog() {
        _simulatorLog.value = emptyList()
    }
}
