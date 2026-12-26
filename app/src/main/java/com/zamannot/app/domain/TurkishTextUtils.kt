package com.zamannot.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

data class DeadlineCountdownInfo(
    val text: String,
    val isUrgent: Boolean,
    val isOverdue: Boolean
)

object TurkishTextUtils {
    val TR_LOCALE: Locale = Locale.forLanguageTag("tr-TR")
    val DEFAULT_ZONE_ID: ZoneId = ZoneId.of("Europe/Istanbul")

    private val TIME_SHORT_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", TR_LOCALE)
    private val DATE_SHORT_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM", TR_LOCALE)
    private val DATE_TIME_SHORT_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM HH:mm", TR_LOCALE)
    private val DATE_FULL_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", TR_LOCALE)

    private val UNREAD_BADGE_REGEX = Regex(
        """\s*\(\s*\d+\s*(?:yeni\s*)?(?:mesaj|message|messages|okunmamış|unread)\s*\)\s*$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val TURKISH_SUFFIXES = listOf(
        "cılar", "ciler", "cular", "cüler",
        "çılar", "çiler", "çular", "çüler",
        "cılık", "cilik", "culuk", "cülük",
        "ımız", "imiz", "umuz", "ümüz",
        "ları", "leri",
        "mız", "miz", "muz", "müz",
        "lar", "ler",
        "lık", "lik", "luk", "lük",
        "nın", "nin", "nun", "nün",
        "dan", "den", "tan", "ten",
        "çı", "çi", "çu", "çü",
        "cı", "ci", "cu", "cü",
        "ın", "in", "un", "ün",
        "ım", "im", "um", "üm",
        "da", "de", "ta", "te",
        "ya", "ye", "yı", "yi", "yu", "yü",
        "a", "e", "ı", "i", "u", "ü"
    )

    fun lowercaseTr(text: String): String {
        return text
            .lowercase(TR_LOCALE)
            .replace("\u0307", "")
    }

    fun asciiFoldTr(text: String): String {
        return lowercaseTr(text)
            .replace('ç', 'c')
            .replace('ğ', 'g')
            .replace('ı', 'i')
            .replace('ö', 'o')
            .replace('ş', 's')
            .replace('ü', 'u')
    }

    fun capitalizeTitleTr(text: String): String {
        return text.trim()
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                lowercaseTr(word).replaceFirstChar { ch ->
                    ch.titlecase(TR_LOCALE)
                }
            }
    }

    fun normalizeGroupKey(displayName: String): String {
        val cleaned = displayName
            .replace(UNREAD_BADGE_REGEX, "")
            .trim()
            .replace(Regex("""\s+"""), " ")
        return lowercaseTr(cleaned)
    }

    fun cleanGroupDisplayName(rawTitle: String): String {
        return rawTitle
            .replace(UNREAD_BADGE_REGEX, "")
            .trim()
            .replace(Regex("""\s+"""), " ")
    }

    fun stemTurkishWord(word: String): String {
        var folded = asciiFoldTr(word).trim()
        if (folded.length <= 4) return folded

        var changed = true
        var iterations = 0
        while (changed && iterations < 3 && folded.length > 4) {
            changed = false
            iterations++
            for (suffix in TURKISH_SUFFIXES) {
                val foldedSuffix = asciiFoldTr(suffix)
                if (folded.endsWith(foldedSuffix) && folded.length - foldedSuffix.length >= 4) {
                    folded = folded.removeSuffix(foldedSuffix)
                    changed = true
                    break
                }
            }
        }
        return folded
    }

    fun tokenizeFolded(text: String): List<String> {
        return asciiFoldTr(text)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.isNotBlank() }
    }

    fun matchesKeywordSmart(text: String, keyword: String): Boolean {
        val foldedText = asciiFoldTr(text).replace(Regex("""\s+"""), " ").trim()
        val foldedKeyword = asciiFoldTr(keyword).replace(Regex("""\s+"""), " ").trim()
        if (foldedText.isEmpty() || foldedKeyword.isEmpty()) return false

        // Direct phrase substring match with relaxed boundary
        if (foldedKeyword.contains(" ")) {
            if (foldedText.contains(foldedKeyword)) return true
            val kwTokens = tokenizeFolded(keyword)
            val textTokens = tokenizeFolded(text)
            return kwTokens.isNotEmpty() && kwTokens.all { kwTok ->
                val kwStem = stemTurkishWord(kwTok)
                textTokens.any { tTok ->
                    val tStem = stemTurkishWord(tTok)
                    tTok == kwTok || tStem == kwStem || (kwStem.length >= 4 && tTok.startsWith(kwStem))
                }
            }
        }

        val textTokens = tokenizeFolded(text)
        val kwStem = stemTurkishWord(foldedKeyword)

        return textTokens.any { token ->
            if (token == foldedKeyword) return@any true
            val tokenStem = stemTurkishWord(token)
            if (tokenStem == kwStem && kwStem.length >= 3) return@any true
            if (kwStem.length >= 4 && token.startsWith(kwStem)) return@any true
            if (kwStem.length >= 5 && tokenStem.length >= 5 && foldedKeyword.startsWith(tokenStem)) {
                return@any true
            }
            false
        }
    }

    fun turkishTimeLocativeSuffix(hour: Int, minute: Int): String {
        val numberToPronounce = if (minute == 0) hour else minute
        return when {
            numberToPronounce == 0 -> "'da" // sıfır
            numberToPronounce == 10 -> "'da" // on
            numberToPronounce == 20 -> "'de" // yirmi
            numberToPronounce == 30 -> "'da" // otuz
            numberToPronounce == 40 -> "'ta" // kırk
            numberToPronounce == 50 -> "'de" // elli
            else -> when (numberToPronounce % 10) {
                1, 2, 7, 8 -> "'de" // bir, iki, yedi, sekiz
                3, 4, 5 -> "'te" // üç, dört, beş
                6, 9 -> "'da" // altı, dokuz
                else -> "'da"
            }
        }
    }

    fun formatTimeShort(millis: Long, zoneId: ZoneId = DEFAULT_ZONE_ID): String {
        return Instant.ofEpochMilli(millis).atZone(zoneId).format(TIME_SHORT_FORMATTER)
    }

    fun formatDateShort(millis: Long, zoneId: ZoneId = DEFAULT_ZONE_ID): String {
        return Instant.ofEpochMilli(millis).atZone(zoneId).format(DATE_SHORT_FORMATTER).trimEnd('.')
    }

    fun formatDateTimeShort(millis: Long, zoneId: ZoneId = DEFAULT_ZONE_ID): String {
        return Instant.ofEpochMilli(millis).atZone(zoneId).format(DATE_TIME_SHORT_FORMATTER)
    }

    fun formatDateFull(millis: Long, zoneId: ZoneId = DEFAULT_ZONE_ID): String {
        return Instant.ofEpochMilli(millis).atZone(zoneId).format(DATE_FULL_FORMATTER)
    }

    fun formatDeadlineCountdown(
        targetMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = DEFAULT_ZONE_ID
    ): DeadlineCountdownInfo {
        val diffMillis = targetMillis - nowMillis
        val isOverdue = diffMillis < 0L
        val isUrgent = !isOverdue && diffMillis <= 24L * 3600_000L

        if (isOverdue) {
            return DeadlineCountdownInfo(
                text = "Süresi geçti",
                isUrgent = false,
                isOverdue = true
            )
        }

        if (diffMillis < 60L * 60_000L) {
            val mins = (diffMillis / 60_000L).coerceAtLeast(1L)
            return DeadlineCountdownInfo(
                text = "$mins dk içinde bitiyor",
                isUrgent = true,
                isOverdue = false
            )
        }

        if (diffMillis < 6L * 3600_000L) {
            val totalMins = diffMillis / 60_000L
            val hours = totalMins / 60L
            val remMins = totalMins % 60L
            val label = if (remMins == 0L) {
                "$hours saat içinde bitiyor"
            } else {
                "$hours saat $remMins dk içinde bitiyor"
            }
            return DeadlineCountdownInfo(
                text = label,
                isUrgent = true,
                isOverdue = false
            )
        }

        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val targetZdt = Instant.ofEpochMilli(targetMillis).atZone(zoneId)
        val daysBetween = ChronoUnit.DAYS.between(nowZdt.toLocalDate(), targetZdt.toLocalDate())
        val timeStr = targetZdt.format(TIME_SHORT_FORMATTER)
        val suffix = turkishTimeLocativeSuffix(targetZdt.hour, targetZdt.minute)

        val text = when {
            daysBetween <= 0L -> "Bugün $timeStr$suffix bitiyor"
            daysBetween == 1L -> "Yarın $timeStr$suffix bitiyor"
            else -> {
                val shortDate = targetZdt.format(DATE_SHORT_FORMATTER).trimEnd('.')
                "$daysBetween gün sonra bitiyor ($shortDate)"
            }
        }

        return DeadlineCountdownInfo(
            text = text,
            isUrgent = isUrgent,
            isOverdue = false
        )
    }
}

