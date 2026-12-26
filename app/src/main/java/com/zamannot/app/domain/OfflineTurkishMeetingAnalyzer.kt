package com.zamannot.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class OfflineTurkishMeetingAnalyzer(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val displayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val displayDateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", TurkishTextUtils.TR_LOCALE)

    private val meetingKeywords = listOf(
        "toplantı", "toplanti", "meeting", "buluşma", "bulusma", "görüşme", "gorusme",
        "buluşuyoruz", "bulusuyoruz", "buluşalım", "bulusalim", "buluşak", "bulusak",
        "görüşürüz", "gorusuruz", "görüşelim", "goruselim",
        "zoom", "google meet", "meet", "discord", "teams", "sunum", "etkinlik",
        "toplanalım", "toplanalim", "toplanıyoruz", "toplaniyoruz", "toplanak",
        "yayın", "yayin", "ders", "etüt", "etut", "sprint", "daily", "standup", "call", "çağrı", "cagri",
        "seminer", "webinar", "workshop", "atölye", "atolye", "çalışma", "calisma", "konferans",
        "proje görüşmesi", "ekip görüşmesi", "online görüşme", "proje", "oturum", "prova",
        "sınav", "sinav", "vize", "final", "quiz", "ödev", "odev", "teslim", "deadline",
        "mülakat", "mulakat", "staj", "randevu", "halı saha", "hali saha", "hackathon"
    )

    // Folded keywords that already have dedicated rich built-in titles
    private val builtInTitleKeywords = setOf(
        "toplanti", "toplanalim", "toplaniyoruz", "toplanak", "meeting",
        "bulusma", "bulusuyoruz", "bulusalim", "bulusak",
        "gorusme", "gorusuruz", "goruselim",
        "sunum", "proje", "sprint", "daily", "standup",
        "zoom", "discord", "google meet", "meet", "teams",
        "ders", "etut", "etkinlik", "seminer", "webinar", "workshop", "atolye", "yayin",
        "sinav", "vize", "final", "quiz", "odev", "teslim", "deadline",
        "mulakat", "staj", "randevu", "hali saha", "hackathon"
    )

    private val pastTenseMarkers = listOf(
        "dün ", "dun ", "dünkü", "dunku", "geçen hafta", "gecen hafta", "geçen gün", "gecen gun",
        "geçen ay", "gecen ay", "evvelki", "önceki toplantı", "onceki toplanti",
        "yaptık", "yaptik", "bitirdik", "bitti", "tamamlandı", "tamamlandi", "sona erdi",
        "toplantıdaydık", "toplantidaydik",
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
        "saat kaçta", "saat kacta", "kaçta", "kacta", "ne zaman", "hangisi", "hangisi olur",
        "olabilir mi", "yapalım mı", "yapalim mi", "yapsak mı", "yapsak mi",
        "var mı", "var mi", "olacak mı", "olacak mi",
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
        "ocak" to 1, "oca" to 1,
        "şubat" to 2, "subat" to 2, "şub" to 2, "sub" to 2,
        "mart" to 3, "mar" to 3,
        "nisan" to 4, "nis" to 4,
        "mayıs" to 5, "mayis" to 5, "may" to 5,
        "haziran" to 6, "haz" to 6,
        "temmuz" to 7, "tem" to 7,
        "ağustos" to 8, "agustos" to 8, "ağu" to 8, "agu" to 8,
        "eylül" to 9, "eylul" to 9, "eyl" to 9,
        "ekim" to 10, "eki" to 10,
        "kasım" to 11, "kasim" to 11, "kas" to 11,
        "aralık" to 12, "aralik" to 12, "ara" to 12
    )

    private val trailingUnitNoiseRegex = Regex(
        """^(?:kişi|kisi|gün|gun|hafta|ay|yıl|yil|dk|dakika|saniye|tl|lira|₺|usd|eur|saatlik|saat\s+(?:sür|sur|çalış|calis|bekle|otur|kal)|adet|tane|sayfa|soru|puan|km|mb|gb|%)(?![a-zçğıöşü])""",
        RegexOption.IGNORE_CASE
    )

    private val trailingMonthRegex = Regex(
        """^(?:ocak|şubat|subat|mart|nisan|mayıs|mayis|haziran|temmuz|ağustos|agustos|eylül|eylul|ekim|kasım|kasim|aralık|aralik|oca|şub|sub|mar|nis|may|haz|tem|ağu|agu|eyl|eki|kas|ara)\.?(?![a-zçğıöşü])""",
        RegexOption.IGNORE_CASE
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

    private val hourRangeRegex = Regex(
        """(?<![\d./-])(?:(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+)?(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s*[-–—]\s*([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(arası|arasi|arasında|arasinda|gibi|civari|civarı|sularında|sularinda|de|da|te|ta|'de|'da|'te|'ta|’de|’da|’te|’ta)(?=\s|$|[.,!?;:]))?(?![\d./-])""",
        RegexOption.IGNORE_CASE
    )
    private val alternativeTimeRegex = Regex(
        """(?<![\d./-])(?:(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+)?(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?(?:\s*(?:'|’)?\s*(?:de|da|te|ta|ye|ya|e|a)(?=\s))?\s+(?:veya|ya\s+da|yoksa)\s+(?:(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+)?(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?(?:\s*(?:'|’)?\s*(?:de|da|te|ta|ye|ya|e|a)(?=\s|$|[.,!?;:]))?(?![\d./-])""",
        RegexOption.IGNORE_CASE
    )
    private val questionPairHourRegex = Regex(
        """(?<![\d./-])([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s+(?:mı|mi|mu|mü)\s+(?:olsun\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?\s+(?:mı|mi|mu|mü)(?=\s|$|[.,!?;:])""",
        RegexOption.IGNORE_CASE
    )
    private val hhmmRegex = Regex("""(?<!\d)([01]?\d|2[0-3])[:.]([0-5]\d)(?!\d)""")
    private val saatWordRegex = Regex(
        """(?<![a-zçğıöşü])saat\s+([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
        RegexOption.IGNORE_CASE
    )
    private val periodTimeRegex = Regex(
        """(?<![a-zçğıöşü])(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
        RegexOption.IGNORE_CASE
    )
    private val spokenHalfRegex = Regex(
        """(?<!\d)([01]?\d|2[0-3])\s+(buçuk|bucuk|çeyrek|ceyrek)(?:ta|te|da|de|'ta|'te|'da|'de|'a|'e)?(?![a-zçğıöşü])""",
        RegexOption.IGNORE_CASE
    )
    private val suffixedHourRegex = Regex(
        """(?<!\d)([01]?\d|2[0-3])\s*(?:'|’)?\s*(?:de|da|te|ta|ye|ya|e|a|gibi|civari|civarı|kadar|sularında|sularinda)(?=\s|$|[.,!?;:])""",
        RegexOption.IGNORE_CASE
    )
    private val dayMonthNumericRegex = Regex("""(?<!\d)([0-3]?\d)[./]([01]?\d)(?:[./](20\d{2}))?(?!\d)""")
    private val dayMonthWordRegex = Regex(
        """(?<!\d)([0-3]?\d)\s+(ocak|şubat|subat|mart|nisan|mayıs|mayis|haziran|temmuz|ağustos|agustos|eylül|eylul|ekim|kasım|kasim|aralık|aralik|oca|şub|sub|mar|nis|may|haz|tem|ağu|agu|eyl|eki|kas|ara)\.?(?![a-zçğıöşü])(?:\s+(20\d{2}))?""",
        RegexOption.IGNORE_CASE
    )
    private val durationNoiseRegex = Regex(
        """(?<!\d)\d+(?:\s*(?:[-–—]|veya|ya\s+da)\s*\d+)?\s*(?:saat\s+(?:sürdü|surdu|sürecek|surecek|sürer|surer|çalıştık|calistik|bekledik|oturduk|kaldık|kaldik)|saatlik|dk|dakika|saniye|tl|lira|₺|usd|eur|kişi|kisi|gün|gun|hafta|ay|yıl|yil|sınıf|sinif|numara|yaşında|yasinda|gb|mb|%|adet|tane|sayfa|soru|puan|km)""",
        RegexOption.IGNORE_CASE
    )

    fun analyze(
        groupDisplayName: String,
        messages: List<AnalyzerMessage>,
        activeMeeting: ActiveMeetingContext?,
        nowMillis: Long = System.currentTimeMillis(),
        customKeywords: Set<String> = emptySet()
    ): MeetingAnalysisResult? {
        if (messages.isEmpty()) return null
        val latest = messages.last()
        val latestLower = TurkishTextUtils.lowercaseTr(latest.text)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)

        val parsedDate = parseDate(latestLower, nowZdt.toLocalDate())

        // Check meeting context in latest message, active meeting, recent 45 min messages, or explicit time question with date/period
        val recentWindowCutoff = latest.timestampMillis - 45 * 60_000L
        val recentContextMessages = messages.filter { it.timestampMillis >= recentWindowCutoff }

        val latestMatchedCustom = findMatchedCustomKeyword(latest.text, latestLower, customKeywords)
        val latestHasMeetingWord = hasBuiltInMeetingKeyword(latestLower) || latestMatchedCustom != null
        val recentMatchedCustom = recentContextMessages.asReversed().firstNotNullOfOrNull { msg ->
            findMatchedCustomKeyword(msg.text, TurkishTextUtils.lowercaseTr(msg.text), customKeywords)
        }
        val recentHasMeetingWord = recentContextMessages.any { msg ->
            hasBuiltInMeetingKeyword(TurkishTextUtils.lowercaseTr(msg.text))
        } || recentMatchedCustom != null
        val hasTimeQuestionWithDateOrPeriod = hasExplicitScheduleTimeQuestion(latestLower) &&
            (parsedDate != null || detectPeriodHint(latestLower) != PeriodHint.NONE || recentHasMeetingWord || activeMeeting != null)

        val hasMeetingContext = latestHasMeetingWord || recentHasMeetingWord || activeMeeting != null || hasTimeQuestionWithDateOrPeriod
        if (!hasMeetingContext) return null

        // Check past tense rejection on latest message
        if (isPastTenseMessage(latestLower)) {
            return null
        }

        // Extract times from latest message
        val parsedTimes = extractTimes(latest.text, latestLower, parsedDate, nowZdt)

        val isCancel = hasCancellationIntent(latestLower)
        val isQuestion = isDiscussionOrQuestion(latestLower)
        val isConfirm = hasConfirmationIntent(latestLower)
        val isReschedule = hasRescheduleIntent(latestLower)

        val matchedKeyword = latestMatchedCustom ?: recentMatchedCustom
        val title = inferMeetingTitle(latest.text, activeMeeting, recentContextMessages, customKeywords)
        val existingCandidates = activeMeeting?.candidateTimes?.toMutableList() ?: mutableListOf()
        val extractedMeetingUrl = recentContextMessages.asReversed()
            .firstNotNullOfOrNull { TurkishTextUtils.extractMeetingUrl(it.text) }

        // 1. Cancellation check (only if not asking a question and no replacement new time is proposed)
        if (isCancel && !isQuestion && parsedTimes.isEmpty() && activeMeeting != null) {
            return MeetingAnalysisResult(
                status = MeetingStatus.CANCELLED,
                title = title,
                candidateTimes = existingCandidates,
                confirmedTimeMillis = activeMeeting.meetingTimeMillis,
                noteSummary = "$groupDisplayName · $title iptal edildi (${latest.sender}).",
                sourceSender = latest.sender,
                sourceMessageText = latest.text,
                sourceMessageTimeMillis = latest.timestampMillis,
                discussionTrail = buildTrail(recentContextMessages),
                engine = AnalysisEngine.OFFLINE_NLP,
                matchedKeyword = matchedKeyword,
                meetingUrl = extractedMeetingUrl
            )
        }

        // 2. If latest message has multiple candidate times OR question/negotiation phrasing
        if (parsedTimes.size >= 2 || (isQuestion && (parsedTimes.isNotEmpty() || latestHasMeetingWord || hasTimeQuestionWithDateOrPeriod || activeMeeting != null))) {
            val newCandidateLabels = parsedTimes.map { formatCandidateLabel(it, parsedDate, nowZdt) }
            val mergedCandidates = (existingCandidates + newCandidateLabels)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            if (mergedCandidates.isEmpty() && !latestHasMeetingWord && !hasTimeQuestionWithDateOrPeriod) return null

            return MeetingAnalysisResult(
                status = MeetingStatus.DISCUSSING,
                title = title,
                candidateTimes = mergedCandidates,
                confirmedTimeMillis = null,
                noteSummary = if (mergedCandidates.isNotEmpty()) {
                    "Tartışılan saatler: ${mergedCandidates.joinToString(", ")}"
                } else {
                    "$title saati konuşuluyor, henüz kesinleşmedi."
                },
                sourceSender = latest.sender,
                sourceMessageText = latest.text,
                sourceMessageTimeMillis = latest.timestampMillis,
                discussionTrail = buildTrail(recentContextMessages),
                engine = AnalysisEngine.OFFLINE_NLP,
                matchedKeyword = matchedKeyword,
                meetingUrl = extractedMeetingUrl
            )
        }

        // 3. Reschedule of an existing confirmed meeting
        if (activeMeeting?.status == MeetingStatus.CONFIRMED && parsedTimes.size == 1 && (isReschedule || isConfirm || latestHasMeetingWord)) {
            val effectiveDate = parsedDate ?: inferInheritedDate(parsedTimes.first(), activeMeeting, recentContextMessages, nowZdt)
            val resolved = resolveFutureDateTime(parsedTimes.first(), effectiveDate, nowZdt)
            if (resolved != null) {
                val resolvedMillis = resolved.toInstant().toEpochMilli()
                val timeChanged = activeMeeting.meetingTimeMillis != resolvedMillis
                val formatted = resolved.format(displayDateTimeFormatter)
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(resolved.format(displayTimeFormatter)),
                    confirmedTimeMillis = resolvedMillis,
                    noteSummary = if (timeChanged) {
                        "$groupDisplayName · $title yeni saatiyle güncellendi: $formatted"
                    } else {
                        "$groupDisplayName · $title — $formatted tarihinde kesinleşti."
                    },
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP,
                    isReschedule = timeChanged,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl
                )
            }
        }

        // 4. Single time found in latest message (direct announcement or decision)
        if (parsedTimes.size == 1 && !isQuestion) {
            val effectiveDate = parsedDate ?: inferInheritedDate(parsedTimes.first(), activeMeeting, recentContextMessages, nowZdt)
            val resolved = resolveFutureDateTime(parsedTimes.first(), effectiveDate, nowZdt) ?: return null
            val formattedTime = resolved.format(displayTimeFormatter)
            val formattedDateTime = resolved.format(displayDateTimeFormatter)

            val strongAnnouncement = latestHasMeetingWord || isConfirm || isReschedule ||
                activeMeeting?.status == MeetingStatus.DISCUSSING ||
                Regex("""(?<![a-zçğıöşü])(var|oluyor|yapılacak|yapilacak|başlıyor|basliyor|kuruluyor|açılıyor|aciliyor|atacağım|atacagim)(?![a-zçğıöşü])""")
                    .containsMatchIn(latestLower)

            if (strongAnnouncement) {
                val resolvedMillis = resolved.toInstant().toEpochMilli()
                val wasRescheduled = activeMeeting?.status == MeetingStatus.CONFIRMED &&
                    activeMeeting.meetingTimeMillis != resolvedMillis
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(formattedTime),
                    confirmedTimeMillis = resolvedMillis,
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
                    isReschedule = wasRescheduled,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl
                )
            } else {
                // Single bare time without clear confirmation word -> mark as discussing so we never prematurely fire alarm
                val merged = (existingCandidates + formatCandidateLabel(parsedTimes.first(), effectiveDate, nowZdt)).distinct()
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
                    engine = AnalysisEngine.OFFLINE_NLP,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl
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
                    engine = AnalysisEngine.OFFLINE_NLP,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl
                )
            }
        }

        return null
    }

    private fun hasBuiltInMeetingKeyword(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return meetingKeywords.any { kw ->
            val kwFolded = TurkishTextUtils.asciiFoldTr(kw)
            if (kwFolded.contains(" ")) {
                lowerText.contains(kw) || folded.contains(kwFolded)
            } else {
                val pattern = when (kwFolded) {
                    "call" -> """(?<![a-z0-9])call(?![a-z])"""
                    "final" -> """(?<![a-z0-9])final(?!ly)"""
                    else -> """(?<![a-z0-9])${Regex.escape(kwFolded)}"""
                }
                Regex(pattern).containsMatchIn(folded)
            }
        }
    }

    private fun findMatchedCustomKeyword(
        rawText: String,
        lowerText: String,
        customKeywords: Set<String>
    ): String? {
        if (customKeywords.isEmpty()) return null
        val foldedText = TurkishTextUtils.asciiFoldTr(lowerText)
        val ordered = customKeywords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }

        for (kw in ordered) {
            if (matchesSingleCustomKeyword(rawText, lowerText, foldedText, kw)) {
                return kw
            }
        }
        return null
    }

    private fun matchesSingleCustomKeyword(
        rawText: String,
        lowerText: String,
        foldedText: String,
        keyword: String
    ): Boolean {
        val kwLower = TurkishTextUtils.lowercaseTr(keyword)
        val kwFolded = TurkishTextUtils.asciiFoldTr(kwLower)
        if (kwFolded.isEmpty()) return false

        if (kwFolded.contains(" ")) {
            if (lowerText.contains(kwLower) || foldedText.contains(kwFolded)) return true
            val compacted = kwFolded.replace(" ", "")
            if (compacted.length >= 6 && foldedText.contains(compacted)) return true
            return TurkishTextUtils.matchesKeywordSmart(rawText, keyword)
        }

        if (kwFolded.length >= 4) {
            if (Regex("""(?<![a-z0-9])${Regex.escape(kwFolded)}""").containsMatchIn(foldedText)) {
                return true
            }
            return TurkishTextUtils.matchesKeywordSmart(rawText, keyword)
        }

        return Regex("""(?<![a-zçğıöşü0-9])${Regex.escape(kwLower)}""").containsMatchIn(lowerText) ||
            TurkishTextUtils.matchesKeywordSmart(rawText, keyword)
    }

    private fun hasExplicitScheduleTimeQuestion(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return folded.contains("saat kacta") || folded.contains("kacta ") || folded.endsWith("kacta") ||
            folded.contains("kacta?")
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
        return Regex("""(?<![a-zçğıöşü])(mı|mi|mu|mü)(?![a-zçğıöşü])""").containsMatchIn(lowerText)
    }

    private fun hasConfirmationIntent(lowerText: String): Boolean {
        // Guard: "olsun mu?" / "uygun mu?" is a question, NOT a confirmation
        val stripped = lowerText
            .replace(Regex("""(?<![a-zçğıöşü])(olsun|uygun|olur|yapalım|yapalim|buluşuyoruz|bulusuyoruz|görüşürüz|gorusuruz)\s+(mı|mi|mu|mü)(?![a-zçğıöşü])"""), "")
            .replace(Regex("""(?<![a-zçğıöşü])ne\s+zaman\s+(buluşuyoruz|bulusuyoruz|görüşürüz|gorusuruz|toplanıyoruz|toplaniyoruz)(?![a-zçğıöşü])"""), "")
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
        // Remove duration/price/quantity noise before scanning for times
        val sanitized = durationNoiseRegex.replace(lowerText) { " ".repeat(it.value.length) }
        val results = mutableListOf<ParsedTime>()
        val usedRanges = mutableListOf<IntRange>()

        fun overlaps(range: IntRange): Boolean = usedRanges.any { it.first <= range.last && range.first <= it.last }
        fun afterMatchSnippet(range: IntRange): String {
            val idx = range.last + 1
            return if (idx < sanitized.length) sanitized.substring(idx).trimStart() else ""
        }

        val globalPeriod = detectPeriodHint(sanitized)

        // Identify numeric date ranges (DD/MM[/YYYY], DD.MM.YYYY, or DD.MM near "tarih") so they are never read as times
        val dateRanges = dayMonthNumericRegex.findAll(sanitized)
            .filter { match ->
                val a = match.groupValues[1].toIntOrNull() ?: 99
                val b = match.groupValues[2].toIntOrNull() ?: 99
                val hasYear = match.groupValues[3].isNotBlank()
                val hasSlash = match.value.contains("/")
                a in 1..31 && b in 1..12 && (hasSlash || hasYear || lowerText.contains("tarih"))
            }
            .map { it.range }
            .toList()

        fun overlapsDate(range: IntRange): Boolean = dateRanges.any { it.first <= range.last && range.first <= it.last }

        // 1. Hour ranges (e.g. "15-17 arası", "15:00 - 16:00", "akşam 7-8 gibi")
        for (match in hourRangeRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val after = afterMatchSnippet(match.range)
            if (trailingMonthRegex.containsMatchIn(after) || trailingUnitNoiseRegex.containsMatchIn(after)) continue

            val periodStr = match.groupValues[1]
            val rawH1 = match.groupValues[2].toIntOrNull() ?: continue
            val m1 = match.groupValues[3].toIntOrNull() ?: 0
            val rawH2 = match.groupValues[4].toIntOrNull() ?: continue
            val m2 = match.groupValues[5].toIntOrNull() ?: 0
            val trailingHint = match.groupValues[6]

            val hasExplicitSignal = periodStr.isNotBlank() ||
                match.groupValues[3].isNotBlank() ||
                match.groupValues[5].isNotBlank() ||
                trailingHint.isNotBlank() ||
                match.value.lowercase(TurkishTextUtils.TR_LOCALE).contains("saat")

            val period = if (periodStr.isNotBlank()) detectPeriodHint(periodStr) else globalPeriod
            val h1 = if (rawH1 in 1..11 && (period != PeriodHint.NONE || match.groupValues[3].isBlank())) {
                normalizeHourWithPeriod(rawH1, period, parsedDate, nowZdt)
            } else {
                rawH1
            }
            val h2 = if (rawH2 in 1..11 && (period != PeriodHint.NONE || match.groupValues[5].isBlank())) {
                normalizeHourWithPeriod(rawH2, period, parsedDate, nowZdt)
            } else {
                rawH2
            }

            if (!hasExplicitSignal) {
                // Guard bare "1-2 şey" noise while still allowing realistic ranges like "15-17" or "20-21"
                if (rawH1 < 8 || (h2 - h1) !in 1..6) continue
            }

            if (h1 in 0..23 && m1 in 0..59 && h2 in 0..23 && m2 in 0..59 && (h1 != h2 || m1 != m2)) {
                results.add(ParsedTime(h1, m1, period, match.value.trim()))
                results.add(ParsedTime(h2, m2, period, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 2. Alternative hours (e.g. "3 veya 5", "akşam 7 veya 8", "15 ya da 17")
        for (match in alternativeTimeRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val after = afterMatchSnippet(match.range)
            if (trailingMonthRegex.containsMatchIn(after) || trailingUnitNoiseRegex.containsMatchIn(after)) continue

            val p1Str = match.groupValues[1]
            val rawH1 = match.groupValues[2].toIntOrNull() ?: continue
            val explicitM1 = match.groupValues[3].toIntOrNull()
            val wordM1 = match.groupValues[4]
            val p2Str = match.groupValues[5]
            val rawH2 = match.groupValues[6].toIntOrNull() ?: continue
            val explicitM2 = match.groupValues[7].toIntOrNull()
            val wordM2 = match.groupValues[8]

            val m1 = explicitM1 ?: wordMinuteToInt(wordM1)
            val m2 = explicitM2 ?: wordMinuteToInt(wordM2)
            val p1 = if (p1Str.isNotBlank()) detectPeriodHint(p1Str) else globalPeriod
            val p2 = if (p2Str.isNotBlank()) detectPeriodHint(p2Str) else p1

            val h1 = if (rawH1 in 1..11 && (p1 != PeriodHint.NONE || explicitM1 == null)) {
                normalizeHourWithPeriod(rawH1, p1, parsedDate, nowZdt)
            } else {
                rawH1
            }
            val h2 = if (rawH2 in 1..11 && (p2 != PeriodHint.NONE || explicitM2 == null)) {
                normalizeHourWithPeriod(rawH2, p2, parsedDate, nowZdt)
            } else {
                rawH2
            }

            if (h1 in 0..23 && m1 in 0..59 && h2 in 0..23 && m2 in 0..59) {
                results.add(ParsedTime(h1, m1, p1, match.value.trim()))
                results.add(ParsedTime(h2, m2, p2, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 3. Question-particle paired hours (e.g. "3 mü 5 mi?", "15:00 mı olsun 17:00 mi?")
        for (match in questionPairHourRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val rawH1 = match.groupValues[1].toIntOrNull() ?: continue
            val explicitM1 = match.groupValues[2].toIntOrNull()
            val rawH2 = match.groupValues[3].toIntOrNull() ?: continue
            val explicitM2 = match.groupValues[4].toIntOrNull()
            val m1 = explicitM1 ?: 0
            val m2 = explicitM2 ?: 0
            val h1 = if (rawH1 in 1..11 && (globalPeriod != PeriodHint.NONE || explicitM1 == null)) {
                normalizeHourWithPeriod(rawH1, globalPeriod, parsedDate, nowZdt)
            } else {
                rawH1
            }
            val h2 = if (rawH2 in 1..11 && (globalPeriod != PeriodHint.NONE || explicitM2 == null)) {
                normalizeHourWithPeriod(rawH2, globalPeriod, parsedDate, nowZdt)
            } else {
                rawH2
            }
            if (h1 in 0..23 && m1 in 0..59 && h2 in 0..23 && m2 in 0..59) {
                results.add(ParsedTime(h1, m1, globalPeriod, match.value.trim()))
                results.add(ParsedTime(h2, m2, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 4. Period + explicit time (e.g. "akşam 8'de", "akşam 8 buçuk", "öğleden sonra 3")
        for (match in periodTimeRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val period = detectPeriodHint(match.groupValues[1])
            val rawHour = match.groupValues[2].toIntOrNull() ?: continue
            val explicitMin = match.groupValues[3].toIntOrNull()
            val wordMin = match.groupValues[4]
            val minute = explicitMin ?: wordMinuteToInt(wordMin)
            val hour = normalizeHourWithPeriod(rawHour, period, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, period, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 5. "saat 15", "saat 19:30", "saat 8 buçuk"
        for (match in saatWordRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val explicitMin = match.groupValues[2].toIntOrNull()
            val wordMin = match.groupValues[3]
            val minute = explicitMin ?: wordMinuteToInt(wordMin)
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 6. Explicit HH:MM or HH.MM (skip numeric dates)
        for (match in hhmmRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val minute = match.groupValues[2].toIntOrNull() ?: continue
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

        // 7. Spoken half/quarter (e.g. "8 buçuk", "8 buçukta", "9 çeyrekte")
        for (match in spokenHalfRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val word = match.groupValues[2]
            val minute = wordMinuteToInt(word)
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 8. Suffixed hours (e.g. "17'de", "10'da", "20de", "7 gibi")
        for (match in suffixedHourRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val rawHour = match.groupValues[1].toIntOrNull() ?: continue
            val after = afterMatchSnippet(match.range)
            if (trailingMonthRegex.containsMatchIn(after) || trailingUnitNoiseRegex.containsMatchIn(after)) continue
            val hour = normalizeHourWithPeriod(rawHour, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23) {
                results.add(ParsedTime(hour, 0, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        return results.distinctBy { it.hour to it.minute }
    }

    private fun wordMinuteToInt(wordMin: String): Int {
        val folded = TurkishTextUtils.asciiFoldTr(wordMin)
        return when {
            folded.startsWith("bu") -> 30
            folded.startsWith("ce") -> 15
            else -> 0
        }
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

        // DD <monthName or abbrev> [YYYY]
        dayMonthWordRegex.find(lowerText)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()
            val monthKey = TurkishTextUtils.lowercaseTr(match.groupValues[2].trimEnd('.'))
            val month = monthMap[monthKey] ?: monthMap[TurkishTextUtils.asciiFoldTr(monthKey)]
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

        // DD/MM[/YYYY] or DD.MM.YYYY
        dayMonthNumericRegex.find(lowerText)?.let { match ->
            val hasYear = match.groupValues[3].isNotBlank()
            if (match.value.contains("/") || hasYear) {
                val day = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val year = match.groupValues[3].toIntOrNull() ?: today.year
                if (day != null && month != null && day in 1..31 && month in 1..12) {
                    return try {
                        var candidate = LocalDate.of(year, month, day)
                        if (!hasYear && candidate.isBefore(today)) {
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
                if (daysAhead == 0) {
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

    private fun inferInheritedDate(
        parsedTime: ParsedTime,
        activeMeeting: ActiveMeetingContext?,
        recentMessages: List<AnalyzerMessage>,
        nowZdt: ZonedDateTime
    ): LocalDate? {
        val today = nowZdt.toLocalDate()
        val timeFormatted = parsedTime.formatted()

        // 1. Prefer an explicit date already attached to the matching candidate in activeMeeting
        activeMeeting?.candidateTimes?.forEach { candidate ->
            if (candidate.endsWith(timeFormatted)) {
                val candidateDate = parseDate(TurkishTextUtils.lowercaseTr(candidate), today)
                if (candidateDate != null && !candidateDate.isBefore(today)) {
                    return candidateDate
                }
            }
        }

        // 2. If active discussion exists, check recent prior messages for an explicit future date
        if (activeMeeting?.status == MeetingStatus.DISCUSSING) {
            for (msg in recentMessages.dropLast(1).asReversed()) {
                val priorDate = parseDate(TurkishTextUtils.lowercaseTr(msg.text), today)
                if (priorDate != null && !priorDate.isBefore(today)) {
                    return priorDate
                }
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
        // Otherwise look back at prior messages (most recent proposal before "tamam/olur/anlaştık")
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
        recentMessages: List<AnalyzerMessage>,
        customKeywords: Set<String>
    ): String {
        if (activeMeeting != null && activeMeeting.title.isNotBlank() && activeMeeting.title != "Toplantı") {
            return activeMeeting.title
        }

        val texts = listOf(latestText) + recentMessages.asReversed().map { it.text }

        // 1. Prefer specific custom keywords (e.g. "halı saha" -> "Halı Saha", "sınav" -> "Sınav")
        val specificCustomKeywords = customKeywords
            .map { it.trim() }
            .filter { kw ->
                val folded = TurkishTextUtils.asciiFoldTr(kw)
                folded.isNotEmpty() && folded !in builtInTitleKeywords
            }
            .sortedByDescending { it.length }

        if (specificCustomKeywords.isNotEmpty()) {
            for (text in texts) {
                val lower = TurkishTextUtils.lowercaseTr(text)
                val folded = TurkishTextUtils.asciiFoldTr(lower)
                for (kw in specificCustomKeywords) {
                    if (matchesSingleCustomKeyword(text, lower, folded, kw)) {
                        return TurkishTextUtils.capitalizeTitleTr(kw)
                    }
                }
            }
        }

        // 2. Built-in rich titles
        for (text in texts) {
            val lower = TurkishTextUtils.asciiFoldTr(text)
            when {
                lower.contains("mulakat") -> return "Mülakat"
                lower.contains("odev") || lower.contains("teslim") || lower.contains("deadline") -> return "Ödev Teslimi"
                lower.contains("vize") || lower.contains("sinav") || lower.contains("quiz") || Regex("""(?<![a-z0-9])final(?!ly)""").containsMatchIn(lower) -> return "Vize / Sınav"
                lower.contains("hali saha") || lower.contains("halisaha") -> return "Halı Saha"
                lower.contains("randevu") -> return "Randevu"
                lower.contains("staj") -> return "Staj Görüşmesi"
                lower.contains("hackathon") -> return "Hackathon"
                lower.contains("webinar") -> return "Webinar"
                lower.contains("konferans") -> return "Konferans"
                lower.contains("sunum") -> return "Sunum Toplantısı"
                lower.contains("proje") -> return "Proje Toplantısı"
                lower.contains("sprint") -> return "Sprint Toplantısı"
                lower.contains("daily") || lower.contains("standup") -> return "Daily Toplantısı"
                lower.contains("zoom") -> return "Zoom Toplantısı"
                lower.contains("discord") -> return "Discord Görüşmesi"
                lower.contains("google meet") || lower.contains("meet") -> return "Meet Toplantısı"
                lower.contains("teams") -> return "Teams Toplantısı"
                lower.contains("ders") || lower.contains("etut") -> return "Ders / Etüt"
                lower.contains("etkinlik") -> return "Etkinlik"
                lower.contains("seminer") -> return "Seminer"
                lower.contains("workshop") || lower.contains("atolye") -> return "Atölye / Workshop"
                lower.contains("yayin") -> return "Yayın"
                lower.contains("bulusma") || lower.contains("bulusuyoruz") || lower.contains("bulusalim") -> return "Buluşma"
                lower.contains("toplanti") || lower.contains("toplanalim") || lower.contains("toplaniyoruz") -> return "Toplantı"
                lower.contains("gorusme") || lower.contains("gorusuruz") || lower.contains("goruselim") -> return "Görüşme"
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

