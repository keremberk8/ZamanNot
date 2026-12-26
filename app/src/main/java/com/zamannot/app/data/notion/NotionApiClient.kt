package com.zamannot.app.data.notion

import com.zamannot.app.domain.NotionCandidateTask
import com.zamannot.app.domain.NotionUserInfo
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
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

data class NotionConnectionReport(
    val success: Boolean,
    val databaseNames: List<String>,
    val pageCount: Int,
    val users: List<NotionUserInfo>,
    val message: String
)

class NotionApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val baseUrl = "https://api.notion.com/v1"
    private val notionVersion = "2022-06-28"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(token: String): NotionConnectionReport = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) {
            return@withContext NotionConnectionReport(
                success = false,
                databaseNames = emptyList(),
                pageCount = 0,
                users = emptyList(),
                message = "Notion entegrasyon anahtarı (token) boş."
            )
        }

        try {
            val payload = buildJsonObject {
                put("page_size", 25)
                put(
                    "sort",
                    buildJsonObject {
                        put("direction", "descending")
                        put("timestamp", "last_edited_time")
                    }
                )
            }
            val searchRoot = postSearch(cleanToken, payload)
            val results = searchRoot["results"]?.jsonArray ?: JsonArray(emptyList())
            val databaseNames = mutableListOf<String>()
            var pageCount = 0

            for (el in results) {
                val obj = el as? JsonObject ?: continue
                when (obj["object"]?.jsonPrimitive?.contentOrNull) {
                    "database" -> {
                        val archived = obj["archived"]?.jsonPrimitive?.contentOrNull == "true"
                        if (!archived) {
                            val title = readRichTextArray(obj["title"]?.jsonArray)
                            if (title.isNotBlank()) databaseNames.add(title)
                        }
                    }
                    "page" -> {
                        val archived = obj["archived"]?.jsonPrimitive?.contentOrNull == "true"
                        if (!archived) pageCount++
                    }
                }
            }

            // If no database appeared in the latest 25 mixed items, check databases explicitly once
            if (databaseNames.isEmpty()) {
                val dbOnlyPayload = buildJsonObject {
                    put("filter", buildJsonObject { put("property", "object"); put("value", "database") })
                    put("page_size", 25)
                }
                val dbRoot = runCatching { postSearch(cleanToken, dbOnlyPayload) }.getOrNull()
                val dbResults = dbRoot?.get("results")?.jsonArray ?: JsonArray(emptyList())
                for (el in dbResults) {
                    val obj = el as? JsonObject ?: continue
                    val archived = obj["archived"]?.jsonPrimitive?.contentOrNull == "true"
                    if (!archived) {
                        val title = readRichTextArray(obj["title"]?.jsonArray)
                        if (title.isNotBlank()) databaseNames.add(title)
                    }
                }
            }

            val distinctDbNames = databaseNames.distinct()

            // Optional user list call: integrations without "Read user information" return 403
            val usersResult = runCatching { fetchUsers(cleanToken) }
            val users = usersResult.getOrDefault(emptyList())
            val usersNote = if (usersResult.isFailure) {
                " Kullanıcı listesi izni kapalı (isteğe bağlı)."
            } else {
                ""
            }

            val message = when {
                distinctDbNames.isEmpty() && pageCount == 0 ->
                    "Bağlantı başarılı ancak henüz paylaşılan veritabanı/sayfa yok. Notion'da ilgili veritabanında (⋯) → Connections menüsünden bu entegrasyonu ekleyin.$usersNote"
                distinctDbNames.isEmpty() ->
                    "Bağlantı başarılı ($pageCount sayfa görüldü), ancak henüz bağlı bir veritabanı yok. Notion'da veritabanını (⋯) → Connections menüsünden paylaşın.$usersNote"
                else -> {
                    val preview = distinctDbNames.take(4).joinToString(", ")
                    val suffix = if (distinctDbNames.size > 4) " (+${distinctDbNames.size - 4})" else ""
                    "Bağlantı başarılı! ${distinctDbNames.size} veritabanı bağlı: $preview$suffix · $pageCount sayfa.$usersNote"
                }
            }

            NotionConnectionReport(
                success = true,
                databaseNames = distinctDbNames,
                pageCount = pageCount,
                users = users,
                message = message
            )
        } catch (e: Exception) {
            NotionConnectionReport(
                success = false,
                databaseNames = emptyList(),
                pageCount = 0,
                users = emptyList(),
                message = "Notion bağlantısı başarısız: ${e.message ?: "Bilinmeyen hata"}"
            )
        }
    }

    suspend fun fetchUsers(token: String): List<NotionUserInfo> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/users")
            .addHeader("Authorization", "Bearer ${token.trim()}")
            .addHeader("Notion-Version", notionVersion)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Notion /users HTTP ${response.code}: ${extractErrorMessage(body)}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            val results = root["results"]?.jsonArray ?: JsonArray(emptyList())
            results.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val type = obj["type"]?.jsonPrimitive?.contentOrNull
                if (type == "bot") return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "İsimsiz Kullanıcı" }
                val email = obj["person"]?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull.orEmpty()
                NotionUserInfo(id = id, name = name, email = email)
            }
        }
    }

    suspend fun fetchWorkspaceTasks(token: String, maxPages: Int = 3): Pair<Map<String, String>, List<NotionCandidateTask>> =
        withContext(Dispatchers.IO) {
            val databaseTitles = mutableMapOf<String, String>()
            val rawPages = mutableListOf<JsonObject>()

            // 1. Collect all shared databases to map databaseId -> readable title
            var dbCursor: String? = null
            var dbPageCount = 0
            do {
                val payload = buildJsonObject {
                    put("filter", buildJsonObject { put("property", "object"); put("value", "database") })
                    put("page_size", 100)
                    if (dbCursor != null) put("start_cursor", dbCursor)
                }
                val root = postSearch(token, payload)
                val results = root["results"]?.jsonArray ?: JsonArray(emptyList())
                for (el in results) {
                    val obj = el as? JsonObject ?: continue
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                    val title = readRichTextArray(obj["title"]?.jsonArray)
                    if (title.isNotBlank()) databaseTitles[id] = title
                }
                val hasMore = root["has_more"]?.jsonPrimitive?.contentOrNull == "true"
                dbCursor = if (hasMore) root["next_cursor"]?.jsonPrimitive?.contentOrNull else null
                dbPageCount++
            } while (dbCursor != null && dbPageCount < maxPages)

            // 2. Collect recently edited pages across the whole workspace
            var pageCursor: String? = null
            var pageCount = 0
            do {
                val payload = buildJsonObject {
                    put("filter", buildJsonObject { put("property", "object"); put("value", "page") })
                    put("sort", buildJsonObject { put("direction", "descending"); put("timestamp", "last_edited_time") })
                    put("page_size", 100)
                    if (pageCursor != null) put("start_cursor", pageCursor)
                }
                val root = postSearch(token, payload)
                val results = root["results"]?.jsonArray ?: JsonArray(emptyList())
                for (el in results) {
                    val obj = el as? JsonObject ?: continue
                    val archived = obj["archived"]?.jsonPrimitive?.contentOrNull == "true"
                    if (!archived) rawPages.add(obj)
                }
                val hasMore = root["has_more"]?.jsonPrimitive?.contentOrNull == "true"
                pageCursor = if (hasMore) root["next_cursor"]?.jsonPrimitive?.contentOrNull else null
                pageCount++
            } while (pageCursor != null && pageCount < maxPages)

            val tasks = rawPages.mapNotNull { parsePage(it, databaseTitles) }
            databaseTitles to tasks
        }

    private fun postSearch(token: String, payload: JsonObject): JsonObject {
        val request = Request.Builder()
            .url("$baseUrl/search")
            .addHeader("Authorization", "Bearer ${token.trim()}")
            .addHeader("Notion-Version", notionVersion)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Notion /search HTTP ${response.code}: ${extractErrorMessage(body)}")
            }
            return json.parseToJsonElement(body).jsonObject
        }
    }

    private fun parsePage(pageObj: JsonObject, databaseTitles: Map<String, String>): NotionCandidateTask? {
        val pageId = pageObj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val parent = pageObj["parent"]?.jsonObject
        val parentType = parent?.get("type")?.jsonPrimitive?.contentOrNull.orEmpty()
        val databaseId = if (parentType == "database_id") {
            parent?.get("database_id")?.jsonPrimitive?.contentOrNull.orEmpty()
        } else {
            ""
        }
        val databaseTitle = databaseTitles[databaseId]
            ?: if (parentType == "page_id") "Notion Sayfası" else "Genel"

        val properties = pageObj["properties"]?.jsonObject ?: JsonObject(emptyMap())
        var title = ""
        var statusText = ""
        val assigneeIds = mutableListOf<String>()
        val assigneeNames = mutableListOf<String>()
        val assigneeEmails = mutableListOf<String>()
        val mentionUserIds = mutableListOf<String>()
        val tags = mutableListOf<String>()
        val textParts = mutableListOf<String>()
        var dueDateIso: String? = null

        for ((propName, propElement) in properties) {
            val propObj = propElement as? JsonObject ?: continue
            when (propObj["type"]?.jsonPrimitive?.contentOrNull) {
                "title" -> {
                    val arr = propObj["title"]?.jsonArray
                    val t = readRichTextArray(arr)
                    if (t.isNotBlank() && title.isBlank()) title = t
                    collectMentionUserIds(arr, mentionUserIds)
                }
                "rich_text" -> {
                    val arr = propObj["rich_text"]?.jsonArray
                    val txt = readRichTextArray(arr)
                    if (txt.isNotBlank()) textParts.add("$propName: $txt")
                    collectMentionUserIds(arr, mentionUserIds)
                }
                "people" -> {
                    val people = propObj["people"]?.jsonArray ?: continue
                    for (personEl in people) {
                        val pObj = personEl as? JsonObject ?: continue
                        pObj["id"]?.jsonPrimitive?.contentOrNull?.let { assigneeIds.add(it) }
                        pObj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { assigneeNames.add(it) }
                        pObj["person"]?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() }?.let { assigneeEmails.add(it) }
                    }
                }
                "status" -> {
                    val name = propObj["status"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (name.isNotBlank() && statusText.isBlank()) statusText = name
                }
                "select" -> {
                    val name = propObj["select"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (name.isNotBlank()) {
                        if (statusText.isBlank() &&
                            (propName.contains("durum", ignoreCase = true) || propName.contains("status", ignoreCase = true))
                        ) {
                            statusText = name
                        }
                        tags.add(name)
                    }
                }
                "multi_select" -> {
                    val arr = propObj["multi_select"]?.jsonArray ?: continue
                    for (item in arr) {
                        val name = (item as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (name.isNotBlank()) tags.add(name)
                    }
                }
                "date" -> {
                    val dateObj = propObj["date"]?.jsonObject
                    val end = dateObj?.get("end")?.jsonPrimitive?.contentOrNull
                    val start = dateObj?.get("start")?.jsonPrimitive?.contentOrNull
                    val effectiveDate = if (!end.isNullOrBlank()) end else start
                    if (!effectiveDate.isNullOrBlank() && dueDateIso == null) {
                        dueDateIso = effectiveDate
                    }
                }
            }
        }

        if (title.isBlank()) title = "Başlıksız Görev"
        val createdMillis = parseIsoTimestamp(pageObj["created_time"]?.jsonPrimitive?.contentOrNull)
        val editedMillis = parseIsoTimestamp(pageObj["last_edited_time"]?.jsonPrimitive?.contentOrNull)
        val dueTimeMillis = parseDueDate(dueDateIso)
        val notionUrl = pageObj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()

        return NotionCandidateTask(
            pageId = pageId,
            databaseId = databaseId,
            databaseTitle = databaseTitle,
            title = title.trim(),
            statusText = statusText.trim(),
            assigneeIds = assigneeIds.distinct(),
            assigneeNames = assigneeNames.distinct(),
            assigneeEmails = assigneeEmails.distinct(),
            mentionUserIds = mentionUserIds.distinct(),
            tags = tags.distinct(),
            descriptionSnippet = textParts.joinToString(" · ").take(240),
            dueDateIso = dueDateIso,
            dueTimeMillis = dueTimeMillis,
            notionUrl = notionUrl,
            createdTimeMillis = createdMillis,
            lastEditedTimeMillis = editedMillis
        )
    }

    private fun readRichTextArray(array: JsonArray?): String {
        if (array == null) return ""
        return buildString {
            for (el in array) {
                val obj = el as? JsonObject ?: continue
                append(obj["plain_text"]?.jsonPrimitive?.contentOrNull.orEmpty())
            }
        }.trim()
    }

    private fun collectMentionUserIds(array: JsonArray?, target: MutableList<String>) {
        if (array == null) return
        for (el in array) {
            val obj = el as? JsonObject ?: continue
            if (obj["type"]?.jsonPrimitive?.contentOrNull == "mention") {
                val mention = obj["mention"]?.jsonObject ?: continue
                if (mention["type"]?.jsonPrimitive?.contentOrNull == "user") {
                    mention["user"]?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull?.let { target.add(it) }
                }
            }
        }
    }

    private fun parseIsoTimestamp(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return try {
            OffsetDateTime.parse(iso).toInstant().toEpochMilli()
        } catch (_: Exception) {
            0L
        }
    }

    internal fun parseDueDate(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            if (iso.contains("T")) {
                OffsetDateTime.parse(iso).toInstant().toEpochMilli()
            } else {
                // Date-only Notion property -> end of day (23:59) local time so tasks due today aren't overdue at 10:00 AM
                LocalDate.parse(iso).atTime(23, 59).atZone(zoneId).toInstant().toEpochMilli()
            }
        } catch (_: Exception) {
            try {
                LocalDateTime.parse(iso).atZone(zoneId).toInstant().toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun extractErrorMessage(body: String): String {
        return try {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["message"]?.jsonPrimitive?.contentOrNull ?: body.take(160)
        } catch (_: Exception) {
            body.take(160)
        }
    }
}
