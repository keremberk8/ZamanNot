package com.zamannot.app

import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.WhatsAppNotificationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppNotificationParserTest {

    @Test
    fun `strips unread count suffix from WhatsApp group title`() {
        assertEquals("bilgisayarcılar", TurkishTextUtils.normalizeGroupKey("Bilgisayarcılar (3 mesaj)"))
        assertEquals("proje ekibi", TurkishTextUtils.normalizeGroupKey("Proje Ekibi (12 yeni mesaj)"))
        assertEquals("yazılım", TurkishTextUtils.normalizeGroupKey("YAZILIM (2 messages)"))
    }

    @Test
    fun `filters WhatsApp system and summary notifications`() {
        assertTrue(WhatsAppNotificationParser.isSystemOrSummaryMessage("3 yeni mesaj"))
        assertTrue(WhatsAppNotificationParser.isSystemOrSummaryMessage("Yeni mesajlar kontrol ediliyor"))
        assertTrue(WhatsAppNotificationParser.isSystemOrSummaryMessage("2 sohbetten 5 mesaj"))
        assertTrue(WhatsAppNotificationParser.isSystemOrSummaryMessage("Bu mesaj silindi"))
        assertTrue(WhatsAppNotificationParser.isSystemOrSummaryMessage("📷 Fotoğraf"))
        assertFalse(WhatsAppNotificationParser.isSystemOrSummaryMessage("Yarın 15:00'te toplantı var"))
    }

    @Test
    fun `timestamp gate rejects old messages before group enabledAtMillis`() {
        val enabledAt = 1_000_000L
        assertFalse(WhatsAppNotificationParser.isAllowedTimestamp(enabledAt - 120_000L, enabledAt))
        assertTrue(WhatsAppNotificationParser.isAllowedTimestamp(enabledAt - 30_000L, enabledAt))
        assertTrue(WhatsAppNotificationParser.isAllowedTimestamp(enabledAt + 5_000L, enabledAt))
        assertFalse(WhatsAppNotificationParser.isAllowedTimestamp(enabledAt + 5_000L, 0L))
    }

    @Test
    fun `parses classic WhatsApp group notification title format`() {
        val parsed = WhatsAppNotificationParser.parseGroupSenderAndText(
            rawTitle = "Bilgisayarcılar (4 mesaj): Mehmet",
            rawText = "Yarın 18:00'de toplanıyoruz",
            conversationTitle = null
        )
        assertNotNull(parsed)
        assertEquals("Bilgisayarcılar", parsed!!.first)
        assertEquals("Mehmet", parsed.second)
        assertEquals("Yarın 18:00'de toplanıyoruz", parsed.third)
    }
}
