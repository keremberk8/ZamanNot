package com.zamannot.app.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

interface AiMeetingAnalyzer {
    suspend fun analyze(
        apiKey: String,
        model: String,
        groupDisplayName: String,
        messages: List<AnalyzerMessage>,
        activeMeeting: ActiveMeetingContext?,
        nowMillis: Long,
        customKeywords: Set<String> = emptySet()
    ): MeetingAnalysisResult?
}

class GeminiHttpException(
    val statusCode: Int,
    val rawBody: String
) : IOException("Gemini API HTTP $statusCode: ${rawBody.take(240)}")

class GeminiRestClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val primaryEndpoint: String = DEFAULT_PRIMARY_ENDPOINT,
    private val fallbackEndpoint: String = DEFAULT_FALLBACK_ENDPOINT
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    companion object {
        const val DEFAULT_PRIMARY_ENDPOINT = "https://generativelanguage.googleapis.com/v1/interactions"
        const val DEFAULT_FALLBACK_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    }

    suspend fun callStructured(
        apiKey: String,
        model: String,
        systemInstruction: String,
        inputText: String,
        responseSchema: JsonObject
    ): String = withContext(Dispatchers.IO) {
        val bodyString = buildJsonObject {
            put("model", model)
            put("store", false)
            put("system_instruction", systemInstruction)
            put("input", inputText)
            put(
                "response_format",
                buildJsonObject {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", responseSchema)
                }
            )
        }.toString()

        try {
            executePost(primaryEndpoint, apiKey, bodyString)
        } catch (e: GeminiHttpException) {
            if (e.statusCode == 404 && fallbackEndpoint.isNotBlank() && fallbackEndpoint != primaryEndpoint) {
                executePost(fallbackEndpoint, apiKey, bodyString)
            } else {
                throw e
            }
        }
    }

    private fun executePost(endpointUrl: String, apiKey: String, bodyString: String): String {
        val request = Request.Builder()
            .url(endpointUrl)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(bodyString.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw GeminiHttpException(response.code, rawBody)
            }
            return extractModelOutputText(rawBody)
        }
    }

    internal fun formatConnectionError(error: Throwable, model: String): String {
        return when (error) {
            is GeminiHttpException -> when (error.statusCode) {
                400, 401, 403 ->
                    "Geçersiz veya yetkisiz Gemini API anahtarı (HTTP ${error.statusCode}). Anahtarınızı kontrol edin."
                404 ->
                    "Gemini modeli ($model) bulunamadı (HTTP 404). Farklı bir model seçin."
                429 ->
                    "Gemini API kota veya istek limiti doldu (HTTP 429). Kısa süre sonra tekrar deneyin."
                in 500..599 ->
                    "Gemini sunucusu geçici olarak yanıt vermiyor (HTTP ${error.statusCode})."
                else ->
                    "Gemini API hatası (HTTP ${error.statusCode})."
            }
            is java.net.SocketTimeoutException ->
                "Gemini API bağlantısı zaman aşımına uğradı. İnternet bağlantınızı kontrol edin."
            is java.net.UnknownHostException, is java.net.ConnectException ->
                "İnternet bağlantısı kurulamadı. Ağınızı kontrol edip tekrar deneyin."
            is IOException ->
                error.message?.takeIf { it.isNotBlank() }?.let { "Bağlantı/ağ hatası: $it" }
                    ?: "İnternet bağlantısı veya ağ hatası oluştu."
            else ->
                error.message?.takeIf { it.isNotBlank() } ?: "Bilinmeyen Gemini bağlantı hatası."
        }
    }

    internal fun extractModelOutputText(rawResponse: String): String {
        val root = json.parseToJsonElement(rawResponse).jsonObject
        // Modern Interactions API v1 / v1beta: steps[] with trailing model_output step(s)
        val steps = root["steps"]?.jsonArray
        if (steps != null) {
            val collected = mutableListOf<String>()
            var startedTrailing = false
            for (i in steps.indices.reversed()) {
                val step = steps[i] as? JsonObject ?: continue
                val type = step["type"]?.jsonPrimitive?.contentOrNull
                if (type == "model_output") {
                    startedTrailing = true
                    val contentArr = step["content"]?.jsonArray ?: continue
                    val stepText = buildString {
                        for (item in contentArr) {
                            val itemObj = item as? JsonObject ?: continue
                            if (itemObj["type"]?.jsonPrimitive?.contentOrNull == "text") {
                                append(itemObj["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                            }
                        }
                    }
                    if (stepText.isNotEmpty()) collected.add(stepText)
                } else if (startedTrailing) {
                    break
                }
            }
            if (collected.isNotEmpty()) {
                return collected.asReversed().joinToString("")
            }
        }

        // Fallback if output_text or outputs array is present
        root["output_text"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) return it }
        val outputs = root["outputs"]?.jsonArray
        if (outputs != null) {
            val text = outputs.mapNotNull { el ->
                (el as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("")
            if (text.isNotBlank()) return text
        }

        throw IOException("Gemini yanıtında metin çıktısı bulunamadı.")
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> {
        if (apiKey.isBlank()) {
            return Result.failure(IllegalArgumentException("Gemini API anahtarı boş. Lütfen geçerli bir anahtar girin."))
        }
        return try {
            val schema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put("ok", buildJsonObject { put("type", "boolean") })
                        put("message", buildJsonObject { put("type", "string") })
                    }
                )
                put("required", buildJsonArray { add(JsonPrimitive("ok")); add(JsonPrimitive("message")) })
            }
            val resultJson = callStructured(
                apiKey = apiKey,
                model = model,
                systemInstruction = "Kısa JSON yanıt ver.",
                inputText = "Bağlantı testi yapılıyor. ok=true ve message='Hazır' döndür.",
                responseSchema = schema
            )
            val parsed = json.parseToJsonElement(resultJson).jsonObject
            val ok = parsed["ok"]?.jsonPrimitive?.contentOrNull == "true"
            val msg = parsed["message"]?.jsonPrimitive?.contentOrNull ?: "Hazır"
            if (ok) Result.success("Gemini ($model) bağlı: $msg")
            else Result.failure(IllegalStateException("Beklenmeyen yanıt: $resultJson"))
        } catch (e: Exception) {
            Result.failure(IOException(formatConnectionError(e, model), e))
        }
    }

    suspend fun evaluateNotionTasksSemantic(
        apiKey: String,
        model: String,
        userName: String,
        keywords: Set<String>,
        candidates: List<Pair<String, String>>
    ): Map<String, String> {
        if (candidates.isEmpty() || (userName.isBlank() && keywords.isEmpty())) return emptyMap()
        return try {
            val schema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "matches",
                            buildJsonObject {
                                put("type", "array")
                                put(
                                    "items",
                                    buildJsonObject {
                                        put("type", "object")
                                        put(
                                            "properties",
                                            buildJsonObject {
                                                put("id", buildJsonObject { put("type", "string") })
                                                put("relevant", buildJsonObject { put("type", "boolean") })
                                                put("reason", buildJsonObject { put("type", "string") })
                                            }
                                        )
                                        put(
                                            "required",
                                            buildJsonArray {
                                                add(JsonPrimitive("id"))
                                                add(JsonPrimitive("relevant"))
                                                add(JsonPrimitive("reason"))
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                )
                put("required", buildJsonArray { add(JsonPrimitive("matches")) })
            }

            val itemsText = candidates.take(15).joinToString("\n") { (id, desc) ->
                "- ID=$id | $desc"
            }
            val input = """
                Kullanıcı adı: ${userName.ifBlank { "Belirtilmedi" }}
                İlgi alanları: ${keywords.joinToString(", ").ifBlank { "Belirtilmedi" }}
                
                Aşağıdaki Notion görevlerinden hangileri doğrudan bu kullanıcıyla veya ilgi alanlarıyla (ör. bilgisayarcılar / yazılım / IT ekibi gibi anlamsal olarak yakın konular) alakalıdır?
                Sadece gerçekten ilgili olanları relevant=true yap ve kısa Türkçe sebep yaz.
                
                Görevler:
                $itemsText
            """.trimIndent()

            val response = callStructured(
                apiKey = apiKey,
                model = model,
                systemInstruction = "Sen bir Notion görev filtreleme asistanısın. Sadece istenen JSON şemasını döndür.",
                inputText = input,
                responseSchema = schema
            )
            val root = json.parseToJsonElement(response).jsonObject
            val matches = root["matches"]?.jsonArray ?: JsonArray(emptyList())
            val out = mutableMapOf<String, String>()
            for (item in matches) {
                val obj = item as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                val rel = obj["relevant"]?.jsonPrimitive?.contentOrNull == "true"
                val reason = obj["reason"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "İlgi alanıyla eşleşti" }
                if (rel) out[id] = reason
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }
}

class GeminiMeetingAnalyzer(
    private val client: GeminiRestClient = GeminiRestClient(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }
) : AiMeetingAnalyzer {

    private val displayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    // The weekday lets the model resolve "cuma" / "haftaya salı" without calendar arithmetic
    private val isoFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx EEEE", TurkishTextUtils.TR_LOCALE)

    private val meetingSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put(
            "properties",
            buildJsonObject {
                put(
                    "status",
                    buildJsonObject {
                        put("type", "string")
                        put(
                            "enum",
                            buildJsonArray {
                                add(JsonPrimitive("NONE"))
                                add(JsonPrimitive("DISCUSSING"))
                                add(JsonPrimitive("CONFIRMED"))
                                add(JsonPrimitive("CANCELLED"))
                            }
                        )
                    }
                )
                put("title", buildJsonObject { put("type", "string") })
                put(
                    "candidate_times",
                    buildJsonObject {
                        put("type", "array")
                        put("items", buildJsonObject { put("type", "string") })
                    }
                )
                put("confirmed_iso_datetime", buildJsonObject { put("type", "string") })
                put("note_summary", buildJsonObject { put("type", "string") })
                put("source_message_index", buildJsonObject { put("type", "integer") })
                put("is_reschedule", buildJsonObject { put("type", "boolean") })
            }
        )
        put(
            "required",
            buildJsonArray {
                add(JsonPrimitive("status"))
                add(JsonPrimitive("title"))
                add(JsonPrimitive("candidate_times"))
                add(JsonPrimitive("confirmed_iso_datetime"))
                add(JsonPrimitive("note_summary"))
                add(JsonPrimitive("source_message_index"))
                add(JsonPrimitive("is_reschedule"))
            }
        )
    }

    override suspend fun analyze(
        apiKey: String,
        model: String,
        groupDisplayName: String,
        messages: List<AnalyzerMessage>,
        activeMeeting: ActiveMeetingContext?,
        nowMillis: Long,
        customKeywords: Set<String>
    ): MeetingAnalysisResult? {
        if (messages.isEmpty()) return null
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val cleanedKeywords = customKeywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val keywordLine = if (cleanedKeywords.isNotEmpty()) {
            "9. Kullanıcının özel takip anahtar kelimeleri: ${cleanedKeywords.joinToString(", ")}. Bu kelimelerden biriyle ilgili gelecek tarihli plan/sınav/etkinlik/teslim saatlerini de tespit et."
        } else {
            ""
        }
        val systemInstruction = """
            Sen WhatsApp grup ve birebir sohbet mesajlarını analiz eden bir Türkçe toplantı ve etkinlik takip asistanısın.
            Kurallar:
            1. Şu anki tarih ve saat: ${nowZdt.format(isoFormatter)} (Saat dilimi: ${zoneId.id}).
            2. Geçmişte kalmış toplantıları ("dünkü toplantı", "geçen hafta", "yaptık bitti") veya geçmiş saatleri KESİNLİKLE yoksay -> status="NONE".
            3. Konuşmada saat henüz öneriliyor, soruluyor veya tartışılıyorsa ("15:00 mı 17:00 mi?", "kaçta yapalım?", "uygun mu?") -> status="DISCUSSING", candidate_times listesini doldur, confirmed_iso_datetime="" bırak.
            4. Bir saat açıkça kararlaştırıldıysa / kesinleştiyse ("tamam 17:00 olsun", "anlaştık akşam 8'de", "yarın 14:30'da toplantı var") -> status="CONFIRMED", confirmed_iso_datetime alanını ISO-8601 offset'li tarih/saat olarak doldur (ör. 2026-12-26T17:00:00+03:00).
            5. Mevcut kesinleşmiş bir toplantının saati değiştiriliyorsa status="CONFIRMED" ve is_reschedule=true yap.
            6. Mevcut toplantı iptal edildiyse status="CANCELLED" yap.
            7. source_message_index alanı, kararı/saati bildiren GERÇEK mesajın 0-tabanlı indeksidir.
            8. Toplantıyla veya etkinlik saatiyle ilgisi olmayan normal sohbetler -> status="NONE".
            10. "yarın", "bugün", "cuma" gibi göreli ifadeleri, geçtiği MESAJIN kendi tarihine göre hesapla (şu anki zamana göre değil). "2 ay sonra 22'de" iki ay sonraki ayın 22'sidir. Saat söylenmediyse saat UYDURMA, status="NONE" döndür.
            11. "toplantı" kelimesi geçmese de gün ve saati belli ortak planları (maç, yemek, yolculuk, doktor, "yarın 8'de bizde") tespit et. Kişinin sadece kendi gününü anlatması ("5'te çıkıyorum") plan DEĞİLDİR.
            12. Sohbette birden çok plan olabilir; yalnızca SON mesajın ilgilendiği planı döndür. Son mesaj hiçbir planı değiştirmiyorsa status="NONE".
            $keywordLine
        """.trimIndent()

        val messageLines = messages.mapIndexed { idx, msg ->
            val timeStr = Instant.ofEpochMilli(msg.timestampMillis).atZone(zoneId).format(isoFormatter)
            "[$idx] ($timeStr) ${msg.sender}: ${msg.text}"
        }.joinToString("\n")

        val activeInfo = if (activeMeeting != null) {
            "Aktif toplantı: başlık='${activeMeeting.title}', durum=${activeMeeting.status.name}, zamanı=${activeMeeting.meetingTimeMillis?.let { Instant.ofEpochMilli(it).atZone(zoneId).format(isoFormatter) } ?: "belli değil"}${if (activeMeeting.isAllDay) " (sadece gün belli, saat bilinmiyor)" else ""}, aday_saatler=${activeMeeting.candidateTimes}"
        } else {
            "Aktif toplantı yok."
        }

        val inputText = """
            Sohbet: $groupDisplayName
            $activeInfo
            
            Son mesajlar:
            $messageLines
        """.trimIndent()

        val rawJson = client.callStructured(
            apiKey = apiKey,
            model = model,
            systemInstruction = systemInstruction,
            inputText = inputText,
            responseSchema = meetingSchema
        )

        val obj = json.parseToJsonElement(rawJson).jsonObject
        val statusStr = obj["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "NONE"
        if (statusStr == "NONE") return null

        val status = MeetingStatus.fromStringOrNull(statusStr) ?: return null
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Toplantı" }
        val candidates = obj["candidate_times"]?.jsonArray?.mapNotNull {
            it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() }
        }.orEmpty()
        val isoStr = obj["confirmed_iso_datetime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val noteSummary = obj["note_summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawIndex = obj["source_message_index"]?.jsonPrimitive?.intOrNull ?: messages.lastIndex
        val safeIndex = rawIndex.coerceIn(0, messages.lastIndex)
        val sourceMsg = messages[safeIndex]
        val isReschedule = obj["is_reschedule"]?.jsonPrimitive?.contentOrNull == "true"

        val confirmedMillis = if (status == MeetingStatus.CONFIRMED) {
            val parsedMillis = parseIsoToMillis(isoStr) ?: return null
            // Hard future guard: never allow past confirmed times even from AI
            if (parsedMillis <= nowMillis - 60_000L) return null
            parsedMillis
        } else {
            activeMeeting?.meetingTimeMillis
        }

        val trail = messages.takeLast(6).map { msg ->
            val t = Instant.ofEpochMilli(msg.timestampMillis).atZone(zoneId).format(displayTimeFormatter)
            "[$t] ${msg.sender}: ${msg.text}"
        }

        val extractedMeetingUrl = messages.asReversed()
            .firstNotNullOfOrNull { TurkishTextUtils.extractMeetingUrl(it.text) }

        return MeetingAnalysisResult(
            status = status,
            title = title,
            candidateTimes = candidates,
            confirmedTimeMillis = confirmedMillis,
            noteSummary = noteSummary.ifBlank {
                when (status) {
                    MeetingStatus.DISCUSSING -> "Tartışılan saatler: ${candidates.joinToString(", ")}"
                    MeetingStatus.CONFIRMED -> "$groupDisplayName · $title kesinleşti."
                    MeetingStatus.CANCELLED -> "$groupDisplayName · $title iptal edildi."
                    MeetingStatus.EXPIRED -> ""
                }
            },
            sourceSender = sourceMsg.sender,
            sourceMessageText = sourceMsg.text,
            sourceMessageTimeMillis = sourceMsg.timestampMillis,
            discussionTrail = trail,
            engine = AnalysisEngine.GEMINI_AI,
            isReschedule = isReschedule,
            meetingUrl = extractedMeetingUrl
        )
    }

    private fun parseIsoToMillis(iso: String): Long? {
        if (iso.isBlank()) return null
        return try {
            OffsetDateTime.parse(iso).toInstant().toEpochMilli()
        } catch (_: Exception) {
            try {
                LocalDateTime.parse(iso).atZone(zoneId).toInstant().toEpochMilli()
            } catch (_: Exception) {
                try {
                    ZonedDateTime.parse(iso).toInstant().toEpochMilli()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}
