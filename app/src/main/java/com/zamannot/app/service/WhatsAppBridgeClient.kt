package com.zamannot.app.service

import com.zamannot.app.domain.TurkishTextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class BridgeStatusReport(
    val reachable: Boolean,
    val connected: Boolean,
    val userLabel: String = "",
    val latestSeq: Long = 0L,
    val bufferedCount: Int = 0,
    val message: String
)

data class BridgePollResult(
    val messages: List<ParsedWhatsAppMessage>,
    val latestSeq: Long,
    val connected: Boolean
)

class WhatsAppBridgeClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    suspend fun fetchStatus(rawBaseUrl: String, token: String): BridgeStatusReport = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
        if (baseUrl.isBlank()) {
            return@withContext BridgeStatusReport(false, false, message = "Köprü adresi (URL) boş.")
        }
        val req = Request.Builder()
            .url("$baseUrl/api/status")
            .addHeader("Authorization", "Bearer ${token.trim()}")
            .get()
            .build()
        try {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = when (resp.code) {
                        401, 403 -> "Köprü token'ı yanlış."
                        else -> "Köprü HTTP ${resp.code}"
                    }
                    return@withContext BridgeStatusReport(false, false, message = hint)
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val connected = obj["connected"]?.jsonPrimitive?.contentOrNull == "true"
                val userLabel = obj["user"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val latestSeq = obj["latestSeq"]?.jsonPrimitive?.longOrNull ?: 0L
                val buffered = obj["bufferedCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val msg = if (connected) {
                    "Bağlı ($userLabel) — Arşivli ve sessiz sohbetler dahil canlı izleniyor."
                } else {
                    "Köprü çalışıyor ama WhatsApp eşleştirilmemiş. Aşağıdan 8 haneli kodla bağla."
                }
                BridgeStatusReport(true, connected, userLabel, latestSeq, buffered, msg)
            }
        } catch (e: Exception) {
            BridgeStatusReport(false, false, message = "Köprüye ulaşılamadı: ${e.message ?: "bağlantı hatası"}")
        }
    }

    suspend fun requestPairingCode(rawBaseUrl: String, token: String, phoneNumber: String): Result<String> =
        withContext(Dispatchers.IO) {
            val baseUrl = normalizeBaseUrl(rawBaseUrl)
            val cleanPhone = phoneNumber.filter { it.isDigit() }
            if (baseUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("Köprü URL boş."))
            if (cleanPhone.length < 10) {
                return@withContext Result.failure(IllegalArgumentException("Telefon numarasını ülke koduyla gir (ör. 905551234567)."))
            }
            val payload = buildJsonObject { put("phoneNumber", cleanPhone) }
            val req = Request.Builder()
                .url("$baseUrl/api/pair")
                .addHeader("Authorization", "Bearer ${token.trim()}")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull() ?: "HTTP ${resp.code}"
                        return@withContext Result.failure(IOException(errMsg))
                    }
                    val obj = json.parseToJsonElement(body).jsonObject
                    val code = obj["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (code.isBlank()) {
                        Result.failure(IOException("Eşleştirme kodu alınamadı."))
                    } else {
                        Result.success(code)
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun pollMessages(rawBaseUrl: String, token: String, sinceSeq: Long): Result<BridgePollResult> =
        withContext(Dispatchers.IO) {
            val baseUrl = normalizeBaseUrl(rawBaseUrl)
            if (baseUrl.isBlank() || token.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Köprü ayarları eksik."))
            }
            val req = Request.Builder()
                .url("$baseUrl/api/messages?since=$sinceSeq")
                .addHeader("Authorization", "Bearer ${token.trim()}")
                .get()
                .build()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IOException("Köprü HTTP ${resp.code}"))
                    }
                    val root = json.parseToJsonElement(body).jsonObject
                    val connected = root["connected"]?.jsonPrimitive?.contentOrNull == "true"
                    val latestSeq = root["latestSeq"]?.jsonPrimitive?.longOrNull ?: sinceSeq
                    val items = root["messages"]?.jsonArray ?: JsonArray(emptyList())
                    val parsed = items.mapNotNull { el ->
                        val obj = el as? JsonObject ?: return@mapNotNull null
                        val chatName = TurkishTextUtils.cleanGroupDisplayName(
                            obj["groupName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        )
                        val sender = obj["senderName"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { chatName }
                        val text = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val ts = obj["timestampMillis"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
                        val isGroup = obj["isGroup"]?.jsonPrimitive?.contentOrNull != "false"
                        if (chatName.isBlank() || text.isBlank()) return@mapNotNull null
                        if (WhatsAppNotificationParser.isSystemOrSummaryMessage(text)) return@mapNotNull null
                        val groupKey = TurkishTextUtils.normalizeGroupKey(chatName)
                        ParsedWhatsAppMessage(
                            groupKey = groupKey,
                            groupDisplayName = chatName,
                            senderName = sender,
                            messageText = text,
                            timestampMillis = ts,
                            dedupKey = WhatsAppNotificationParser.buildDedupKey(groupKey, sender, text, ts),
                            packageName = "com.whatsapp.bridge",
                            isGroup = isGroup
                        )
                    }
                    Result.success(BridgePollResult(parsed, latestSeq, connected))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
