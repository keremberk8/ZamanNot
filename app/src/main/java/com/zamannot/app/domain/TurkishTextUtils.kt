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

    /** "Bugün 20:00", "Yarın 20:00", "28 Ara Pazartesi 14:00"; a day-only plan never shows an invented hour. */
    fun formatPlanWhen(
        planMillis: Long,
        isAllDay: Boolean,
        nowMillis: Long,
        zoneId: ZoneId = DEFAULT_ZONE_ID
    ): String {
        val plan = Instant.ofEpochMilli(planMillis).atZone(zoneId)
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val day = when (ChronoUnit.DAYS.between(today, plan.toLocalDate())) {
            0L -> "Bugün"
            1L -> "Yarın"
            else -> plan.format(java.time.format.DateTimeFormatter.ofPattern("d MMM EEEE", TR_LOCALE))
        }
        return if (isAllDay) "$day · saat belli değil" else "$day ${plan.format(TIME_SHORT_FORMATTER)}"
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

    private val MEETING_URL_REGEX = Regex(
        """https?://(?:[\w-]+\.)?(?:zoom\.us|meet\.google\.com|teams\.microsoft\.com|teams\.live\.com|discord\.gg|discord\.com/channels|meet\.jit\.si|webex\.com|whereby\.com|us\d+web\.zoom\.us)[^\s<>"{}|\\^`\[\]]*""",
        RegexOption.IGNORE_CASE
    )
    private val GENERAL_URL_REGEX = Regex(
        """https?://[^\s<>"{}|\\^`\[\]]+""",
        RegexOption.IGNORE_CASE
    )

    fun extractMeetingUrl(text: String): String? {
        val raw = MEETING_URL_REGEX.find(text)?.value
            ?: if (asciiFoldTr(text).let {
                    it.contains("toplanti") || it.contains("meeting") || it.contains("link") ||
                        it.contains("katil") || it.contains("yayin") || it.contains("ders") ||
                        it.contains("seminer") || it.contains("webinar")
                }
            ) {
                GENERAL_URL_REGEX.find(text)?.value
            } else {
                null
            }
        return raw?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '>', '"', '\'')
            ?.takeIf { it.length > 10 }
    }

    fun detectMeetingPlatformLabel(url: String): String {
        val lower = url.lowercase(Locale.ROOT)
        return when {
            "meet.google.com" in lower -> "Google Meet"
            "zoom.us" in lower -> "Zoom"
            "teams.microsoft.com" in lower || "teams.live.com" in lower -> "Microsoft Teams"
            "discord.gg" in lower || "discord.com" in lower -> "Discord"
            "meet.jit.si" in lower -> "Jitsi Meet"
            "webex.com" in lower -> "Webex"
            "whereby.com" in lower -> "Whereby"
            else -> "Toplantı Linki"
        }
    }
}

object RepeatDays {
    const val MON = 1
    const val TUE = 2
    const val WED = 4
    const val THU = 8
    const val FRI = 16
    const val SAT = 32
    const val SUN = 64

    const val WEEKDAYS = MON or TUE or WED or THU or FRI
    const val WEEKEND = SAT or SUN
    const val EVERY_DAY = WEEKDAYS or WEEKEND

    val ORDERED_DAYS: List<Pair<Int, String>> = listOf(
        MON to "Pzt",
        TUE to "Sal",
        WED to "Çar",
        THU to "Per",
        FRI to "Cum",
        SAT to "Cmt",
        SUN to "Paz"
    )

    fun bitFor(dayOfWeek: java.time.DayOfWeek): Int = when (dayOfWeek) {
        java.time.DayOfWeek.MONDAY -> MON
        java.time.DayOfWeek.TUESDAY -> TUE
        java.time.DayOfWeek.WEDNESDAY -> WED
        java.time.DayOfWeek.THURSDAY -> THU
        java.time.DayOfWeek.FRIDAY -> FRI
        java.time.DayOfWeek.SATURDAY -> SAT
        java.time.DayOfWeek.SUNDAY -> SUN
    }

    fun matchesDate(mask: Int, date: java.time.LocalDate): Boolean {
        if (mask == 0) return false
        return (mask and bitFor(date.dayOfWeek)) != 0
    }

    fun toggleBit(mask: Int, bit: Int): Int = mask xor bit

    fun formatMaskTr(mask: Int): String {
        val clean = mask and EVERY_DAY
        return when (clean) {
            0 -> "Tek sefer"
            EVERY_DAY -> "Her gün"
            WEEKDAYS -> "Hafta içi"
            WEEKEND -> "Hafta sonu"
            else -> {
                val names = ORDERED_DAYS.filter { (bit, _) -> (clean and bit) != 0 }.map { it.second }
                if (names.isEmpty()) "Tek sefer" else "Her ${names.joinToString(", ")}"
            }
        }
    }

    fun computeNextTriggerMillis(
        baseTriggerMillis: Long,
        repeatDaysMask: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val cleanMask = repeatDaysMask and EVERY_DAY
        val baseZdt = Instant.ofEpochMilli(baseTriggerMillis).atZone(zoneId)
        val localTime = baseZdt.toLocalTime()
        if (cleanMask == 0) {
            if (baseTriggerMillis > nowMillis) return baseTriggerMillis
            val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
            var candidate = nowZdt.toLocalDate().atTime(localTime).atZone(zoneId)
            if (candidate.toInstant().toEpochMilli() <= nowMillis) {
                candidate = candidate.plusDays(1)
            }
            return candidate.toInstant().toEpochMilli()
        }

        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val startDate = nowZdt.toLocalDate()
        for (offset in 0..7) {
            val candidateDate = startDate.plusDays(offset.toLong())
            if ((cleanMask and bitFor(candidateDate.dayOfWeek)) == 0) continue
            val candidateMillis = candidateDate.atTime(localTime).atZone(zoneId).toInstant().toEpochMilli()
            if (candidateMillis > nowMillis) {
                return candidateMillis
            }
        }
        return startDate.plusDays(7).atTime(localTime).atZone(zoneId).toInstant().toEpochMilli()
    }
}

