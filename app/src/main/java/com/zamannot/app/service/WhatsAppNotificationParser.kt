package com.zamannot.app.service

import android.app.Notification
import androidx.core.app.NotificationCompat
import com.zamannot.app.domain.TurkishTextUtils

data class ParsedWhatsAppMessage(
    val groupKey: String,
    val groupDisplayName: String,
    val senderName: String,
    val messageText: String,
    val timestampMillis: Long,
    val dedupKey: String,
    val packageName: String
)

object WhatsAppNotificationParser {
    val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    private val SUMMARY_PATTERNS = listOf(
        Regex("""^\d+\s*(?:yeni\s*)?mesaj$""", RegexOption.IGNORE_CASE),
        Regex("""^\d+\s*(?:new\s*)?messages?$""", RegexOption.IGNORE_CASE),
        Regex("""^\d+\s*sohbetten\s*\d+\s*mesaj""", RegexOption.IGNORE_CASE),
        Regex("""^\d+\s*messages?\s*from\s*\d+\s*chats?""", RegexOption.IGNORE_CASE),
        Regex("""yeni mesajlar kontrol ediliyor""", RegexOption.IGNORE_CASE),
        Regex("""checking for new messages""", RegexOption.IGNORE_CASE),
        Regex("""mesajlar yedekleniyor""", RegexOption.IGNORE_CASE),
        Regex("""whatsapp web şu anda aktif""", RegexOption.IGNORE_CASE),
        Regex("""whatsapp web is currently active""", RegexOption.IGNORE_CASE),
        Regex("""devam eden sesli arama""", RegexOption.IGNORE_CASE),
        Regex("""devam eden görüntülü arama""", RegexOption.IGNORE_CASE),
        Regex("""gelen sesli arama""", RegexOption.IGNORE_CASE),
        Regex("""gelen görüntülü arama""", RegexOption.IGNORE_CASE),
        Regex("""cevapsız .* arama""", RegexOption.IGNORE_CASE),
        Regex("""missed .* call""", RegexOption.IGNORE_CASE),
        Regex("""bu mesaj silindi""", RegexOption.IGNORE_CASE),
        Regex("""this message was deleted""", RegexOption.IGNORE_CASE),
        Regex("""mesaj gönderiliyor""", RegexOption.IGNORE_CASE),
        Regex("""giriş yapılıyor""", RegexOption.IGNORE_CASE)
    )

    private val MEDIA_ONLY_PATTERNS = setOf(
        "📷 fotoğraf", "📷 photo", "fotoğraf", "photo",
        "🎥 video", "video", "🎤 sesli mesaj", "voice message",
        "çıkartma", "sticker", "gif", "belge", "document"
    )

    fun isSystemOrSummaryMessage(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        val lower = TurkishTextUtils.lowercaseTr(trimmed)
        if (lower in MEDIA_ONLY_PATTERNS) return true
        return SUMMARY_PATTERNS.any { it.containsMatchIn(lower) }
    }

    fun isAllowedTimestamp(messageTimestampMillis: Long, groupEnabledAtMillis: Long): Boolean {
        if (groupEnabledAtMillis <= 0L) return false
        return messageTimestampMillis >= (groupEnabledAtMillis - 60_000L)
    }

    fun buildDedupKey(groupKey: String, senderName: String, messageText: String, timestampMillis: Long): String {
        // Bucket by 5 seconds to catch duplicate notification updates for the same message
        val bucket = timestampMillis / 5_000L
        val normalizedText = TurkishTextUtils.lowercaseTr(messageText).trim().take(120)
        val normalizedSender = TurkishTextUtils.lowercaseTr(senderName).trim()
        return "$groupKey|$normalizedSender|$bucket|$normalizedText"
    }

    fun parseGroupSenderAndText(
        rawTitle: String,
        rawText: String,
        conversationTitle: String?
    ): Triple<String, String, String>? {
        val cleanConv = conversationTitle?.let { TurkishTextUtils.cleanGroupDisplayName(it) }.orEmpty()
        val cleanTitle = TurkishTextUtils.cleanGroupDisplayName(rawTitle)

        val groupDisplayName: String
        val senderName: String
        val messageText = rawText.trim()

        if (cleanConv.isNotEmpty()) {
            groupDisplayName = cleanConv
            senderName = if (cleanTitle.contains(":")) {
                cleanTitle.substringAfter(":").trim().ifBlank { cleanTitle }
            } else {
                cleanTitle.ifBlank { "Üye" }
            }
        } else if (cleanTitle.contains(":")) {
            // Classic WhatsApp format: "Grup Adı: Gönderen"
            groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringBefore(":"))
            senderName = cleanTitle.substringAfter(":").trim().ifBlank { "Üye" }
        } else if (cleanTitle.contains(" @ ")) {
            // Alternate Android notification format: "Gönderen @ Grup Adı"
            senderName = cleanTitle.substringBefore(" @ ").trim().ifBlank { "Üye" }
            groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringAfter(" @ "))
        } else {
            // 1-on-1 or ungrouped message: still discoverable under title
            groupDisplayName = cleanTitle
            senderName = cleanTitle
        }

        if (groupDisplayName.isBlank() || messageText.isBlank()) return null
        if (isSystemOrSummaryMessage(messageText)) return null
        val lowerGroup = TurkishTextUtils.lowercaseTr(groupDisplayName)
        if (lowerGroup == "whatsapp" || lowerGroup == "whatsapp business") return null

        return Triple(groupDisplayName, senderName, messageText)
    }

    fun extractFromNotification(
        packageName: String,
        notification: Notification,
        postTimeMillis: Long
    ): List<ParsedWhatsAppMessage> {
        if (packageName !in WHATSAPP_PACKAGES) return emptyList()
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return emptyList()

        val extras = notification.extras ?: return emptyList()
        val results = mutableListOf<ParsedWhatsAppMessage>()

        // 1. Prefer NotificationCompat.MessagingStyle (richest multi-message payload)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val convTitle = messagingStyle.conversationTitle?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            val fallbackTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val isGroup = messagingStyle.isGroupConversation || !convTitle.isNullOrBlank()
            val rawGroup = when {
                !convTitle.isNullOrBlank() -> convTitle
                isGroup && fallbackTitle.isNotBlank() -> fallbackTitle
                else -> messagingStyle.messages.lastOrNull()?.person?.name?.toString() ?: fallbackTitle
            }
            val groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(rawGroup)
            val lowerGroup = TurkishTextUtils.lowercaseTr(groupDisplayName)
            if (groupDisplayName.isNotBlank() && lowerGroup != "whatsapp" && lowerGroup != "whatsapp business") {
                val groupKey = TurkishTextUtils.normalizeGroupKey(groupDisplayName)
                for (msg in messagingStyle.messages) {
                    val text = msg.text?.toString()?.trim().orEmpty()
                    if (isSystemOrSummaryMessage(text)) continue
                    val sender = msg.person?.name?.toString()?.trim().orEmpty().ifBlank { "Ben" }
                    val ts = if (msg.timestamp > 0L) msg.timestamp else postTimeMillis
                    results.add(
                        ParsedWhatsAppMessage(
                            groupKey = groupKey,
                            groupDisplayName = groupDisplayName,
                            senderName = sender,
                            messageText = text,
                            timestampMillis = ts,
                            dedupKey = buildDedupKey(groupKey, sender, text, ts),
                            packageName = packageName
                        )
                    )
                }
            }
        }

        if (results.isNotEmpty()) return results

        // 2. Fallback to standard EXTRA_TITLE / EXTRA_TEXT / EXTRA_TEXT_LINES
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (!lines.isNullOrEmpty() && !convTitle.isNullOrBlank()) {
            for ((idx, lineSeq) in lines.withIndex()) {
                val line = lineSeq?.toString()?.trim().orEmpty()
                if (line.isBlank()) continue
                val sender = if (line.contains(":")) line.substringBefore(":").trim() else "Üye"
                val body = if (line.contains(":")) line.substringAfter(":").trim() else line
                if (isSystemOrSummaryMessage(body)) continue
                val groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(convTitle)
                val groupKey = TurkishTextUtils.normalizeGroupKey(groupDisplayName)
                val ts = postTimeMillis + idx
                results.add(
                    ParsedWhatsAppMessage(
                        groupKey = groupKey,
                        groupDisplayName = groupDisplayName,
                        senderName = sender,
                        messageText = body,
                        timestampMillis = ts,
                        dedupKey = buildDedupKey(groupKey, sender, body, ts),
                        packageName = packageName
                    )
                )
            }
            if (results.isNotEmpty()) return results
        }

        val parsed = parseGroupSenderAndText(title, text, convTitle) ?: return emptyList()
        val (groupDisplayName, senderName, body) = parsed
        val groupKey = TurkishTextUtils.normalizeGroupKey(groupDisplayName)
        return listOf(
            ParsedWhatsAppMessage(
                groupKey = groupKey,
                groupDisplayName = groupDisplayName,
                senderName = senderName,
                messageText = body,
                timestampMillis = postTimeMillis,
                dedupKey = buildDedupKey(groupKey, senderName, body, postTimeMillis),
                packageName = packageName
            )
        )
    }
}
