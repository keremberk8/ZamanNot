package com.zamannot.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "zamannot_prefs")

data class AppSettings(
    val notionToken: String = "",
    val notionUserId: String = "",
    val notionUserName: String = "",
    val notionUserEmail: String = "",
    val notionInterestKeywords: Set<String> = DEFAULT_INTEREST_KEYWORDS,
    val notionNotifyAll: Boolean = true,
    val notionSyncIntervalMinutes: Int = 1,
    val notionBaselineInitialized: Boolean = false,
    val notionLastSyncMillis: Long = 0L,
    val notionLastSyncStatus: String = "",
    val notionDeadlineReminderMinutes: Int = 120,
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val aiEnabled: Boolean = false,
    val defaultAlarmLeadMinutes: Int = 15,
    val autoReminderEnabled: Boolean = true,
    val foregroundMonitoringEnabled: Boolean = false,
    val whatsAppTrackAll: Boolean = true,
    val whatsAppKeywords: Set<String> = DEFAULT_WHATSAPP_KEYWORDS,
    val whatsAppGlobalEnabledAtMillis: Long = 0L,
    val dailyBriefingEnabled: Boolean = true,
    val dailyBriefingHour: Int = 8,
    val dailyBriefingMinute: Int = 30,
    val whatsAppBridgeUrl: String = "",
    val whatsAppBridgeToken: String = "",
    val whatsAppBridgeEnabled: Boolean = false,
    val whatsAppBridgeLastSeq: Long = 0L,
    val whatsAppBridgeLastStatus: String = ""
) {
    val hasNotionToken: Boolean get() = notionToken.isNotBlank()
    val hasGeminiKey: Boolean get() = geminiApiKey.isNotBlank()
    val isAiActive: Boolean get() = aiEnabled && hasGeminiKey
    val isBridgeConfigured: Boolean get() = whatsAppBridgeUrl.isNotBlank() && whatsAppBridgeToken.isNotBlank()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-helium"
        val SUPPORTED_GEMINI_MODELS = listOf("gemini-helium", "gemini-3.5-flash-lite")
        val DEFAULT_INTEREST_KEYWORDS = setOf("bilgisayarcılar", "bilgisayar", "yazılım")
        val DEFAULT_WHATSAPP_KEYWORDS = setOf(
            "toplantı",
            "meeting",
            "buluşma",
            "görüşme",
            "sunum",
            "etkinlik",
            "ders",
            "etüt",
            "zoom",
            "meet",
            "discord",
            "teams",
            "toplanalım",
            "toplanıyoruz",
            "yayın",
            "seminer",
            "webinar",
            "proje",
            "sprint",
            "daily",
            "standup",
            "call",
            "çağrı",
            "sınav",
            "vize",
            "final",
            "quiz",
            "ödev",
            "teslim",
            "deadline",
            "mülakat",
            "staj",
            "workshop",
            "atölye",
            "çalışma",
            "prova",
            "randevu",
            "halı saha",
            "konferans",
            "hackathon"
        )
    }
}

class AppPreferences(private val context: Context) {

    private object Keys {
        val NOTION_TOKEN = stringPreferencesKey("notion_token_enc")
        val NOTION_USER_ID = stringPreferencesKey("notion_user_id")
        val NOTION_USER_NAME = stringPreferencesKey("notion_user_name")
        val NOTION_USER_EMAIL = stringPreferencesKey("notion_user_email")
        val NOTION_KEYWORDS = stringSetPreferencesKey("notion_keywords")
        val NOTION_NOTIFY_ALL = booleanPreferencesKey("notion_notify_all")
        val NOTION_SYNC_INTERVAL = intPreferencesKey("notion_sync_interval_min")
        val NOTION_BASELINE_INIT = booleanPreferencesKey("notion_baseline_init")
        val NOTION_LAST_SYNC = longPreferencesKey("notion_last_sync_ms")
        val NOTION_LAST_SYNC_STATUS = stringPreferencesKey("notion_last_sync_status")
        val NOTION_DEADLINE_REMINDER_MIN = intPreferencesKey("notion_deadline_reminder_min")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key_enc")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val DEFAULT_ALARM_LEAD = intPreferencesKey("default_alarm_lead_min")
        val AUTO_REMINDER = booleanPreferencesKey("auto_reminder_enabled")
        val FOREGROUND_MONITORING = booleanPreferencesKey("foreground_monitoring_enabled")
        val WHATSAPP_TRACK_ALL = booleanPreferencesKey("whatsapp_track_all")
        val WHATSAPP_KEYWORDS = stringSetPreferencesKey("whatsapp_keywords")
        val WHATSAPP_GLOBAL_ENABLED_AT = longPreferencesKey("whatsapp_global_enabled_at_ms")
        val DAILY_BRIEFING_ENABLED = booleanPreferencesKey("daily_briefing_enabled")
        val DAILY_BRIEFING_HOUR = intPreferencesKey("daily_briefing_hour")
        val DAILY_BRIEFING_MINUTE = intPreferencesKey("daily_briefing_minute")
        val WHATSAPP_BRIDGE_URL = stringPreferencesKey("whatsapp_bridge_url")
        val WHATSAPP_BRIDGE_TOKEN = stringPreferencesKey("whatsapp_bridge_token_enc")
        val WHATSAPP_BRIDGE_ENABLED = booleanPreferencesKey("whatsapp_bridge_enabled")
        val WHATSAPP_BRIDGE_LAST_SEQ = longPreferencesKey("whatsapp_bridge_last_seq")
        val WHATSAPP_BRIDGE_LAST_STATUS = stringPreferencesKey("whatsapp_bridge_last_status")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val decryptedGeminiKey = SecretCipher.decrypt(prefs[Keys.GEMINI_API_KEY].orEmpty())
        AppSettings(
            notionToken = SecretCipher.decrypt(prefs[Keys.NOTION_TOKEN].orEmpty()),
            notionUserId = prefs[Keys.NOTION_USER_ID].orEmpty(),
            notionUserName = prefs[Keys.NOTION_USER_NAME].orEmpty(),
            notionUserEmail = prefs[Keys.NOTION_USER_EMAIL].orEmpty(),
            notionInterestKeywords = prefs[Keys.NOTION_KEYWORDS] ?: AppSettings.DEFAULT_INTEREST_KEYWORDS,
            notionNotifyAll = prefs[Keys.NOTION_NOTIFY_ALL] ?: true,
            notionSyncIntervalMinutes = prefs[Keys.NOTION_SYNC_INTERVAL] ?: 1,
            notionBaselineInitialized = prefs[Keys.NOTION_BASELINE_INIT] ?: false,
            notionLastSyncMillis = prefs[Keys.NOTION_LAST_SYNC] ?: 0L,
            notionLastSyncStatus = prefs[Keys.NOTION_LAST_SYNC_STATUS].orEmpty(),
            notionDeadlineReminderMinutes = prefs[Keys.NOTION_DEADLINE_REMINDER_MIN] ?: 120,
            geminiApiKey = decryptedGeminiKey,
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: AppSettings.DEFAULT_GEMINI_MODEL,
            aiEnabled = prefs[Keys.AI_ENABLED] ?: decryptedGeminiKey.isNotBlank(),
            defaultAlarmLeadMinutes = prefs[Keys.DEFAULT_ALARM_LEAD] ?: 15,
            autoReminderEnabled = prefs[Keys.AUTO_REMINDER] ?: true,
            foregroundMonitoringEnabled = prefs[Keys.FOREGROUND_MONITORING] ?: false,
            whatsAppTrackAll = prefs[Keys.WHATSAPP_TRACK_ALL] ?: true,
            whatsAppKeywords = prefs[Keys.WHATSAPP_KEYWORDS] ?: AppSettings.DEFAULT_WHATSAPP_KEYWORDS,
            whatsAppGlobalEnabledAtMillis = prefs[Keys.WHATSAPP_GLOBAL_ENABLED_AT] ?: 0L,
            dailyBriefingEnabled = prefs[Keys.DAILY_BRIEFING_ENABLED] ?: true,
            dailyBriefingHour = prefs[Keys.DAILY_BRIEFING_HOUR] ?: 8,
            dailyBriefingMinute = prefs[Keys.DAILY_BRIEFING_MINUTE] ?: 30,
            whatsAppBridgeUrl = prefs[Keys.WHATSAPP_BRIDGE_URL].orEmpty(),
            whatsAppBridgeToken = SecretCipher.decrypt(prefs[Keys.WHATSAPP_BRIDGE_TOKEN].orEmpty()),
            whatsAppBridgeEnabled = prefs[Keys.WHATSAPP_BRIDGE_ENABLED] ?: false,
            whatsAppBridgeLastSeq = prefs[Keys.WHATSAPP_BRIDGE_LAST_SEQ] ?: 0L,
            whatsAppBridgeLastStatus = prefs[Keys.WHATSAPP_BRIDGE_LAST_STATUS].orEmpty()
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setNotionToken(token: String) {
        val trimmed = token.trim()
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_TOKEN] = SecretCipher.encrypt(trimmed)
        }
    }

    suspend fun setNotionUser(id: String, name: String, email: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_USER_ID] = id.trim()
            prefs[Keys.NOTION_USER_NAME] = name.trim()
            prefs[Keys.NOTION_USER_EMAIL] = email.trim()
        }
    }

    suspend fun setNotionInterestKeywords(keywords: Set<String>) {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_KEYWORDS] = cleaned
        }
    }

    suspend fun setNotionNotifyAll(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_NOTIFY_ALL] = enabled
        }
    }

    suspend fun setNotionSyncIntervalMinutes(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_SYNC_INTERVAL] = minutes.coerceIn(1, 60)
        }
    }

    suspend fun setNotionDeadlineReminderMinutes(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_DEADLINE_REMINDER_MIN] = minutes.coerceIn(0, 10080)
        }
    }

    suspend fun markNotionSyncResult(
        baselineInitialized: Boolean,
        timestampMillis: Long,
        statusMessage: String
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_BASELINE_INIT] = baselineInitialized
            prefs[Keys.NOTION_LAST_SYNC] = timestampMillis
            prefs[Keys.NOTION_LAST_SYNC_STATUS] = statusMessage
        }
    }

    suspend fun resetNotionBaseline() {
        context.dataStore.edit { prefs ->
            prefs[Keys.NOTION_BASELINE_INIT] = false
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_API_KEY] = SecretCipher.encrypt(trimmed)
            prefs[Keys.AI_ENABLED] = trimmed.isNotEmpty()
        }
    }

    suspend fun setGeminiModel(model: String) {
        val validModel = if (model in AppSettings.SUPPORTED_GEMINI_MODELS) {
            model
        } else {
            AppSettings.DEFAULT_GEMINI_MODEL
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL] = validModel
        }
    }

    suspend fun setAiEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AI_ENABLED] = enabled
        }
    }

    suspend fun setDefaultAlarmLeadMinutes(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_ALARM_LEAD] = minutes
        }
    }

    suspend fun setAutoReminderEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_REMINDER] = enabled
        }
    }

    suspend fun setForegroundMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FOREGROUND_MONITORING] = enabled
        }
    }

    suspend fun setWhatsAppTrackAll(enabled: Boolean, nowMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val wasEnabled = prefs[Keys.WHATSAPP_TRACK_ALL] ?: true
            prefs[Keys.WHATSAPP_TRACK_ALL] = enabled
            if (enabled && (!wasEnabled || (prefs[Keys.WHATSAPP_GLOBAL_ENABLED_AT] ?: 0L) <= 0L)) {
                prefs[Keys.WHATSAPP_GLOBAL_ENABLED_AT] = nowMillis
            }
        }
    }

    suspend fun setWhatsAppKeywords(keywords: Set<String>) {
        val cleaned = keywords.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        context.dataStore.edit { prefs ->
            prefs[Keys.WHATSAPP_KEYWORDS] = cleaned
        }
    }

    suspend fun resetWhatsAppKeywordsToDefaults() {
        context.dataStore.edit { prefs ->
            prefs[Keys.WHATSAPP_KEYWORDS] = AppSettings.DEFAULT_WHATSAPP_KEYWORDS
        }
    }

    suspend fun ensureGlobalEnabledTimestamp(nowMillis: Long = System.currentTimeMillis()): Long {
        var resolved = nowMillis
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.WHATSAPP_GLOBAL_ENABLED_AT] ?: 0L
            if (existing > 0L) {
                resolved = existing
            } else {
                prefs[Keys.WHATSAPP_GLOBAL_ENABLED_AT] = nowMillis
                resolved = nowMillis
            }
        }
        return resolved
    }

    suspend fun setDailyBriefing(enabled: Boolean, hour: Int, minute: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DAILY_BRIEFING_ENABLED] = enabled
            prefs[Keys.DAILY_BRIEFING_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.DAILY_BRIEFING_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setWhatsAppBridgeConfig(url: String, token: String, enabled: Boolean) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanToken = token.trim()
        context.dataStore.edit { prefs ->
            prefs[Keys.WHATSAPP_BRIDGE_URL] = cleanUrl
            prefs[Keys.WHATSAPP_BRIDGE_TOKEN] = SecretCipher.encrypt(cleanToken)
            prefs[Keys.WHATSAPP_BRIDGE_ENABLED] = enabled
        }
    }

    suspend fun setWhatsAppBridgeSyncState(lastSeq: Long, statusMessage: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WHATSAPP_BRIDGE_LAST_SEQ] = lastSeq.coerceAtLeast(0L)
            prefs[Keys.WHATSAPP_BRIDGE_LAST_STATUS] = statusMessage
        }
    }
}
