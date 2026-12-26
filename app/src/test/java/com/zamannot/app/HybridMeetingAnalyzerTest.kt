package com.zamannot.app

import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AiMeetingAnalyzer
import com.zamannot.app.domain.AnalysisEngine
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.GeminiHttpException
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.MeetingAnalysisResult
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.ZoneId
import java.time.ZonedDateTime

class HybridMeetingAnalyzerTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    private val nowZdt = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zoneId)
    private val nowMillis = nowZdt.toInstant().toEpochMilli()

    @Test
    fun `a counted day overrides an AI answer that lands elsewhere`() = runTest {
        fun millis(day: Int, month: Int, year: Int) =
            ZonedDateTime.of(year, month, day, 22, 0, 0, 0, zoneId).toInstant().toEpochMilli()

        suspend fun answer(aiMillis: Long): MeetingAnalysisResult {
            val ai = object : AiMeetingAnalyzer {
                override suspend fun analyze(
                    apiKey: String,
                    model: String,
                    groupDisplayName: String,
                    messages: List<AnalyzerMessage>,
                    activeMeeting: ActiveMeetingContext?,
                    nowMillis: Long,
                    customKeywords: Set<String>
                ) = MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = "AI Toplantısı",
                    candidateTimes = emptyList(),
                    confirmedTimeMillis = aiMillis,
                    noteSummary = "AI özeti",
                    sourceSender = "Kerem",
                    sourceMessageText = messages.last().text,
                    sourceMessageTimeMillis = nowMillis,
                    discussionTrail = emptyList(),
                    engine = AnalysisEngine.GEMINI_AI
                )
            }
            return HybridMeetingAnalyzer({ true }, ai, OfflineTurkishMeetingAnalyzer(zoneId)).analyze(
                aiEnabled = true,
                geminiApiKey = "test-key",
                geminiModel = "gemini-helium",
                groupDisplayName = "Ekip",
                messages = listOf(AnalyzerMessage(1, "Kerem", "2 ay sonra 22 de toplantı var", nowMillis)),
                activeMeeting = null,
                nowMillis = nowMillis
            )!!
        }

        assertEquals(AnalysisEngine.OFFLINE_NLP, answer(millis(26, 12, 2026)).engine)
        assertEquals(AnalysisEngine.GEMINI_AI, answer(millis(22, 2, 2027)).engine)
    }

    @Test
    fun `online with key uses Gemini AI analyzer and forwards customKeywords`() = runTest {
        var receivedKeywords: Set<String> = emptySet()
        val aiResult = MeetingAnalysisResult(
            status = MeetingStatus.CONFIRMED,
            title = "AI Toplantısı",
            candidateTimes = listOf("20:00"),
            confirmedTimeMillis = nowZdt.plusHours(10).toInstant().toEpochMilli(),
            noteSummary = "AI özeti",
            sourceSender = "Kerem",
            sourceMessageText = "20:00 kesin",
            sourceMessageTimeMillis = nowMillis,
            discussionTrail = emptyList(),
            engine = AnalysisEngine.GEMINI_AI
        )
        val fakeAi = object : AiMeetingAnalyzer {
            override suspend fun analyze(
                apiKey: String,
                model: String,
                groupDisplayName: String,
                messages: List<AnalyzerMessage>,
                activeMeeting: ActiveMeetingContext?,
                nowMillis: Long,
                customKeywords: Set<String>
            ): MeetingAnalysisResult {
                receivedKeywords = customKeywords
                return aiResult
            }
        }
        val hybrid = HybridMeetingAnalyzer(
            isNetworkAvailable = { true },
            aiAnalyzer = fakeAi,
            offlineAnalyzer = OfflineTurkishMeetingAnalyzer(zoneId)
        )
        val res = hybrid.analyze(
            aiEnabled = true,
            geminiApiKey = "test-key",
            geminiModel = "gemini-helium",
            groupDisplayName = "Ekip",
            messages = listOf(AnalyzerMessage(1, "Kerem", "20:00 kesin toplantı var", nowMillis)),
            activeMeeting = null,
            nowMillis = nowMillis,
            customKeywords = setOf("basketbol", "mülakat")
        )
        assertNotNull(res)
        assertEquals(AnalysisEngine.GEMINI_AI, res!!.engine)
        assertEquals("AI Toplantısı", res.title)
        assertEquals(setOf("basketbol", "mülakat"), receivedKeywords)
    }

    @Test
    fun `AI failure falls back seamlessly to offline Turkish NLP`() = runTest {
        val failingAi = object : AiMeetingAnalyzer {
            override suspend fun analyze(
                apiKey: String,
                model: String,
                groupDisplayName: String,
                messages: List<AnalyzerMessage>,
                activeMeeting: ActiveMeetingContext?,
                nowMillis: Long,
                customKeywords: Set<String>
            ): MeetingAnalysisResult? {
                throw IOException("Network timeout")
            }
        }
        val hybrid = HybridMeetingAnalyzer(
            isNetworkAvailable = { true },
            aiAnalyzer = failingAi,
            offlineAnalyzer = OfflineTurkishMeetingAnalyzer(zoneId)
        )
        val res = hybrid.analyze(
            aiEnabled = true,
            geminiApiKey = "test-key",
            geminiModel = "gemini-helium",
            groupDisplayName = "Ekip",
            messages = listOf(AnalyzerMessage(1, "Kerem", "Yarın 15:00'te toplantı var", nowMillis)),
            activeMeeting = null,
            nowMillis = nowMillis
        )
        assertNotNull(res)
        assertEquals(AnalysisEngine.OFFLINE_NLP, res!!.engine)
        assertEquals(MeetingStatus.CONFIRMED, res.status)
    }

    @Test
    fun `offline mode skips AI completely and uses offline engine`() = runTest {
        var aiCalled = false
        val spyAi = object : AiMeetingAnalyzer {
            override suspend fun analyze(
                apiKey: String,
                model: String,
                groupDisplayName: String,
                messages: List<AnalyzerMessage>,
                activeMeeting: ActiveMeetingContext?,
                nowMillis: Long,
                customKeywords: Set<String>
            ): MeetingAnalysisResult? {
                aiCalled = true
                return null
            }
        }
        val hybrid = HybridMeetingAnalyzer(
            isNetworkAvailable = { false },
            aiAnalyzer = spyAi,
            offlineAnalyzer = OfflineTurkishMeetingAnalyzer(zoneId)
        )
        val res = hybrid.analyze(
            aiEnabled = true,
            geminiApiKey = "test-key",
            geminiModel = "gemini-helium",
            groupDisplayName = "Ekip",
            messages = listOf(AnalyzerMessage(1, "Kerem", "Toplantı 15:00 mı 17:00 mi?", nowMillis)),
            activeMeeting = null,
            nowMillis = nowMillis
        )
        assertEquals(false, aiCalled)
        assertNotNull(res)
        assertEquals(AnalysisEngine.OFFLINE_NLP, res!!.engine)
        assertEquals(MeetingStatus.DISCUSSING, res.status)
    }

    @Test
    fun `GeminiRestClient parses Interactions v1 model_output steps and fallback outputs correctly`() {
        val client = GeminiRestClient()
        val raw = """
            {
              "id": "int_123",
              "status": "completed",
              "steps": [
                { "type": "thought", "summary": "thinking..." },
                {
                  "type": "model_output",
                  "content": [
                    { "type": "text", "text": "{\"status\":\"CONFIRMED\",\"title\":\"Test\"}" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val extracted = client.extractModelOutputText(raw)
        assertTrue(extracted.contains("CONFIRMED"))
        assertEquals("""{"status":"CONFIRMED","title":"Test"}""", extracted)

        val fallbackRaw = """{"output_text":"{\"ok\":true,\"message\":\"Hazır\"}"}"""
        assertEquals("""{"ok":true,"message":"Hazır"}""", client.extractModelOutputText(fallbackRaw))
    }

    @Test
    fun `GeminiRestClient retries v1beta once when v1 returns HTTP 404`() = runTest {
        val calledUrls = mutableListOf<String>()
        val okJson = """
            {
              "steps": [
                {
                  "type": "model_output",
                  "content": [
                    { "type": "text", "text": "{\"ok\":true,\"message\":\"Hazır\"}" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                calledUrls.add(url)
                if (url.contains("/v1/interactions")) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(404)
                        .message("Not Found")
                        .body("""{"error":"not found"}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(okJson.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val gemini = GeminiRestClient(httpClient = fakeClient)
        val result = gemini.testConnection(apiKey = "test-key", model = "gemini-helium")
        assertTrue(result.isSuccess)
        assertEquals(
            listOf(
                GeminiRestClient.DEFAULT_PRIMARY_ENDPOINT,
                GeminiRestClient.DEFAULT_FALLBACK_ENDPOINT
            ),
            calledUrls
        )
    }

    @Test
    fun `GeminiRestClient formats crisp Turkish error diagnostics`() {
        val client = GeminiRestClient()
        assertTrue(client.formatConnectionError(GeminiHttpException(400, "bad key"), "gemini-helium").contains("Geçersiz"))
        assertTrue(client.formatConnectionError(GeminiHttpException(403, "forbidden"), "gemini-helium").contains("yetkisiz"))
        assertTrue(client.formatConnectionError(GeminiHttpException(429, "quota"), "gemini-helium").contains("kota"))
        assertTrue(client.formatConnectionError(SocketTimeoutException("timeout"), "gemini-helium").contains("zaman aşımına"))
        assertTrue(client.formatConnectionError(IOException("network down"), "gemini-helium").contains("ağ hatası"))
    }

    @Test
    fun `blank API key runs offline directly with zero network check and forwards customKeywords`() = runTest {
        var networkChecked = false
        var aiCalled = false
        val spyAi = object : AiMeetingAnalyzer {
            override suspend fun analyze(
                apiKey: String,
                model: String,
                groupDisplayName: String,
                messages: List<AnalyzerMessage>,
                activeMeeting: ActiveMeetingContext?,
                nowMillis: Long,
                customKeywords: Set<String>
            ): MeetingAnalysisResult? {
                aiCalled = true
                return null
            }
        }
        val hybrid = HybridMeetingAnalyzer(
            isNetworkAvailable = {
                networkChecked = true
                true
            },
            aiAnalyzer = spyAi,
            offlineAnalyzer = OfflineTurkishMeetingAnalyzer(zoneId)
        )
        val res = hybrid.analyze(
            aiEnabled = true,
            geminiApiKey = "   ",
            geminiModel = "gemini-helium",
            groupDisplayName = "Arkadaşlar",
            messages = listOf(AnalyzerMessage(1, "Mert", "Yarın 21:00'de basketbol var", nowMillis)),
            activeMeeting = null,
            nowMillis = nowMillis,
            customKeywords = setOf("basketbol")
        )
        assertEquals(false, networkChecked)
        assertEquals(false, aiCalled)
        assertNotNull(res)
        assertEquals(AnalysisEngine.OFFLINE_NLP, res!!.engine)
        assertEquals(MeetingStatus.CONFIRMED, res.status)
        assertEquals("Basketbol", res.title)
    }

    @Test
    fun `AI failure preserves customKeywords on offline fallback`() = runTest {
        val failingAi = object : AiMeetingAnalyzer {
            override suspend fun analyze(
                apiKey: String,
                model: String,
                groupDisplayName: String,
                messages: List<AnalyzerMessage>,
                activeMeeting: ActiveMeetingContext?,
                nowMillis: Long,
                customKeywords: Set<String>
            ): MeetingAnalysisResult? {
                throw IOException("Offline fallback test")
            }
        }
        val hybrid = HybridMeetingAnalyzer(
            isNetworkAvailable = { true },
            aiAnalyzer = failingAi,
            offlineAnalyzer = OfflineTurkishMeetingAnalyzer(zoneId)
        )
        val res = hybrid.analyze(
            aiEnabled = true,
            geminiApiKey = "test-key",
            geminiModel = "gemini-helium",
            groupDisplayName = "Bölüm",
            messages = listOf(AnalyzerMessage(1, "Hoca", "Yarın 10:00'da sınav var", nowMillis)),
            activeMeeting = null,
            nowMillis = nowMillis,
            customKeywords = setOf("sınav")
        )
        assertNotNull(res)
        assertEquals(AnalysisEngine.OFFLINE_NLP, res!!.engine)
        assertEquals(MeetingStatus.CONFIRMED, res.status)
        assertEquals("Vize / Sınav", res.title)
    }
}

