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
    val packageName: String,
    val isGroup: Boolean = true
)

data class ParsedChatText(
    val groupDisplayName: String,
    val senderName: String,
    val messageText: String,
    val isGroup: Boolean
)

data class RawStyleMessage(
    val senderName: String?,
    val text: String?,
    val timestampMillis: Long
)

object WhatsAppNotificationParser {
    val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    private val SELF_LABELS = setOf("ben", "you", "me")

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

    private fun isSelfLabel(name: String?): Boolean {
        val norm = TurkishTextUtils.lowercaseTr(name?.trim().orEmpty())
        return norm.isEmpty() || norm in SELF_LABELS
    }

    private fun isAppPlaceholderName(name: String): Boolean {
        val lower = TurkishTextUtils.lowercaseTr(name.trim())
        return lower.isEmpty() || lower == "whatsapp" || lower == "whatsapp business"
    }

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

    fun parseChatText(
        rawTitle: String,
        rawText: String,
        conversationTitle: String?
    ): ParsedChatText? {
        val cleanConv = conversationTitle?.let { TurkishTextUtils.cleanGroupDisplayName(it) }.orEmpty()
        val cleanTitle = TurkishTextUtils.cleanGroupDisplayName(rawTitle)

        val groupDisplayName: String
        val senderName: String
        val isGroup: Boolean
        val messageText = rawText.trim()

        if (cleanConv.isNotEmpty()) {
            groupDisplayName = cleanConv
            senderName = if (cleanTitle.contains(":")) {
                cleanTitle.substringAfter(":").trim().ifBlank { cleanTitle }
            } else {
                cleanTitle.ifBlank { "Üye" }
            }
            isGroup = true
        } else if (cleanTitle.contains(":")) {
            // Classic WhatsApp group format: "Grup Adı: Gönderen"
            groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringBefore(":"))
            senderName = cleanTitle.substringAfter(":").trim().ifBlank { "Üye" }
            isGroup = true
        } else if (cleanTitle.contains(" @ ")) {
            // Alternate Android notification format: "Gönderen @ Grup Adı"
            senderName = cleanTitle.substringBefore(" @ ").trim().ifBlank { "Üye" }
            groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringAfter(" @ "))
            isGroup = true
        } else {
            // 1-on-1 personal WhatsApp contact chat
            groupDisplayName = cleanTitle
            senderName = cleanTitle
            isGroup = false
        }

        if (groupDisplayName.isBlank() || messageText.isBlank()) return null
        if (isSystemOrSummaryMessage(messageText)) return null
        if (isAppPlaceholderName(groupDisplayName)) return null

        return ParsedChatText(
            groupDisplayName = groupDisplayName,
            senderName = senderName,
            messageText = messageText,
            isGroup = isGroup
        )
    }

    fun parseGroupSenderAndText(
        rawTitle: String,
        rawText: String,
        conversationTitle: String?
    ): Triple<String, String, String>? {
        val parsed = parseChatText(rawTitle, rawText, conversationTitle) ?: return null
        return Triple(parsed.groupDisplayName, parsed.senderName, parsed.messageText)
    }

    fun parseMessagingStyleMessages(
        packageName: String,
        isGroupConversation: Boolean,
        conversationTitle: String?,
        fallbackTitle: String,
        messages: List<RawStyleMessage>,
        postTimeMillis: Long
    ): List<ParsedWhatsAppMessage> {
        if (messages.isEmpty()) return emptyList()

        val cleanConv = conversationTitle?.let { TurkishTextUtils.cleanGroupDisplayName(it) }.orEmpty()
        val cleanFallback = TurkishTextUtils.cleanGroupDisplayName(fallbackTitle)
        val baseIsGroup = isGroupConversation ||
            cleanConv.isNotEmpty() ||
            cleanFallback.contains(":") ||
            cleanFallback.contains(" @ ")

        val rawGroup = when {
            cleanConv.isNotEmpty() -> cleanConv
            cleanFallback.contains(":") -> TurkishTextUtils.cleanGroupDisplayName(cleanFallback.substringBefore(":"))
            cleanFallback.contains(" @ ") -> TurkishTextUtils.cleanGroupDisplayName(cleanFallback.substringAfter(" @ "))
            cleanFallback.isNotEmpty() && !isAppPlaceholderName(cleanFallback) -> cleanFallback
            else -> messages.lastOrNull { !isSelfLabel(it.senderName) }?.senderName.orEmpty()
        }

        val groupDisplayName = TurkishTextUtils.cleanGroupDisplayName(rawGroup)
        if (isAppPlaceholderName(groupDisplayName)) return emptyList()

        val groupKey = TurkishTextUtils.normalizeGroupKey(groupDisplayName)
        val hasDifferentSender = messages.any { msg ->
            val rawSender = msg.senderName?.trim().orEmpty()
            !isSelfLabel(rawSender) && TurkishTextUtils.normalizeGroupKey(rawSender) != groupKey
        }
        val resolvedIsGroup = baseIsGroup || hasDifferentSender

        val results = mutableListOf<ParsedWhatsAppMessage>()
        for (msg in messages) {
            val text = msg.text?.trim().orEmpty()
            if (isSystemOrSummaryMessage(text)) continue
            val rawSender = msg.senderName?.trim().orEmpty()
            val sender = if (isSelfLabel(rawSender)) {
                "Ben"
            } else {
                rawSender
            }
            val ts = if (msg.timestampMillis > 0L) msg.timestampMillis else postTimeMillis
            results.add(
                ParsedWhatsAppMessage(
                    groupKey = groupKey,
                    groupDisplayName = groupDisplayName,
                    senderName = sender,
                    messageText = text,
                    timestampMillis = ts,
                    dedupKey = buildDedupKey(groupKey, sender, text, ts),
                    packageName = packageName,
                    isGroup = resolvedIsGroup
                )
            )
        }
        return results
    }

    fun parseTextLinesFallback(
        packageName: String,
        rawTitle: String,
        conversationTitle: String?,
        lines: List<String>,
        postTimeMillis: Long
    ): List<ParsedWhatsAppMessage> {
        if (lines.isEmpty()) return emptyList()

        val cleanConv = conversationTitle?.let { TurkishTextUtils.cleanGroupDisplayName(it) }.orEmpty()
        val cleanTitle = TurkishTextUtils.cleanGroupDisplayName(rawTitle)

        val groupDisplayName = when {
            cleanConv.isNotEmpty() -> cleanConv
            cleanTitle.contains(":") -> TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringBefore(":"))
            cleanTitle.contains(" @ ") -> TurkishTextUtils.cleanGroupDisplayName(cleanTitle.substringAfter(" @ "))
            else -> cleanTitle
        }
        if (isAppPlaceholderName(groupDisplayName)) return emptyList()

        val baseIsGroup = cleanConv.isNotEmpty() ||
            cleanTitle.contains(":") ||
            cleanTitle.contains(" @ ")
        val groupKey = TurkishTextUtils.normalizeGroupKey(groupDisplayName)
        val results = mutableListOf<ParsedWhatsAppMessage>()

        for ((idx, rawLine) in lines.withIndex()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            val split = splitSenderAndBodyLine(line)
            val sender: String
            val body: String
            val lineIsGroup: Boolean
            if (split != null) {
                sender = split.first
                body = split.second
                lineIsGroup = baseIsGroup || TurkishTextUtils.normalizeGroupKey(sender) != groupKey
            } else {
                sender = if (baseIsGroup) "Üye" else groupDisplayName
                body = line
                lineIsGroup = baseIsGroup
            }
            if (isSystemOrSummaryMessage(body)) continue
            val ts = postTimeMillis + idx
            results.add(
                ParsedWhatsAppMessage(
                    groupKey = groupKey,
                    groupDisplayName = groupDisplayName,
                    senderName = sender,
                    messageText = body,
                    timestampMillis = ts,
                    dedupKey = buildDedupKey(groupKey, sender, body, ts),
                    packageName = packageName,
                    isGroup = lineIsGroup
                )
            )
        }
        return results
    }

    private fun splitSenderAndBodyLine(line: String): Pair<String, String>? {
        val colonIdx = line.indexOf(": ")
        if (colonIdx !in 1..40) return null
        val candidateSender = line.substring(0, colonIdx).trim()
        val candidateBody = line.substring(colonIdx + 2).trim()
        if (candidateSender.isEmpty() || candidateBody.isEmpty()) return null
        // Avoid splitting time expressions like "15: 00" or bare numeric prefixes
        if (candidateSender.all { it.isDigit() }) return null
        return candidateSender to candidateBody
    }

    fun extractFromNotification(
        packageName: String,
        notification: Notification,
        postTimeMillis: Long
    ): List<ParsedWhatsAppMessage> {
        if (packageName !in WHATSAPP_PACKAGES) return emptyList()
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return emptyList()

        val extras = notification.extras ?: return emptyList()
        // `when` is the message time and survives re-posts; postTime changes on every notification update
        val messageTimeMillis = notification.`when`.takeIf { it in 1..postTimeMillis } ?: postTimeMillis

        // 1. Prefer NotificationCompat.MessagingStyle (richest multi-message payload)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val convTitle = messagingStyle.conversationTitle?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            val fallbackTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val styleMessages = messagingStyle.messages.map { msg ->
                RawStyleMessage(
                    senderName = msg.person?.name?.toString(),
                    text = msg.text?.toString(),
                    timestampMillis = msg.timestamp
                )
            }
            val parsedStyle = parseMessagingStyleMessages(
                packageName = packageName,
                isGroupConversation = messagingStyle.isGroupConversation,
                conversationTitle = convTitle,
                fallbackTitle = fallbackTitle,
                messages = styleMessages,
                postTimeMillis = messageTimeMillis
            )
            if (parsedStyle.isNotEmpty()) return parsedStyle
        }

        // 2. Fallback to standard EXTRA_TITLE / EXTRA_TEXT / EXTRA_TEXT_LINES
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString() }
            .orEmpty()
        if (lines.isNotEmpty()) {
            val parsedLines = parseTextLinesFallback(
                packageName = packageName,
                rawTitle = title,
                conversationTitle = convTitle,
                lines = lines,
                postTimeMillis = messageTimeMillis
            )
            if (parsedLines.isNotEmpty()) return parsedLines
        }

        val parsed = parseChatText(title, text, convTitle) ?: return emptyList()
        val groupKey = TurkishTextUtils.normalizeGroupKey(parsed.groupDisplayName)
        return listOf(
            ParsedWhatsAppMessage(
                groupKey = groupKey,
                groupDisplayName = parsed.groupDisplayName,
                senderName = parsed.senderName,
                messageText = parsed.messageText,
                timestampMillis = messageTimeMillis,
                dedupKey = buildDedupKey(groupKey, parsed.senderName, parsed.messageText, messageTimeMillis),
                packageName = packageName,
                isGroup = parsed.isGroup
            )
        )
    }
}

