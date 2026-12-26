package com.zamannot.app

import com.zamannot.app.domain.TurkishTextUtils
import com.zamannot.app.service.RawStyleMessage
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
    fun `parses classic WhatsApp group notification title format with isGroup true`() {
        val legacy = WhatsAppNotificationParser.parseGroupSenderAndText(
            rawTitle = "Bilgisayarcılar (4 mesaj): Mehmet",
            rawText = "Yarın 18:00'de toplanıyoruz",
            conversationTitle = null
        )
        assertNotNull(legacy)
        assertEquals("Bilgisayarcılar", legacy!!.first)
        assertEquals("Mehmet", legacy.second)
        assertEquals("Yarın 18:00'de toplanıyoruz", legacy.third)

        val colonGroup = WhatsAppNotificationParser.parseChatText(
            rawTitle = "Bilgisayarcılar (4 mesaj): Mehmet",
            rawText = "Yarın 18:00'de toplanıyoruz",
            conversationTitle = null
        )
        assertNotNull(colonGroup)
        assertTrue(colonGroup!!.isGroup)
        assertEquals("Bilgisayarcılar", colonGroup.groupDisplayName)
        assertEquals("Mehmet", colonGroup.senderName)

        val atGroup = WhatsAppNotificationParser.parseChatText(
            rawTitle = "Mehmet @ Bilgisayarcılar",
            rawText = "Yarın 18:00'de toplanıyoruz",
            conversationTitle = null
        )
        assertNotNull(atGroup)
        assertTrue(atGroup!!.isGroup)
        assertEquals("Bilgisayarcılar", atGroup.groupDisplayName)
        assertEquals("Mehmet", atGroup.senderName)

        val convGroup = WhatsAppNotificationParser.parseChatText(
            rawTitle = "Mehmet",
            rawText = "Yarın 18:00'de toplanıyoruz",
            conversationTitle = "Proje Ekibi (2 mesaj)"
        )
        assertNotNull(convGroup)
        assertTrue(convGroup!!.isGroup)
        assertEquals("Proje Ekibi", convGroup.groupDisplayName)
        assertEquals("Mehmet", convGroup.senderName)
    }

    @Test
    fun `parses 1-on-1 personal contact notification cleanly with isGroup false`() {
        val parsed = WhatsAppNotificationParser.parseChatText(
            rawTitle = "Ahmet Yılmaz (2 mesaj)",
            rawText = "Yarın 10'da görüşürüz",
            conversationTitle = null
        )
        assertNotNull(parsed)
        assertFalse(parsed!!.isGroup)
        assertEquals("Ahmet Yılmaz", parsed.groupDisplayName)
        assertEquals("Ahmet Yılmaz", parsed.senderName)
        assertEquals("Yarın 10'da görüşürüz", parsed.messageText)
    }

    @Test
    fun `MessagingStyle distinguishes group chats from 1-on-1 personal contacts`() {
        val groupMessages = WhatsAppNotificationParser.parseMessagingStyleMessages(
            packageName = "com.whatsapp",
            isGroupConversation = true,
            conversationTitle = "Yazılım Ekibi",
            fallbackTitle = "Yazılım Ekibi: Ayşe",
            messages = listOf(
                RawStyleMessage("Ayşe", "Toplantı 15:00 mı 17:00 mi?", 2_000_000L),
                RawStyleMessage("Mehmet", "17:00 uygun", 2_005_000L)
            ),
            postTimeMillis = 2_005_000L
        )
        assertEquals(2, groupMessages.size)
        assertTrue(groupMessages.all { it.isGroup })
        assertEquals("Yazılım Ekibi", groupMessages[0].groupDisplayName)
        assertEquals("Ayşe", groupMessages[0].senderName)
        assertEquals("Mehmet", groupMessages[1].senderName)

        // Group inferred when sender name differs from groupDisplayName even if flag/convTitle absent
        val inferredGroup = WhatsAppNotificationParser.parseMessagingStyleMessages(
            packageName = "com.whatsapp",
            isGroupConversation = false,
            conversationTitle = null,
            fallbackTitle = "Halı Saha Grubu",
            messages = listOf(RawStyleMessage("Burak", "Akşam 21:00 kesin", 2_010_000L)),
            postTimeMillis = 2_010_000L
        )
        assertEquals(1, inferredGroup.size)
        assertTrue(inferredGroup[0].isGroup)
        assertEquals("Halı Saha Grubu", inferredGroup[0].groupDisplayName)
        assertEquals("Burak", inferredGroup[0].senderName)

        // 1-on-1 personal contact chat
        val directMessages = WhatsAppNotificationParser.parseMessagingStyleMessages(
            packageName = "com.whatsapp",
            isGroupConversation = false,
            conversationTitle = null,
            fallbackTitle = "Ayşe Demir",
            messages = listOf(RawStyleMessage("Ayşe Demir", "Yarın 10'da görüşürüz", 2_020_000L)),
            postTimeMillis = 2_020_000L
        )
        assertEquals(1, directMessages.size)
        assertFalse(directMessages[0].isGroup)
        assertEquals("Ayşe Demir", directMessages[0].groupDisplayName)
        assertEquals("Ayşe Demir", directMessages[0].senderName)
        assertEquals("Yarın 10'da görüşürüz", directMessages[0].messageText)
    }

    @Test
    fun `text lines fallback preserves 1-on-1 messages containing HH_MM times without splitting`() {
        val directLines = WhatsAppNotificationParser.parseTextLinesFallback(
            packageName = "com.whatsapp",
            rawTitle = "Can Özkan (2 mesaj)",
            conversationTitle = null,
            lines = listOf("Selam", "Yarın 15:00'te görüşürüz"),
            postTimeMillis = 3_000_000L
        )
        assertEquals(2, directLines.size)
        assertFalse(directLines[1].isGroup)
        assertEquals("Can Özkan", directLines[1].groupDisplayName)
        assertEquals("Can Özkan", directLines[1].senderName)
        assertEquals("Yarın 15:00'te görüşürüz", directLines[1].messageText)

        val groupLines = WhatsAppNotificationParser.parseTextLinesFallback(
            packageName = "com.whatsapp",
            rawTitle = "Proje Ekibi",
            conversationTitle = "Proje Ekibi",
            lines = listOf("Mehmet: Yarın 15:00'te toplantı var"),
            postTimeMillis = 3_000_000L
        )
        assertEquals(1, groupLines.size)
        assertTrue(groupLines[0].isGroup)
        assertEquals("Proje Ekibi", groupLines[0].groupDisplayName)
        assertEquals("Mehmet", groupLines[0].senderName)
        assertEquals("Yarın 15:00'te toplantı var", groupLines[0].messageText)
    }

    @Test
    fun `preserves own replies with null or blank sender as Ben in groups and 1-on-1 chats`() {
        val groupWithSelfReply = WhatsAppNotificationParser.parseMessagingStyleMessages(
            packageName = "com.whatsapp",
            isGroupConversation = true,
            conversationTitle = "Proje Ekibi",
            fallbackTitle = "Proje Ekibi: Ayşe",
            messages = listOf(
                RawStyleMessage("Ayşe", "Toplantı 15:00 mı 17:00 mi?", 4_000_000L),
                RawStyleMessage(null, "Tamam 17:00 olsun", 4_005_000L)
            ),
            postTimeMillis = 4_005_000L
        )
        assertEquals(2, groupWithSelfReply.size)
        assertTrue(groupWithSelfReply.all { it.isGroup })
        assertEquals("Ben", groupWithSelfReply[1].senderName)
        assertEquals("Tamam 17:00 olsun", groupWithSelfReply[1].messageText)

        val directWithSelfReply = WhatsAppNotificationParser.parseMessagingStyleMessages(
            packageName = "com.whatsapp.w4b",
            isGroupConversation = false,
            conversationTitle = null,
            fallbackTitle = "Ahmet Yılmaz",
            messages = listOf(
                RawStyleMessage("Ahmet Yılmaz", "Yarın görüşelim mi?", 4_010_000L),
                RawStyleMessage("", "Tamam yarın 14:00'te", 4_015_000L)
            ),
            postTimeMillis = 4_015_000L
        )
        assertEquals(2, directWithSelfReply.size)
        assertFalse(directWithSelfReply.any { it.isGroup })
        assertEquals("Ahmet Yılmaz", directWithSelfReply[0].senderName)
        assertEquals("Ben", directWithSelfReply[1].senderName)
        assertEquals("com.whatsapp.w4b", directWithSelfReply[1].packageName)
    }
}

