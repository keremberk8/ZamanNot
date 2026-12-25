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
    val notionNotifyAll: Boolean = false,
    val notionSyncIntervalMinutes: Int = 1,
    val notionBaselineInitialized: Boolean = false,
    val notionLastSyncMillis: Long = 0L,
    val notionLastSyncStatus: String = "",
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val aiEnabled: Boolean = true,
    val defaultAlarmLeadMinutes: Int = 15,
    val foregroundMonitoringEnabled: Boolean = false
) {
    val hasNotionToken: Boolean get() = notionToken.isNotBlank()
    val hasGeminiKey: Boolean get() = geminiApiKey.isNotBlank()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-helium"
        val SUPPORTED_GEMINI_MODELS = listOf("gemini-helium", "gemini-3.5-flash-lite")
        val DEFAULT_INTEREST_KEYWORDS = setOf("bilgisayarcılar", "bilgisayar", "yazılım")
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
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key_enc")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val DEFAULT_ALARM_LEAD = intPreferencesKey("default_alarm_lead_min")
        val FOREGROUND_MONITORING = booleanPreferencesKey("foreground_monitoring_enabled")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            notionToken = SecretCipher.decrypt(prefs[Keys.NOTION_TOKEN].orEmpty()),
            notionUserId = prefs[Keys.NOTION_USER_ID].orEmpty(),
            notionUserName = prefs[Keys.NOTION_USER_NAME].orEmpty(),
            notionUserEmail = prefs[Keys.NOTION_USER_EMAIL].orEmpty(),
            notionInterestKeywords = prefs[Keys.NOTION_KEYWORDS] ?: AppSettings.DEFAULT_INTEREST_KEYWORDS,
            notionNotifyAll = prefs[Keys.NOTION_NOTIFY_ALL] ?: false,
            notionSyncIntervalMinutes = prefs[Keys.NOTION_SYNC_INTERVAL] ?: 1,
            notionBaselineInitialized = prefs[Keys.NOTION_BASELINE_INIT] ?: false,
            notionLastSyncMillis = prefs[Keys.NOTION_LAST_SYNC] ?: 0L,
            notionLastSyncStatus = prefs[Keys.NOTION_LAST_SYNC_STATUS].orEmpty(),
            geminiApiKey = SecretCipher.decrypt(prefs[Keys.GEMINI_API_KEY].orEmpty()),
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: AppSettings.DEFAULT_GEMINI_MODEL,
            aiEnabled = prefs[Keys.AI_ENABLED] ?: true,
            defaultAlarmLeadMinutes = prefs[Keys.DEFAULT_ALARM_LEAD] ?: 15,
            foregroundMonitoringEnabled = prefs[Keys.FOREGROUND_MONITORING] ?: false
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

    suspend fun setForegroundMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FOREGROUND_MONITORING] = enabled
        }
    }
}
