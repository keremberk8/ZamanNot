package com.zamannot.app

import com.zamannot.app.service.WhatsAppExportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WhatsAppExportParserTest {
    private val zoneId = ZoneId.of("Europe/Istanbul")
    // Fixed reference: Saturday 2026-12-26 16:00 +03:00
    private val nowZdt = ZonedDateTime.of(2026, 12, 26, 16, 0, 0, 0, zoneId)
    private val nowMillis = nowZdt.toInstant().toEpochMilli()

    @Test
    fun `parseSharedText handles Turkish export format and multiline continuations`() {
        val raw = """
            26.12.2026 14:30 - Ahmet: Toplantı yarın 15:00'te kesin.
            Zoom linki aşağıda:
            https://zoom.us/j/123456789
            26.12.2026 14:32 - Ayşe: Tamamdır not aldım
        """.trimIndent()

        val parsed = WhatsAppExportParser.parseSharedText(
            rawText = raw,
            fallbackChatName = "Ekip",
            nowMillis = nowMillis,
            zoneId = zoneId
        )

        assertEquals(2, parsed.size)
        assertEquals("Ahmet", parsed[0].senderName)
        assertTrue(parsed[0].messageText.contains("https://zoom.us/j/123456789"))
        assertEquals("Ayşe", parsed[1].senderName)
        assertEquals("com.whatsapp.export", parsed[0].packageName)
    }

    @Test
    fun `parseSharedText handles bracketed Turkish format`() {
        val raw = "[26.12.2026, 15:10:05] Mehmet: Yarın 11:00 toplantı var"
        val parsed = WhatsAppExportParser.parseSharedText(
            rawText = raw,
            fallbackChatName = "Proje",
            nowMillis = nowMillis,
            zoneId = zoneId
        )
        assertEquals(1, parsed.size)
        assertEquals("Mehmet", parsed[0].senderName)
        assertEquals("Yarın 11:00 toplantı var", parsed[0].messageText)
    }

    @Test
    fun `parseSharedText handles US AM PM format`() {
        val raw = """
            12/26/26, 2:30 PM - John: Meeting confirmed at 17:00
            12/26/26, 12:15 AM - Jane: Late note
        """.trimIndent()

        val parsed = WhatsAppExportParser.parseSharedText(
            rawText = raw,
            fallbackChatName = "Design",
            nowMillis = nowMillis,
            zoneId = zoneId
        )
        assertEquals(2, parsed.size)
        assertEquals("John", parsed[0].senderName)
        assertEquals(14, java.time.Instant.ofEpochMilli(parsed[0].timestampMillis).atZone(zoneId).hour)
        assertEquals(0, java.time.Instant.ofEpochMilli(parsed[1].timestampMillis).atZone(zoneId).hour)
    }

    @Test
    fun `parseSharedText filters messages older than 48 hours`() {
        val raw = """
            23.12.2026 10:00 - Ali: Eski toplantı 14:00'te
            26.12.2026 12:00 - Veli: Yeni toplantı yarın 10:00'da
        """.trimIndent()

        val parsed = WhatsAppExportParser.parseSharedText(
            rawText = raw,
            fallbackChatName = "Ekip",
            nowMillis = nowMillis,
            zoneId = zoneId
        )
        assertEquals(1, parsed.size)
        assertEquals("Veli", parsed[0].senderName)
    }

    @Test
    fun `parseSharedText falls back to plain copied text without timestamps`() {
        val raw = "Yarın saat 16:00'da Google Meet üzerinden toplantı yapıyoruz https://meet.google.com/abc-defg-hij"
        val parsed = WhatsAppExportParser.parseSharedText(
            rawText = raw,
            fallbackChatName = "Paylaşılan Sohbet",
            nowMillis = nowMillis,
            zoneId = zoneId
        )
        assertEquals(1, parsed.size)
        assertEquals("Paylaşılan Mesaj", parsed[0].senderName)
        assertEquals(raw, parsed[0].messageText)
    }

    @Test
    fun `inferChatTitleFromFileName strips WhatsApp prefixes and extensions`() {
        assertEquals(
            "Bilgisayarcılar",
            WhatsAppExportParser.inferChatTitleFromFileName("WhatsApp Sohbeti - Bilgisayarcılar.zip")
        )
        assertEquals(
            "Core Team",
            WhatsAppExportParser.inferChatTitleFromFileName("WhatsApp Chat with Core Team.txt")
        )
    }

    @Test
    fun `extractTextFromZipBytes extracts first txt entry`() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("image.jpg"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("WhatsApp Sohbeti - Ekip.txt"))
            zos.write("26.12.2026 14:00 - Can: Toplantı 18:00".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val text = WhatsAppExportParser.extractTextFromZipBytes(baos.toByteArray())
        assertNotNull(text)
        assertEquals("26.12.2026 14:00 - Can: Toplantı 18:00", text)
    }
}
