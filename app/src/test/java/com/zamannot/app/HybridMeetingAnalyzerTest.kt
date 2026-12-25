package com.zamannot.app

import com.zamannot.app.domain.ActiveMeetingContext
import com.zamannot.app.domain.AiMeetingAnalyzer
import com.zamannot.app.domain.AnalysisEngine
import com.zamannot.app.domain.AnalyzerMessage
import com.zamannot.app.domain.GeminiMeetingAnalyzer
import com.zamannot.app.domain.GeminiRestClient
import com.zamannot.app.domain.HybridMeetingAnalyzer
import com.zamannot.app.domain.MeetingAnalysisResult
import com.zamannot.app.domain.MeetingStatus
import com.zamannot.app.domain.OfflineTurkishMeetingAnalyzer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime

class HybridMeetingAnalyzerTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    private val nowZdt = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zoneId)
    private val nowMillis = nowZdt.toInstant().toEpochMilli()

    @Test
    fun `online with key uses Gemini AI analyzer`() = runTest {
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
                nowMillis: Long
            ) = aiResult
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
            nowMillis = nowMillis
        )
        assertNotNull(res)
        assertEquals(AnalysisEngine.GEMINI_AI, res!!.engine)
        assertEquals("AI Toplantısı", res.title)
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
                nowMillis: Long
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
                nowMillis: Long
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
    fun `GeminiRestClient parses Interactions v1 model_output steps correctly`() {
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
        val extracted = GeminiRestClient().extractModelOutputText(raw)
        assertTrue(extracted.contains("CONFIRMED"))
        assertEquals("""{"status":"CONFIRMED","title":"Test"}""", extracted)
    }
}
