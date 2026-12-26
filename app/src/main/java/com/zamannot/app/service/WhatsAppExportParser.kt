package com.zamannot.app.service

import com.zamannot.app.domain.TurkishTextUtils
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.zip.ZipInputStream

object WhatsAppExportParser {
    private const val RECENT_WINDOW_MS = 48L * 3600_000L

    // Turkish/European WhatsApp export: "26.12.2026 14:30 - Ahmet: Merhaba" or "[26.12.2026, 14:30:12] Ahmet: Merhaba"
    private val TR_LINE_REGEX = Regex(
        """^\[?(\d{1,2})[./](\d{1,2})[./](\d{2,4}),?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\]?\s*(?:-\s*)?([^:]+?):\s(.*)$"""
    )

    // US/English WhatsApp export: "12/26/26, 2:30 PM - John: Hello"
    private val US_AMPM_REGEX = Regex(
        """^\[?(\d{1,2})/(\d{1,2})/(\d{2,4}),?\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp][Mm])\]?\s*(?:-\s*)?([^:]+?):\s(.*)$"""
    )

    fun extractTextFromZipBytes(bytes: ByteArray): String? {
        return try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".txt", ignoreCase = true)) {
                        return zis.readBytes().toString(Charsets.UTF_8)
                    }
                    entry = zis.nextEntry
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun inferChatTitleFromFileName(fileName: String?): String {
        if (fileName.isNullOrBlank()) return "Paylaşılan Sohbet"
        val cleaned = fileName
            .substringAfterLast('/')
            .removeSuffix(".zip")
            .removeSuffix(".txt")
            .replace(Regex("""^(?:WhatsApp Chat with |WhatsApp Sohbeti - )""", RegexOption.IGNORE_CASE), "")
            .trim()
        return TurkishTextUtils.cleanGroupDisplayName(cleaned).ifBlank { "Paylaşılan Sohbet" }
    }

    fun parseSharedText(
        rawText: String,
        fallbackChatName: String = "Paylaşılan Sohbet",
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        maxAgeMillis: Long = RECENT_WINDOW_MS
    ): List<ParsedWhatsAppMessage> {
        val trimmed = rawText.replace("\u200E", "").replace("\u202F", " ").trim()
        if (trimmed.isEmpty()) return emptyList()

        val cleanChatName = TurkishTextUtils.cleanGroupDisplayName(fallbackChatName)
            .ifBlank { "Paylaşılan Sohbet" }
        val groupKey = TurkishTextUtils.normalizeGroupKey(cleanChatName)
        val cutoffMillis = nowMillis - maxAgeMillis

        val parsedEntries = mutableListOf<Triple<String, StringBuilder, Long>>()
        var matchedAnyTimestamped = false

        for (rawLine in trimmed.lines()) {
            val line = rawLine.trimEnd()
            val header = parseLineHeader(line, zoneId, nowMillis)
            if (header != null) {
                matchedAnyTimestamped = true
                val (sender, body, ts) = header
                parsedEntries.add(Triple(sender, StringBuilder(body), ts))
            } else if (parsedEntries.isNotEmpty() && line.isNotBlank()) {
                // Multiline continuation of the previous message
                parsedEntries.last().second.append('\n').append(line.trim())
            }
        }

        if (matchedAnyTimestamped) {
            val recent = parsedEntries.filter { (_, body, ts) ->
                ts >= cutoffMillis &&
                    ts <= nowMillis + 5 * 60_000L &&
                    !WhatsAppNotificationParser.isSystemOrSummaryMessage(body.toString())
            }
            val uniqueSenders = recent.map { TurkishTextUtils.lowercaseTr(it.first) }.toSet()
            val isGroup = uniqueSenders.size > 2
            return recent.map { (sender, body, ts) ->
                val text = body.toString().trim()
                ParsedWhatsAppMessage(
                    groupKey = groupKey,
                    groupDisplayName = cleanChatName,
                    senderName = sender.trim().ifBlank { "Üye" },
                    messageText = text,
                    timestampMillis = ts,
                    dedupKey = WhatsAppNotificationParser.buildDedupKey(groupKey, sender, text, ts),
                    packageName = "com.whatsapp.export",
                    isGroup = isGroup
                )
            }
        }

        // Plain copied WhatsApp message text without timestamps
        if (WhatsAppNotificationParser.isSystemOrSummaryMessage(trimmed)) return emptyList()
        return listOf(
            ParsedWhatsAppMessage(
                groupKey = groupKey,
                groupDisplayName = cleanChatName,
                senderName = "Paylaşılan Mesaj",
                messageText = trimmed,
                timestampMillis = nowMillis,
                dedupKey = WhatsAppNotificationParser.buildDedupKey(groupKey, "Paylaşılan Mesaj", trimmed, nowMillis),
                packageName = "com.whatsapp.export",
                isGroup = false
            )
        )
    }

    private fun parseLineHeader(line: String, zoneId: ZoneId, nowMillis: Long): Triple<String, String, Long>? {
        US_AMPM_REGEX.matchEntire(line)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return null
            val day = m.groupValues[2].toIntOrNull() ?: return null
            val year = normalizeYear(m.groupValues[3].toIntOrNull() ?: return null)
            val rawHour = m.groupValues[4].toIntOrNull() ?: return null
            val minute = m.groupValues[5].toIntOrNull() ?: return null
            val second = m.groupValues[6].toIntOrNull() ?: 0
            val ampm = m.groupValues[7].lowercase()
            val sender = m.groupValues[8].trim()
            val body = m.groupValues[9]
            val hour = when {
                ampm == "am" && rawHour == 12 -> 0
                ampm == "pm" && rawHour in 1..11 -> rawHour + 12
                else -> rawHour
            }
            val ts = resolveTimestamp(year, month, day, hour, minute, second, zoneId, nowMillis) ?: return null
            return Triple(sender, body, ts)
        }

        TR_LINE_REGEX.matchEntire(line)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            val year = normalizeYear(m.groupValues[3].toIntOrNull() ?: return null)
            val hour = m.groupValues[4].toIntOrNull() ?: return null
            val minute = m.groupValues[5].toIntOrNull() ?: return null
            val second = m.groupValues[6].toIntOrNull() ?: 0
            val sender = m.groupValues[7].trim()
            val body = m.groupValues[8]
            val ts = resolveTimestamp(year, month, day, hour, minute, second, zoneId, nowMillis) ?: return null
            return Triple(sender, body, ts)
        }

        return null
    }

    /** Day/month order depends on the phone's locale; swap it when the default order is invalid or in the future. */
    private fun resolveTimestamp(
        year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int, zoneId: ZoneId, nowMillis: Long
    ): Long? {
        val latestPlausible = nowMillis + 24L * 3600_000L
        val primary = safeToEpochMillis(year, month, day, hour, minute, second, zoneId)
        if (primary != null && primary <= latestPlausible) return primary
        val swapped = safeToEpochMillis(year, day, month, hour, minute, second, zoneId)
        return swapped?.takeIf { it <= latestPlausible } ?: primary
    }

    private fun normalizeYear(y: Int): Int = if (y < 100) 2000 + y else y

    private fun safeToEpochMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
        zoneId: ZoneId
    ): Long? {
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        return try {
            LocalDateTime.of(LocalDate.of(year, month, day), LocalTime.of(hour, minute, second))
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
