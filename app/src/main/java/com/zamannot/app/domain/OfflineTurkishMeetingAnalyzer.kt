package com.zamannot.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class OfflineTurkishMeetingAnalyzer(
    private val zoneId: ZoneId = ZoneId.of("Europe/Istanbul")
) {
    private val displayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val displayDateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

    private val meetingKeywords = listOf(
        "toplantı", "toplanti", "meeting", "buluşma", "bulusma", "görüşme", "gorusme",
        "zoom", "google meet", "meet", "discord", "teams", "sunum", "etkinlik",
        "toplanalım", "toplanalim", "toplanıyoruz", "toplaniyoruz", "toplanak",
        "yayın", "yayin", "ders", "sprint", "daily", "standup", "call", "çağrı", "cagri",
        "seminer", "workshop", "atölye", "atolye", "çalışma", "calisma", "konferans",
        "proje görüşmesi", "ekip görüşmesi", "online görüşme", "oturum", "prova", "etüt", "etut"
    )

    private val pastTenseMarkers = listOf(
        "dün ", "dun ", "dünkü", "dunku", "geçen hafta", "gecen hafta", "geçen gün", "gecen gun",
        "geçen ay", "gecen ay", "evvelki", "önceki toplantı", "onceki toplanti",
        "yaptık", "yaptik", "bitirdik", "bitti", "toplantıdaydık", "toplantidaydik",
        "güzel geçti", "guzel gecti", "iyi geçti", "iyi gecti", "katıldım", "katildim",
        "kaçırmışım", "kacirmisim", "kayıttaydı", "kayittaydi", "yapıldı", "yapildi"
    )

    private val futurePivotMarkers = listOf(
        "ama yarın", "ama yarin", "bir dahaki", "bir sonraki", "haftaya", "yarınki", "yarinki",
        "bugünkü", "bugunku", "şimdi ", "simdi ", "gelecek", "yeni toplantı", "yeni toplanti"
    )

    private val cancellationKeywords = listOf(
        "iptal", "yapmıyoruz", "yapmiyoruz", "yapmayalım", "yapmayalim",
        "vazgeçtik", "vazgectik", "olmayacak", "yapılmayacak", "yapilmayacak",
        "toplantı yok", "toplanti yok", "toplantı ertelendi", "toplanti ertelendi"
    )

    private val rescheduleKeywords = listOf(
        "pardon", "değişti", "degisti", "değiştirdik", "degistirdik",
        "aldık", "aldik", "çektik", "cektik", "kaydırdık", "kaydirdik",
        "ertelendi", "erteledik", "güncellendi", "guncellendi", "düzeltme", "duzeltme",
        "yok ", "yerine "
    )

    private val discussionKeywords = listOf(
        "mı olsun", "mi olsun", "mu olsun", "mü olsun",
        "olsun mu", "olsun mı", "uygun mu", "uygun mı",
        "müsait misiniz", "musait misiniz", "müsait mi", "musait mi",
        "kaçta", "kacta", "ne zaman", "hangisi", "hangisi olur",
        "olabilir mi", "yapalım mı", "yapalim mi", "yapsak mı", "yapsak mi",
        "olur mu", "olur mı", "veya", "ya da", "yoksa", "düşünüyorum", "dusunuyorum",
        "bakarız", "bakariz", "konuşuruz", "konusuruz", "belki", "olabilir"
    )

    private val confirmationKeywords = listOf(
        "tamamdır", "tamamdir", "tamam", "anlaştık", "anlastik", "kesinleşti", "kesinlesti",
        "kesin", "kararlaştırdık", "kararlastirdik", "kararlaştırıldı", "kararlastirildi",
        "netleşti", "netlesti", "net", "o zaman", "yapıyoruz", "yapiyoruz", "buluşuyoruz",
        "bulusuyoruz", "toplanıyoruz", "toplaniyoruz", "uygun", "süper", "super", "harika",
        "+1", "okey", "ok", "aynen", "evet", "belirlendi", "başlıyor", "basliyor",
        "başlayacak", "baslayacak", "görüşürüz", "gorusuruz", "oldu", "olsun",
        "aldık", "aldik", "çektik", "cektik", "ayarladık", "ayarladik", "sabitledik"
    )

    private val weekdayMap = mapOf(
        "pazartesi" to DayOfWeek.MONDAY,
        "pzt" to DayOfWeek.MONDAY,
        "salı" to DayOfWeek.TUESDAY,
        "sali" to DayOfWeek.TUESDAY,
        "çarşamba" to DayOfWeek.WEDNESDAY,
        "carsamba" to DayOfWeek.WEDNESDAY,
        "perşembe" to DayOfWeek.THURSDAY,
        "persembe" to DayOfWeek.THURSDAY,
        "cuma" to DayOfWeek.FRIDAY,
        "cumartesi" to DayOfWeek.SATURDAY,
        "cmt" to DayOfWeek.SATURDAY,
        "pazar" to DayOfWeek.SUNDAY
    )

    private val monthMap = mapOf(
        "ocak" to 1, "şubat" to 2, "subat" to 2, "mart" to 3, "nisan" to 4,
        "mayıs" to 5, "mayis" to 5, "haziran" to 6, "temmuz" to 7,
        "ağustos" to 8, "agustos" to 8, "eylül" to 9, "eylul" to 9,
        "ekim" to 10, "kasım" to 11, "kasim" to 11, "aralık" to 12, "aralik" to 12
    )

    private data class ParsedTime(
        val hour: Int,
        val minute: Int,
        val explicitPeriod: PeriodHint,
        val rawSnippet: String
    ) {
        fun formatted(): String = String.format(TurkishTextUtils.TR_LOCALE, "%02d:%02d", hour, minute)
    }

    private enum class PeriodHint {
        NONE, MORNING, NOON, AFTERNOON, EVENING, NIGHT
    }

    private val hhmmRegex = Regex("""(?<!\d)([01]?\d|2[0-3])[:.]([0-5]\d)(?!\d)""")
    private val saatWordRegex = Regex(
        """\bsaat\s+([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
        RegexOption.IGNORE_CASE
    )
    private val periodTimeRegex = Regex(
        """\b(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
        RegexOption.IGNORE_CASE
    )
    private val spokenHalfRegex = Regex(
        """(?<!\d)([01]?\d|2[0-3])\s+(buçuk|bucuk|çeyrek|ceyrek)(?:ta|te|da|de|'ta|'te|'da|'de|'a|'e|\b)""",
        RegexOption.IGNORE_CASE
    )
    private val suffixedHourRegex = Regex(
        """(?<!\d)([01]?\d|2[0-3])\s*(?:'|’)?\s*(?:de|da|te|ta|ye|ya|e|a|gibi|civari|civarı|kadar|sularında|sularinda)(?=\s|$|[.,!?;:])""",
        RegexOption.IGNORE_CASE
    )
    private val dayMonthNumericRegex = Regex("""(?<!\d)([0-3]?\d)[./]([01]?\d)(?:[./](20\d{2}))?(?!\d)""")
    private val dayMonthWordRegex = Regex(
        """(?<!\d)([0-3]?\d)\s+(ocak|şubat|subat|mart|nisan|mayıs|mayis|haziran|temmuz|ağustos|agustos|eylül|eylul|ekim|kasım|kasim|aralık|aralik)(?:\s+(20\d{2}))?""",
        RegexOption.IGNORE_CASE
    )
    private val durationNoiseRegex = Regex(
        """(?<!\d)\d+\s*(?:saat\s+(?:sürdü|surdu|sürecek|surecek|çalıştık|calistik|bekledik|oturduk|kaldık|kaldik)|saatlik|dk|dakika|saniye|tl|lira|₺|usd|eur|kişi|kisi|gün|gun|hafta|ay|yıl|yil|sınıf|sinif|numara|yaşında|yasinda|gb|mb|%|adet|tane)""",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        groupDisplayName: String,
        messages: List<AnalyzerMessage>,
        activeMeeting: ActiveMeetingContext?,
        nowMillis: Long = System.currentTimeMillis()
    ): MeetingAnalysisResult? {
        if (messages.isEmpty()) return null
        val latest = messages.last()
        val latestLower = TurkishTextUtils.lowercaseTr(latest.text)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)

        // Check meeting context in latest message, active meeting, or recent 45 min messages
        val recentWindowCutoff = latest.timestampMillis - 45 * 60_000L
        val recentContextMessages = messages.filter { it.timestampMillis >= recentWindowCutoff }
        val latestHasMeetingWord = hasMeetingKeyword(latestLower)
        val recentHasMeetingWord = recentContextMessages.any { hasMeetingKeyword(TurkishTextUtils.lowercaseTr(it.text)) }
        val hasMeetingContext = latestHasMeetingWord || recentHasMeetingWord || activeMeeting != null

        if (!hasMeetingContext) return null

        // Check past tense rejection on latest message
        if (isPastTenseMessage(latestLower)) {
            return null
        }

        // Extract date and times from latest message
        val parsedDate = parseDate(latestLower, nowZdt.toLocalDate())
        val parsedTimes = extractTimes(latest.text, latestLower, parsedDate, nowZdt)

        val isCancel = hasCancellationIntent(latestLower)
        val isQuestion = isDiscussionOrQuestion(latestLower)
        val isConfirm = hasConfirmationIntent(latestLower)
        val isReschedule = hasRescheduleIntent(latestLower)

        val title = inferMeetingTitle(latest.text, activeMeeting, recentContextMessages)
        val existingCandidates = activeMeeting?.candidateTimes?.toMutableList() ?: mutableListOf()

        // 1. Cancellation check (only if no replacement new time is proposed)
        if (isCancel && parsedTimes.isEmpty() && activeMeeting != null) {
            return MeetingAnalysisResult(
                status = MeetingStatus.CANCELLED,
                title = title,
                candidateTimes = existingCandidates,
                confirmedTimeMillis = activeMeeting.meetingTimeMillis,
                noteSummary = "$groupDisplayName · Toplantı iptal edildi (${latest.sender}).",
                sourceSender = latest.sender,
                sourceMessageText = latest.text,
                sourceMessageTimeMillis = latest.timestampMillis,
                discussionTrail = buildTrail(recentContextMessages),
                engine = AnalysisEngine.OFFLINE_NLP
            )
        }

        // 2. If latest message has multiple candidate times OR question/negotiation phrasing
        if (parsedTimes.size >= 2 || (isQuestion && (parsedTimes.isNotEmpty() || latestHasMeetingWord || activeMeeting != null))) {
            val newCandidateLabels = parsedTimes.map { formatCandidateLabel(it, parsedDate, nowZdt) }
            val mergedCandidates = (existingCandidates + newCandidateLabels)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            if (mergedCandidates.isEmpty() && !latestHasMeetingWord) return null

            return MeetingAnalysisResult(
                status = MeetingStatus.DISCUSSING,
                title = title,
                candidateTimes = mergedCandidates,
                confirmedTimeMillis = null,
                noteSummary = if (mergedCandidates.isNotEmpty()) {
                    "Tartışılan saatler: ${mergedCandidates.joinToString(", ")}"
                } else {
                    "Toplantı saati grupta konuşuluyor, henüz kesinleşmedi."
                },
                sourceSender = latest.sender,
                sourceMessageText = latest.text,
                sourceMessageTimeMillis = latest.timestampMillis,
                discussionTrail = buildTrail(recentContextMessages),
                engine = AnalysisEngine.OFFLINE_NLP
            )
        }

        // 3. Reschedule of an existing confirmed meeting
        if (activeMeeting?.status == MeetingStatus.CONFIRMED && parsedTimes.size == 1 && (isReschedule || isConfirm || latestHasMeetingWord)) {
            val resolved = resolveFutureDateTime(parsedTimes.first(), parsedDate, nowZdt)
            if (resolved != null) {
                val formatted = resolved.format(displayDateTimeFormatter)
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(resolved.format(displayTimeFormatter)),
                    confirmedTimeMillis = resolved.toInstant().toEpochMilli(),
                    noteSummary = "$groupDisplayName · $title yeni saatiyle güncellendi: $formatted",
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP,
                    isReschedule = true
                )
            }
        }

        // 4. Single time found in latest message (direct announcement or decision)
        if (parsedTimes.size == 1 && !isQuestion) {
            val resolved = resolveFutureDateTime(parsedTimes.first(), parsedDate, nowZdt) ?: return null
            val formattedTime = resolved.format(displayTimeFormatter)
            val formattedDateTime = resolved.format(displayDateTimeFormatter)

            val strongAnnouncement = latestHasMeetingWord || isConfirm || isReschedule ||
                activeMeeting?.status == MeetingStatus.DISCUSSING ||
                Regex("""\b(var|oluyor|yapılacak|yapilacak|başlıyor|basliyor|kuruluyor|açılıyor|aciliyor|atacağım|atacagim)\b""")
                    .containsMatchIn(latestLower)

            if (strongAnnouncement) {
                val wasRescheduled = activeMeeting?.status == MeetingStatus.CONFIRMED &&
                    activeMeeting.meetingTimeMillis != resolved.toInstant().toEpochMilli()
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(formattedTime),
                    confirmedTimeMillis = resolved.toInstant().toEpochMilli(),
                    noteSummary = if (wasRescheduled) {
                        "$groupDisplayName · $title saati $formattedDateTime olarak güncellendi."
                    } else {
                        "$groupDisplayName · $title — $formattedDateTime tarihinde kesinleşti."
                    },
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP,
                    isReschedule = wasRescheduled
                )
            } else {
                // Single bare time without clear confirmation word -> mark as discussing so we never prematurely fire alarm
                val merged = (existingCandidates + formattedTime).distinct()
                return MeetingAnalysisResult(
                    status = MeetingStatus.DISCUSSING,
                    title = title,
                    candidateTimes = merged,
                    confirmedTimeMillis = null,
                    noteSummary = "Olası saat belirtildi: $formattedTime (onay bekleniyor)",
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP
                )
            }
        }

        // 5. Confirmation word without repeating the time while a meeting is DISCUSSING
        if (isConfirm && !isQuestion && parsedTimes.isEmpty() && activeMeeting?.status == MeetingStatus.DISCUSSING) {
            val candidateToConfirm = pickBestCandidateToConfirm(activeMeeting, recentContextMessages, nowZdt)
            if (candidateToConfirm != null) {
                val formattedDateTime = candidateToConfirm.format(displayDateTimeFormatter)
                val formattedTime = candidateToConfirm.format(displayTimeFormatter)
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(formattedTime),
                    confirmedTimeMillis = candidateToConfirm.toInstant().toEpochMilli(),
                    noteSummary = "$groupDisplayName · $title — $formattedDateTime olarak kararlaştırıldı.",
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP
                )
            }
        }

        return null
    }

    private fun hasMeetingKeyword(lowerText: String): Boolean {
        return meetingKeywords.any { kw ->
            lowerText.contains(kw) || TurkishTextUtils.asciiFoldTr(lowerText).contains(TurkishTextUtils.asciiFoldTr(kw))
        }
    }

    private fun isPastTenseMessage(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        val hasPast = pastTenseMarkers.any { marker ->
            val fMarker = TurkishTextUtils.asciiFoldTr(marker)
            folded.contains(fMarker)
        }
        if (!hasPast) return false
        val hasFuturePivot = futurePivotMarkers.any { marker ->
            folded.contains(TurkishTextUtils.asciiFoldTr(marker))
        }
        return !hasFuturePivot
    }

    private fun hasCancellationIntent(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return cancellationKeywords.any { folded.contains(TurkishTextUtils.asciiFoldTr(it)) }
    }

    private fun hasRescheduleIntent(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return rescheduleKeywords.any { folded.contains(TurkishTextUtils.asciiFoldTr(it)) }
    }

    private fun isDiscussionOrQuestion(lowerText: String): Boolean {
        if (lowerText.contains("?")) return true
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        if (discussionKeywords.any { folded.contains(TurkishTextUtils.asciiFoldTr(it)) }) return true
        // Standalone Turkish question particles "mı / mi / mu / mü"
        return Regex("""\b(mı|mi|mu|mü)\b""").containsMatchIn(lowerText)
    }

    private fun hasConfirmationIntent(lowerText: String): Boolean {
        // Guard: "olsun mu?" is a question, NOT a confirmation
        val stripped = lowerText
            .replace(Regex("""\b(olsun|uygun|olur|yapalım|yapalim)\s+(mı|mi|mu|mü)\b"""), "")
        val folded = TurkishTextUtils.asciiFoldTr(stripped)
        if (stripped.contains("+1")) return true
        return confirmationKeywords.any { kw ->
            val fKw = TurkishTextUtils.asciiFoldTr(kw)
            Regex("""(?<![a-z0-9])${Regex.escape(fKw)}(?![a-z0-9])""").containsMatchIn(folded)
        }
    }

    private fun extractTimes(
        originalText: String,
        lowerText: String,
        parsedDate: LocalDate?,
        nowZdt: ZonedDateTime
    ): List<ParsedTime> {
        // Remove duration/price noise before scanning for times
        val sanitized = durationNoiseRegex.replace(lowerText) { " ".repeat(it.value.length) }
        val results = mutableListOf<ParsedTime>()
        val usedRanges = mutableListOf<IntRange>()

        fun overlaps(range: IntRange): Boolean = usedRanges.any { it.first <= range.last && range.first <= it.last }

        val globalPeriod = detectPeriodHint(sanitized)

        // 1. Period + explicit time (e.g. "akşam 8'de", "akşam 8 buçuk", "öğleden sonra 3")
        for (match in periodTimeRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val period = detectPeriodHint(match.groupValues[1])
            val rawHour = match.groupValues[2].toIntOrNull() ?: continue
            val explicitMin = match.groupValues[3].toIntOrNull()
            val wordMin = match.groupValues[4]
            val minute = explicitMin ?: when {
                wordMin.startsWith("bu") -> 30
                wordMin.startsWith("çe") || wordMin.startsWith("ce") -> 15
                else -> 0
            }
            val hour = normalizeHourWithPeriod(rawHour, period, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, period, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 2. "saat 15", "saat 15:30", "saat 8 buçuk"
        for (match in saatWordRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val explicitMin = match.groupValues[2].toIntOrNull()
            val wordMin = match.groupValues[3]
            val minute = explicitMin ?: when {
                wordMin.startsWith("bu") -> 30
                wordMin.startsWith("çe") || wordMin.startsWith("ce") -> 15
                else -> 0
            }
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 3. Explicit HH:MM or HH.MM (avoid date patterns like DD.MM when preceded/followed by day-month)
        val dateRanges = dayMonthNumericRegex.findAll(sanitized)
            .filter {
                val a = it.groupValues[1].toIntOrNull() ?: 99
                val b = it.groupValues[2].toIntOrNull() ?: 99
                a in 1..31 && b in 1..12 && (sanitized.substring(it.range).contains("/"))
            }
            .map { it.range }
            .toList()

        for (match in hhmmRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            if (dateRanges.any { it.first <= match.range.last && match.range.first <= it.last }) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val minute = match.groupValues[2].toIntOrNull() ?: continue
            // Skip numeric dates like "26.12" when next token is a Turkish month or preceded by "tarih" or clearly day.month (1..31.01..12 with dot and month <= 12 and hour > 23)
            val separator = if (match.value.contains('.')) '.' else ':'
            if (separator == '.' && rawHour > 23) continue
            if (separator == '.' && rawHour in 1..31 && minute in 1..12 && lowerText.contains("tarih")) continue

            val hour = if (rawHour in 1..11 && globalPeriod != PeriodHint.NONE) {
                normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            } else {
                rawHour
            }
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 4. Spoken half/quarter (e.g. "8 buçuk", "8 buçukta", "9 çeyrekte")
        for (match in spokenHalfRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val word = match.groupValues[2]
            val minute = if (word.startsWith("bu")) 30 else 15
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 5. Suffixed hours (e.g. "17'de", "8'de", "20de", "7 gibi")
        for (match in suffixedHourRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            // Avoid day-of-month numbers right before month names or "gün"
            val afterIdx = match.range.last + 1
            val afterSnippet = if (afterIdx < sanitized.length) sanitized.substring(afterIdx).trimStart() else ""
            if (monthMap.keys.any { afterSnippet.startsWith(it) }) continue
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23) {
                results.add(ParsedTime(hour, 0, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        return results.distinctBy { it.hour to it.minute }
    }

    private fun detectPeriodHint(lowerText: String): PeriodHint {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return when {
            folded.contains("ogleden sonra") -> PeriodHint.AFTERNOON
            folded.contains("aksam") -> PeriodHint.EVENING
            folded.contains("gece") -> PeriodHint.NIGHT
            folded.contains("sabah") -> PeriodHint.MORNING
            folded.contains("oglen") || folded.contains("ogle") -> PeriodHint.NOON
            else -> PeriodHint.NONE
        }
    }

    private fun normalizeHourWithPeriod(
        rawHour: Int,
        period: PeriodHint,
        parsedDate: LocalDate?,
        nowZdt: ZonedDateTime
    ): Int {
        if (rawHour >= 13 || rawHour == 0) return rawHour
        return when (period) {
            PeriodHint.MORNING -> if (rawHour == 12) 0 else rawHour
            PeriodHint.NOON -> if (rawHour < 11) rawHour + 12 else rawHour
            PeriodHint.AFTERNOON, PeriodHint.EVENING -> if (rawHour < 12) rawHour + 12 else rawHour
            PeriodHint.NIGHT -> when {
                rawHour == 12 -> 0
                rawHour in 8..11 -> rawHour + 12
                else -> rawHour
            }
            PeriodHint.NONE -> {
                // Smart Turkish colloquial inference: 1..7 almost always means 13..19
                if (rawHour in 1..7) {
                    rawHour + 12
                } else if (rawHour in 8..11) {
                    // For 8..11 without explicit period, prefer evening if morning already passed today
                    val targetDate = parsedDate ?: nowZdt.toLocalDate()
                    val morningCandidate = ZonedDateTime.of(targetDate, LocalTime.of(rawHour, 0), zoneId)
                    if (targetDate == nowZdt.toLocalDate() && morningCandidate.isBefore(nowZdt.plusMinutes(1))) {
                        rawHour + 12
                    } else {
                        rawHour
                    }
                } else {
                    rawHour
                }
            }
        }
    }

    private fun parseDate(lowerText: String, today: LocalDate): LocalDate? {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        when {
            folded.contains("obur gun") || folded.contains("ertesi gun") -> return today.plusDays(2)
            folded.contains("yarin") -> return today.plusDays(1)
            folded.contains("bugun") || folded.contains("bu aksam") || folded.contains("bu gece") -> return today
        }

        // DD <monthName> [YYYY]
        dayMonthWordRegex.find(lowerText)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val month = monthMap[match.groupValues[2].lowercase(TurkishTextUtils.TR_LOCALE)]
            val year = match.groupValues[3].toIntOrNull() ?: today.year
            if (day != null && month != null) {
                return try {
                    var candidate = LocalDate.of(year, month, day)
                    if (match.groupValues[3].isBlank() && candidate.isBefore(today)) {
                        candidate = candidate.plusYears(1)
                    }
                    candidate
                } catch (_: Exception) {
                    null
                }
            }
        }

        // DD/MM[/YYYY]
        dayMonthNumericRegex.find(lowerText)?.let { match ->
            if (match.value.contains("/")) {
                val day = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val year = match.groupValues[3].toIntOrNull() ?: today.year
                if (day != null && month != null && day in 1..31 && month in 1..12) {
                    return try {
                        var candidate = LocalDate.of(year, month, day)
                        if (match.groupValues[3].isBlank() && candidate.isBefore(today)) {
                            candidate = candidate.plusYears(1)
                        }
                        candidate
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }

        // Weekdays (e.g. "pazartesi", "haftaya salı")
        val nextWeekOffset = folded.contains("haftaya") || folded.contains("gelecek hafta")
        for ((name, dow) in weekdayMap) {
            val fName = TurkishTextUtils.asciiFoldTr(name)
            if (Regex("""(?<![a-z])${Regex.escape(fName)}(?![a-z])""").containsMatchIn(folded)) {
                var daysAhead = (dow.value - today.dayOfWeek.value + 7) % 7
                if (daysAhead == 0 && nextWeekOffset) {
                    daysAhead = 7
                } else if (daysAhead == 0) {
                    daysAhead = 7
                }
                if (nextWeekOffset && daysAhead < 7) {
                    daysAhead += 7
                }
                return today.plusDays(daysAhead.toLong())
            }
        }

        return null
    }

    private fun resolveFutureDateTime(
        parsedTime: ParsedTime,
        parsedDate: LocalDate?,
        nowZdt: ZonedDateTime
    ): ZonedDateTime? {
        val targetDate = parsedDate ?: nowZdt.toLocalDate()
        val candidate = ZonedDateTime.of(targetDate, LocalTime.of(parsedTime.hour, parsedTime.minute), zoneId)
        val graceCutoff = nowZdt.minusMinutes(1)
        if (candidate.isAfter(graceCutoff)) {
            return candidate
        }
        // Strict past-time rejection! Never roll past times forward unless the user explicitly specified a future date
        return null
    }

    private fun formatCandidateLabel(
        parsedTime: ParsedTime,
        parsedDate: LocalDate?,
        nowZdt: ZonedDateTime
    ): String {
        return if (parsedDate != null && parsedDate != nowZdt.toLocalDate()) {
            val zdt = ZonedDateTime.of(parsedDate, LocalTime.of(parsedTime.hour, parsedTime.minute), zoneId)
            zdt.format(displayDateTimeFormatter)
        } else {
            parsedTime.formatted()
        }
    }

    private fun pickBestCandidateToConfirm(
        activeMeeting: ActiveMeetingContext,
        recentMessages: List<AnalyzerMessage>,
        nowZdt: ZonedDateTime
    ): ZonedDateTime? {
        // Check if there is a single clear candidate in activeMeeting
        val candidates = activeMeeting.candidateTimes
        if (candidates.size == 1) {
            return parseCandidateLabelToFuture(candidates.first(), nowZdt)
        }
        // Otherwise look back at the second-to-last message (most recent proposal before "tamam/olur/anlaştık")
        val prior = recentMessages.dropLast(1).asReversed()
        for (msg in prior) {
            val lower = TurkishTextUtils.lowercaseTr(msg.text)
            val date = parseDate(lower, nowZdt.toLocalDate())
            val times = extractTimes(msg.text, lower, date, nowZdt)
            if (times.size == 1) {
                val resolved = resolveFutureDateTime(times.first(), date, nowZdt)
                if (resolved != null) return resolved
            }
        }
        return null
    }

    private fun parseCandidateLabelToFuture(label: String, nowZdt: ZonedDateTime): ZonedDateTime? {
        val lower = TurkishTextUtils.lowercaseTr(label)
        val date = parseDate(lower, nowZdt.toLocalDate())
        val times = extractTimes(label, lower, date, nowZdt)
        if (times.isEmpty()) return null
        return resolveFutureDateTime(times.first(), date, nowZdt)
    }

    private fun inferMeetingTitle(
        latestText: String,
        activeMeeting: ActiveMeetingContext?,
        recentMessages: List<AnalyzerMessage>
    ): String {
        if (activeMeeting != null && activeMeeting.title.isNotBlank() && activeMeeting.title != "Toplantı") {
            return activeMeeting.title
        }
        val texts = listOf(latestText) + recentMessages.asReversed().map { it.text }
        for (text in texts) {
            val lower = TurkishTextUtils.asciiFoldTr(text)
            when {
                lower.contains("sunum") -> return "Sunum Toplantısı"
                lower.contains("proje") -> return "Proje Toplantısı"
                lower.contains("sprint") -> return "Sprint Toplantısı"
                lower.contains("daily") || lower.contains("standup") -> return "Daily Toplantısı"
                lower.contains("zoom") -> return "Zoom Toplantısı"
                lower.contains("discord") -> return "Discord Görüşmesi"
                lower.contains("google meet") || lower.contains("meet") -> return "Meet Toplantısı"
                lower.contains("teams") -> return "Teams Toplantısı"
                lower.contains("ders") -> return "Ders / Etüt"
                lower.contains("etkinlik") -> return "Etkinlik"
                lower.contains("seminer") -> return "Seminer"
                lower.contains("workshop") || lower.contains("atolye") -> return "Atölye / Workshop"
                lower.contains("bulusma") -> return "Buluşma"
                lower.contains("toplanti") || lower.contains("toplanalim") || lower.contains("toplaniyoruz") -> return "Toplantı"
            }
        }
        return "Toplantı"
    }

    private fun buildTrail(messages: List<AnalyzerMessage>): List<String> {
        return messages.takeLast(6).map { msg ->
            val timeStr = Instant.ofEpochMilli(msg.timestampMillis).atZone(zoneId).format(displayTimeFormatter)
            "[$timeStr] ${msg.sender}: ${msg.text}"
        }
    }
}
