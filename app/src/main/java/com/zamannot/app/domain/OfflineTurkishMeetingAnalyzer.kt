package com.zamannot.app.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class OfflineTurkishMeetingAnalyzer(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val displayTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TurkishTextUtils.TR_LOCALE)
    private val displayDateFormatter = DateTimeFormatter.ofPattern("d MMMM EEEE", TurkishTextUtils.TR_LOCALE)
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
        "mülakat", "mulakat", "staj", "randevu", "halı saha", "hali saha", "hackathon",
        "toplanacağız", "toplanıcaz", "buluşacağız", "buluşacak", "buluşuruz", "görüşeceğiz", "görüşücez",
        "brifing", "eğitim", "kongre", "turnuva", "imtihan", "bütünleme", "tören", "mezuniyet", "nikah"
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
        "mulakat", "staj", "randevu", "hali saha", "hackathon",
        "toplanacagiz", "toplanicaz", "bulusacagiz", "bulusacak", "bulusuruz", "gorusecegiz", "gorusucez",
        "brifing", "egitim", "kongre", "turnuva", "imtihan", "butunleme", "toren", "mezuniyet", "nikah"
    )

    // Everyday activities. Far too common in chat to count on their own ("yemek yedin mi?"), so they only
    // describe a plan when the same message also gives a day and a clock time.
    private val activityTitles = listOf(
        "mac(?:a|i|ta|imiz|imiza|lar|lara)?" to "Maç",
        "antrenman[a-z]*|idman[a-z]*" to "Antrenman",
        "kahvalti[a-z]*" to "Kahvaltı",
        "yemek|yemeg[a-z]*|yemekte" to "Yemek",
        "iftar[a-z]*" to "İftar",
        "kahve|kahveye|kahvede" to "Kahve",
        "mangal[a-z]*" to "Mangal",
        "piknik|piknig[a-z]*" to "Piknik",
        "sinema[a-z]*" to "Sinema",
        "tiyatro[a-z]*" to "Tiyatro",
        "konser[a-z]*" to "Konser",
        "parti|partisi|partiye" to "Parti",
        "dogum gun[a-z]*" to "Doğum Günü",
        "dugun[a-z]*" to "Düğün",
        "ucus[a-z]*|ucak|ucag[a-z]*" to "Uçuş",
        "otobus[a-z]*" to "Otobüs",
        "tren|treni|trene" to "Tren",
        "doktor[a-z]*|muayene[a-z]*|disci[a-z]*" to "Doktor",
        "kuafor[a-z]*|berber[a-z]*" to "Kuaför",
        "kurs|kursu|kursa" to "Kurs",
        "nobet[a-z]*|vardiya[a-z]*" to "Nöbet",
        "gezi|geziye|gezisi" to "Gezi"
    ).map { (pattern, title) -> Regex("(?<![a-z])(?:$pattern)(?![a-z])") to title }

    /** Shared-plan wording: "gidiyoruz", "çıkalım", "bizde", "seni alırım"... (matched on folded text) */
    private val sharedPlanRegex = Regex(
        """[iu]yoruz(?![a-z])|[a-z]{2,}[ae]lim(?![a-z])|[ae]cagiz(?![a-z])|[iu]c[ae]z(?![a-z])|""" +
            """(?<![a-z])(?:bizde|bize|sizde|size|bende|bana|sende|sana|gelin|gelsene|geliyorum|gelirim|gelecegim|gelicem|hazir ol[a-z]*|bekliyorum|ugra[a-z]*|seni al[a-z]*)(?![a-z])"""
    )

    /** "5'te çıkıyorum", "8'de evdeyim": the sender's own day, not something agreed with the chat. */
    private val personalStatementRegex = Regex(
        """[iu]yorum(?![a-z])|[ae]ca[gm][iu]?m?(?![a-z])|[iu]c[ae]m(?![a-z])|(?<![a-z])[a-z]{2,}[iuae]r[iu]m(?![a-z])|[dt][ae]y[iu]m(?![a-z])"""
    )
    private val sharedFirstPersonRegex =
        Regex("""(?<![a-z])(?:gel(?:iyorum|irim|ecegim|icem)|bekliyorum|at(?:iyorum|acagim|icam|arim)|al(?:irim|acagim|icam)|yar[iu]m)(?![a-z])""")
    private val finishedVerbRegex = Regex("""(?<![a-z])(?!(?:hadi|haydi|simdi|yedi|alti|kendi|adi)(?![a-z]))[a-z]{2,}[dt][iu](?:m|k|n|niz|ler|lar)?(?![a-z])""")

    /** Titles that say nothing about which plan is meant. */
    private val genericTitles = setOf(
        "Toplantı", "Görüşme", "Buluşma", "Zoom Toplantısı", "Meet Toplantısı", "Discord Görüşmesi", "Teams Toplantısı"
    )
    private val meetingFamilyTitles = genericTitles +
        setOf("Proje Toplantısı", "Sunum Toplantısı", "Sprint Toplantısı", "Daily Toplantısı")
    private val dayBoundTitles = setOf(
        "Vize / Sınav", "Ödev Teslimi", "Mülakat", "Randevu", "Hackathon", "Konferans", "Webinar", "Seminer",
        "Kongre", "Turnuva", "Tören", "Mezuniyet", "Nikah"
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
        "bugünkü", "bugunku", "şimdi ", "simdi ", "gelecek", "yeni toplantı", "yeni toplanti",
        "yarın", "öbür gün"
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
        "alındı", "çekildi", "kaydırıldı",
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

    /** [rollsWeekly]: a bare weekday naming today moves to next week once that hour has passed. */
    private data class DateRef(val date: LocalDate, val rollsWeekly: Boolean = false)

    private val urlRegex = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

    // Spoken hours ("sekiz buçukta", "saat on beşte") -> digits, longest phrase first
    private val hourWords: Map<String, Int> = run {
        val units = listOf("bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
        val words = linkedMapOf<String, Int>()
        units.forEachIndexed { i, w -> words[w] = i + 1 }
        words["on"] = 10
        units.forEachIndexed { i, w ->
            words["on $w"] = 11 + i
            words["on$w"] = 11 + i
        }
        words["yirmi"] = 20
        units.take(3).forEachIndexed { i, w -> words["yirmi $w"] = 21 + i }
        words.entries.sortedByDescending { it.key.length }
            .flatMap { listOf(it.key to it.value, TurkishTextUtils.asciiFoldTr(it.key) to it.value) }
            .distinct()
            .toMap()
    }
    private val hourWordAlternatives =
        hourWords.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private val hourWordRegex = Regex(
        """(?<![a-zçğıöşü])(saat\s+|sabah\s+|öğlen\s+|oglen\s+|öğleden sonra\s+|ogleden sonra\s+|akşam\s+|aksam\s+|gece\s+)?($hourWordAlternatives)(?=(\s+(?:buçuk|bucuk|gibi)|['’]?(?:de|da|te|ta)(?![a-zçğıöşü]))?)"""
    )

    private val quarterPhraseRegex = Regex(
        """(?<![\d:.])(?:saat\s+)?([01]?\d|2[0-3])\s*['’]?\s*(?:(y?[ea])|(y?[ıiuü]))\s+([0-5]?\d|çeyrek|ceyrek)\s+(kala|geçe|gece)(?![a-zçğıöşü])"""
    )
    private val roomNumberRegex = Regex(
        """(?<![a-zçğıöşü])(?:oda|sınıf|sinif|salon|kat|blok|derslik|lab|no|numara)\s*:?\s*\d{1,4}(?:\s*['’]?(?:de|da|te|ta|ye|ya))?(?![\d:.a-zçğıöşü])|%\s*\d+"""
    )
    private val negatedTimeRegex = Regex(
        """(?<![\d:.])(?:saat\s+)?\d{1,2}(?:[:.]\d{2})?\s*['’]?(?:de|da|te|ta)?\s+de[ğg]il(?![a-zçğıöşü])(?!\s*m[iı])"""
    )
    private val monthDayRegex = Regex("""(?<![a-zçğıöşü])ay[ıi]n\s+([0-3]?\d)(?!\d)\s*['’]?[a-zçğıöşü]*""")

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
        """(?<![a-zçğıöşü])saat\s+([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?!\d)(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
        RegexOption.IGNORE_CASE
    )
    private val periodTimeRegex = Regex(
        """(?<![a-zçğıöşü])(sabah|öğlen|oglen|öğleden sonra|ogleden sonra|akşam|aksam|gece)\s+(?:saat\s+)?([01]?\d|2[0-3])(?:[:.]([0-5]\d))?(?!\d)(?:\s*(buçuk|bucuk|çeyrek|ceyrek))?""",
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
    private val dayMonthNumericRegex = Regex("""(?<!\d)([0-3]?\d)[./]([01]?\d)(?:[./](20\d{2}|\d{2}))?(?!\d)""")
    // Full month names may carry a suffix ("28 aralıkta"); abbreviations ("26 ara") only count
    // right before a time or at the end, so "10 ara verelim" is not read as 10 December.
    private val dayMonthWordRegex = Regex(
        """(?<!\d)([0-3]?\d)\s+(?:(ocak|şubat|subat|mart|nisan|mayıs|mayis|haziran|temmuz|ağustos|agustos|eylül|eylul|ekim|kasım|kasim|aralık|aralik)(?:['’]?(?:ta|te|da|de|a|e|ı|i|u|ü|ın|in|un|ün))?(?![a-zçğıöşü])|(oca|şub|sub|mar|nis|may|haz|tem|ağu|agu|eyl|eki|kas|ara)\.?(?=\s*(?:\d|saat|$|[,;])))(?:\s+(20\d{2}))?""",
        RegexOption.IGNORE_CASE
    )
    // The lookbehind keeps clock minutes intact ("15:00 aynı yerde" must not match "00 ay"),
    // and the trailing boundary stops units from matching inside longer words.
    private val durationNoiseRegex = Regex(
        """(?<![\d:.])\d+(?:\s*(?:[-–—]|veya|ya\s+da)\s*\d+)?\s*(?:(?:buçuk\s+|bucuk\s+)?saat\s+(?:sürdü|surdu|sürecek|surecek|sürer|surer|çalıştık|calistik|bekledik|oturduk|kaldık|kaldik)|(?:buçuk|bucuk)\s+saat|saatlik|(?:dk|dakika|saniye|tl|lira|₺|usd|eur|kişi|kisi|gün|gun|hafta|ay|yıl|yil|sınıf|sinif|numara|yaşında|yasinda|gb|mb|%|adet|tane|sayfa|soru|puan|km)(?:l[ıiuü]k|[dt][ae]n?|y[ae]|s[ıi]|n[ıi]n|l[ae]r[ıi]?|y[ıi]z)?)(?![a-zçğıöşü])""",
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
        val latestWithUrls = TurkishTextUtils.lowercaseTr(latest.text)
        val latestLower = prepareText(latest.text)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        // "yarın" / "akşam 8" are relative to when the message was SENT, not when we process it
        // (exported chats, bridge backlog and late notifications can be up to days old).
        val sentZdt = sentAt(latest, nowMillis)

        val relative = RelativeDates.find(latestLower, sentZdt.toLocalDate())
        val parsedDate = parseDate(latestLower, sentZdt.toLocalDate())

        // Check meeting context in latest message, active meeting, recent 45 min messages, or explicit time question with date/period
        val recentWindowCutoff = latest.timestampMillis - 45 * 60_000L
        val recentContextMessages = messages.filter { it.timestampMillis >= recentWindowCutoff }

        val latestMatchedCustom = findMatchedCustomKeyword(latest.text, latestWithUrls, customKeywords)
        val latestHasMeetingWord = hasBuiltInMeetingKeyword(latestWithUrls) || latestMatchedCustom != null
        val recentMatchedCustom = recentContextMessages.asReversed().firstNotNullOfOrNull { msg ->
            findMatchedCustomKeyword(msg.text, TurkishTextUtils.lowercaseTr(msg.text), customKeywords)
        }
        val recentHasMeetingWord = recentContextMessages.any { msg ->
            hasBuiltInMeetingKeyword(TurkishTextUtils.lowercaseTr(msg.text))
        } || recentMatchedCustom != null
        val hasTimeQuestionWithDateOrPeriod = hasExplicitScheduleTimeQuestion(latestLower) &&
            (parsedDate != null || detectPeriodHint(latestLower) != PeriodHint.NONE || recentHasMeetingWord || activeMeeting != null)

        // Extract times from latest message
        val (messageDate, parsedTimes) =
            readWhen(latestLower, sentZdt, activeMeeting?.let { planDate(it) })
        val everydayPlan = !latestHasMeetingWord && isEverydayPlan(latestLower, messageDate, parsedTimes, sentZdt)

        val hasMeetingContext = latestHasMeetingWord || recentHasMeetingWord || activeMeeting != null ||
            hasTimeQuestionWithDateOrPeriod || everydayPlan
        if (!hasMeetingContext) return null

        // Check past tense rejection on latest message
        if (isPastTenseMessage(latestLower)) {
            return null
        }

        val isCancel = hasCancellationIntent(latestLower)
        // "gelecek ay saat 3'te": a later day is meant but unknown, so today would be wrong
        if (relative.vague && messageDate == null && !isCancel) return null
        val isQuestion = isDiscussionOrQuestion(latestLower)
        val isConfirm = hasConfirmationIntent(latestLower)
        val isReschedule = hasRescheduleIntent(latestLower)

        val matchedKeyword = latestMatchedCustom ?: recentMatchedCustom
        if (isPersonalStatement(latestLower) && !latestHasMeetingWord && !isReschedule && !isQuestion) return null

        val activityTitle = if (everydayPlan) activityTitleOf(latestLower) else null
        val title = inferMeetingTitle(latest.text, activeMeeting, recentContextMessages, customKeywords, everydayPlan, activityTitle)
        // The time a confirmed plan already has is not one of the options being discussed
        val existingCandidates = activeMeeting?.takeIf { it.status == MeetingStatus.DISCUSSING }?.candidateTimes.orEmpty()
        val extractedMeetingUrl = recentContextMessages.asReversed()
            .firstNotNullOfOrNull { TurkishTextUtils.extractMeetingUrl(it.text) }

        // "1 saat ertelendi" counts from the agreed time; a day-only plan has no hour to move
        val shift = RelativeDates.postponement(latestLower)
        val agreedMillis = activeMeeting?.meetingTimeMillis
        if (shift != null && activeMeeting?.status == MeetingStatus.CONFIRMED && agreedMillis != null &&
            parsedTimes.isEmpty() && !isQuestion &&
            !(activeMeeting.isAllDay && shift.unit == ChronoUnit.MINUTES)
        ) {
            val moved = Instant.ofEpochMilli(agreedMillis).atZone(zoneId).plus(shift.amount, shift.unit)
            if (moved.isAfter(nowZdt)) {
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = if (activeMeeting.isAllDay) emptyList() else listOf(moved.format(displayTimeFormatter)),
                    confirmedTimeMillis = moved.toInstant().toEpochMilli(),
                    noteSummary = "$groupDisplayName · $title yeni zamanıyla güncellendi: " +
                        moved.format(if (activeMeeting.isAllDay) displayDateFormatter else displayDateTimeFormatter),
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP,
                    isReschedule = true,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl,
                    isAllDay = activeMeeting.isAllDay
                )
            }
        }

        // 0. Day-only reschedule ("toplantı cumaya alındı"): keep the agreed clock time, move the date
        val currentMillis = activeMeeting?.meetingTimeMillis
        if (activeMeeting?.status == MeetingStatus.CONFIRMED && currentMillis != null &&
            messageDate != null && parsedTimes.isEmpty() && isReschedule && !isQuestion && latestHasMeetingWord &&
            !hasHardCancellation(latestLower)
        ) {
            val moved = messageDate.date
                .atTime(Instant.ofEpochMilli(currentMillis).atZone(zoneId).toLocalTime())
                .atZone(zoneId)
            if (moved.isAfter(nowZdt)) {
                val movedMillis = moved.toInstant().toEpochMilli()
                return MeetingAnalysisResult(
                    status = MeetingStatus.CONFIRMED,
                    title = title,
                    candidateTimes = listOf(moved.format(displayTimeFormatter)),
                    confirmedTimeMillis = movedMillis,
                    noteSummary = "$groupDisplayName · $title yeni tarihiyle güncellendi: ${moved.format(displayDateTimeFormatter)}",
                    sourceSender = latest.sender,
                    sourceMessageText = latest.text,
                    sourceMessageTimeMillis = latest.timestampMillis,
                    discussionTrail = buildTrail(recentContextMessages),
                    engine = AnalysisEngine.OFFLINE_NLP,
                    isReschedule = movedMillis != currentMillis,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl,
                    isAllDay = activeMeeting.isAllDay
                )
            }
        }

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

        // 2. If latest message has multiple candidate times OR question/negotiation phrasing.
        // A question without a time only opens a discussion when it asks about scheduling and nothing is
        // agreed yet; "kim geliyor?" after a decision must not reopen it.
        val opensDiscussion = activeMeeting == null &&
            (hasTimeQuestionWithDateOrPeriod || (latestHasMeetingWord && isScheduleQuestion(latestLower)))
        if (parsedTimes.isEmpty() && isQuestion && !opensDiscussion) return null
        if (parsedTimes.size >= 2 || isQuestion) {
            val newCandidateLabels = parsedTimes.map {
                val date = messageDate ?: inferInheritedDate(it, activeMeeting, recentContextMessages, nowZdt)
                formatCandidateLabel(it, date, sentZdt, nowZdt)
            }
            val mergedCandidates = (existingCandidates + newCandidateLabels)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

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
        if (activeMeeting?.status == MeetingStatus.CONFIRMED && parsedTimes.size == 1 &&
            (isReschedule || isConfirm || latestHasMeetingWord || activeMeeting.isAllDay)
        ) {
            val effectiveDate = messageDate ?: inferInheritedDate(parsedTimes.first(), activeMeeting, recentContextMessages, nowZdt)
            val resolved = resolveFutureDateTime(parsedTimes.first(), effectiveDate, sentZdt, nowZdt)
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
                    isReschedule = timeChanged && !activeMeeting.isAllDay,
                    matchedKeyword = matchedKeyword,
                    meetingUrl = extractedMeetingUrl
                )
            }
        }

        // 4. Single time found in latest message (direct announcement or decision)
        if (parsedTimes.size == 1 && !isQuestion) {
            val effectiveDate = messageDate ?: inferInheritedDate(parsedTimes.first(), activeMeeting, recentContextMessages, nowZdt)
            val resolved = resolveFutureDateTime(parsedTimes.first(), effectiveDate, sentZdt, nowZdt) ?: return null
            val formattedTime = resolved.format(displayTimeFormatter)
            val formattedDateTime = resolved.format(displayDateTimeFormatter)

            val strongAnnouncement = latestHasMeetingWord || isConfirm || isReschedule || activityTitle != null ||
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
            } else if (activeMeeting?.status == MeetingStatus.CONFIRMED) {
                // A bare hour in the chat of an agreed plan ("8'de yemek yeriz") says nothing about that plan
                return null
            } else {
                // Single bare time without clear confirmation word -> mark as discussing so we never prematurely fire alarm
                // Borrowed context is not enough: an earlier message must actually have asked for a time
                val wasAsked = recentContextMessages.dropLast(1).map { prepareText(it.text) }
                    .any { hasBuiltInMeetingKeyword(it) && isDiscussionOrQuestion(it) }
                if (activeMeeting == null && !everydayPlan && !wasAsked) return null

                val time = parsedTimes.first()
                // "yarın 8'de bizde" can be either half of the day, so offer both
                val bothHalves = everydayPlan && time.hour in 7..9 && ':' !in time.rawSnippet &&
                    detectPeriodHint(latestLower) == PeriodHint.NONE
                val times = if (bothHalves) listOf(time, time.copy(hour = time.hour + 12)) else listOf(time)
                val merged = (existingCandidates + times.map { formatCandidateLabel(it, effectiveDate, sentZdt, nowZdt) }).distinct()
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

        // 5. Confirmation word without repeating the time while a meeting is DISCUSSING.
        // Hours later a lone "tamam" answers something else.
        val discussionIsFresh = activeMeeting?.lastActivityMillis?.let { latest.timestampMillis - it <= 6 * 3600_000L } ?: true
        if (isConfirm && !isQuestion && parsedTimes.isEmpty() && discussionIsFresh &&
            activeMeeting?.status == MeetingStatus.DISCUSSING
        ) {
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

        // 6. A day without a clock time ("yarın sınav var", "ödev cumaya kadar") is still worth remembering
        val nothingAgreedYet = activeMeeting == null ||
            (activeMeeting.status == MeetingStatus.DISCUSSING && activeMeeting.candidateTimes.isEmpty())
        if (messageDate != null && parsedTimes.isEmpty() && latestHasMeetingWord && nothingAgreedYet &&
            !isCancel && !isQuestion && isDayAnnouncement(latestLower, title)
        ) {
            val endOfDay = messageDate.date.atTime(LocalTime.of(23, 59)).atZone(zoneId)
            if (endOfDay.isBefore(nowZdt)) return null
            return MeetingAnalysisResult(
                status = MeetingStatus.CONFIRMED,
                title = title,
                candidateTimes = emptyList(),
                confirmedTimeMillis = endOfDay.toInstant().toEpochMilli(),
                noteSummary = "$groupDisplayName · $title — ${endOfDay.format(displayDateFormatter)} (saat belirtilmedi)",
                sourceSender = latest.sender,
                sourceMessageText = latest.text,
                sourceMessageTimeMillis = latest.timestampMillis,
                discussionTrail = buildTrail(recentContextMessages),
                engine = AnalysisEngine.OFFLINE_NLP,
                matchedKeyword = matchedKeyword,
                meetingUrl = extractedMeetingUrl,
                isAllDay = true
            )
        }

        return null
    }

    /**
     * Picks which of a chat's open plans [message] talks about, or null when it announces a new one.
     * [plans] must be ordered most recently updated first.
     */
    fun selectRelatedPlan(
        message: AnalyzerMessage,
        plans: List<ActiveMeetingContext>,
        nowMillis: Long = System.currentTimeMillis(),
        customKeywords: Set<String> = emptySet()
    ): ActiveMeetingContext? {
        if (plans.isEmpty()) return null
        val lower = prepareText(message.text)
        val sentZdt = sentAt(message, nowMillis)
        val (date, times) = readWhen(lower, sentZdt)
        val topic = topicTitleOf(message.text, customKeywords)
            ?: activityTitleOf(lower).takeIf { isEverydayPlan(lower, date, times, sentZdt) }

        val pool = if (topic == null) plans else plans.filter { titlesCompatible(topic, it.title) }
        if (pool.isEmpty()) return null
        val open = pool.firstOrNull { it.status == MeetingStatus.DISCUSSING }

        if (date != null) {
            val sameDay = pool.firstOrNull { planDate(it) == date.date }
            return when {
                sameDay != null -> sameDay
                hasRescheduleIntent(lower) && !isDiscussionOrQuestion(lower) -> pool.first()
                else -> open
            }
        }
        if (hasCancellationIntent(lower)) {
            return open ?: pool.minByOrNull { it.meetingTimeMillis ?: Long.MAX_VALUE }
        }
        if (times.isEmpty() && hasConfirmationIntent(lower)) return open ?: pool.first()
        return pool.first()
    }

    private fun planDate(plan: ActiveMeetingContext): LocalDate? =
        plan.meetingTimeMillis?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }

    private fun titlesCompatible(a: String, b: String): Boolean = a == b || a == PLAN_TITLE || b == PLAN_TITLE ||
        (a in meetingFamilyTitles && b in meetingFamilyTitles && (a in genericTitles || b in genericTitles))

    private fun activityTitleOf(lowerText: String): String? {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return activityTitles.firstOrNull { it.first.containsMatchIn(folded) }?.second
    }

    /** A plan told without any meeting word: "yarın 8'de bizde", "akşam 9'da maç var". */
    private fun isEverydayPlan(
        lowerText: String,
        date: DateRef?,
        times: List<ParsedTime>,
        sentZdt: ZonedDateTime
    ): Boolean {
        if (times.isEmpty() || lowerText.length > 240) return false
        if (date == null && detectPeriodHint(lowerText) == PeriodHint.NONE) return false
        if (isPersonalStatement(lowerText)) return false
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        val today = sentZdt.toLocalDate()
        if ((date == null || date.date == today) && finishedVerbRegex.containsMatchIn(folded)) return false
        return activityTitleOf(lowerText) != null || sharedPlanRegex.containsMatchIn(folded)
    }

    private fun isPersonalStatement(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return personalStatementRegex.containsMatchIn(folded) && !sharedFirstPersonRegex.containsMatchIn(folded)
    }

    private fun isScheduleQuestion(lowerText: String): Boolean = Regex(
        """(?<![a-z])(?:(?:var|olacak|olucak|yapalim|yapsak|yapiyor|toplaniyor|bulusuyor|bulusalim|toplanalim|musait|uygun) ?m[iu]|ne zaman|kacta|kaca|saat kac|hangi (?:gun|saat))"""
    ).containsMatchIn(TurkishTextUtils.asciiFoldTr(lowerText))

    private fun isDayAnnouncement(lowerText: String, title: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        if (Regex("""(?<![a-z])(?:yok|calis[a-z]*|degil)(?![a-z])""").containsMatchIn(folded)) return false
        if (isPersonalStatement(lowerText)) return false
        val announced = Regex(
            """(?<![a-z])(?:var|kadar|son gun[a-z]*|olacak|yapilacak|basliyor|yapiyoruz|toplaniyoruz|bulusuyoruz|toplanacagiz|toplanicaz|bulusacagiz|gorusecegiz|kaldi)(?![a-z])"""
        ).containsMatchIn(folded)
        return announced || (title in dayBoundTitles && folded.trim().split(Regex("""\s+""")).size <= 8)
    }

    /** Resolves a stored candidate label such as "21:00" or "29 Ara 15:00"; null when it cannot be a future time. */
    fun parseCandidateLabelMillis(label: String, nowMillis: Long = System.currentTimeMillis()): Long? =
        parseCandidateLabelToFuture(label, Instant.ofEpochMilli(nowMillis).atZone(zoneId))
            ?.toInstant()?.toEpochMilli()

    private fun sentAt(message: AnalyzerMessage, nowMillis: Long): ZonedDateTime {
        val millis = message.timestampMillis.takeIf { it in 1..nowMillis } ?: nowMillis
        return Instant.ofEpochMilli(millis).atZone(zoneId)
    }

    /** Lowercases, drops links (their digits and "?" are not chat content) and turns spoken hours into digits. */
    private fun prepareText(text: String): String {
        val withoutUrls = urlRegex.replace(TurkishTextUtils.lowercaseTr(text), " ")
        return hourWordRegex.replace(withoutUrls) { m ->
            val prefix = m.groupValues[1]
            val word = m.groupValues[2]
            val suffix = m.groupValues[3]
            val afterSaat = prefix.startsWith("saat")
            // "bir"/"on" double as "a" / "him": require a time prefix or "buçuk" for them
            val ambiguous = word == "bir" || word == "on"
            val isHour = afterSaat ||
                (suffix.isNotEmpty() && (!ambiguous || prefix.isNotEmpty() || suffix.contains("bu")))
            if (isHour) "$prefix${hourWords.getValue(word)}" else m.value
        }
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
            Regex("""(?<![a-z])${Regex.escape(fMarker)}""").containsMatchIn(folded)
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

    /** Cancellation wording other than "ertelendi", which only postpones when a new day is given. */
    private fun hasHardCancellation(lowerText: String): Boolean {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        return cancellationKeywords
            .map { TurkishTextUtils.asciiFoldTr(it) }
            .any { !it.contains("ertelendi") && folded.contains(it) }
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
        return Regex("""(?<![a-zçğıöşü])m[ıiuü](?:s[ıiuü]n(?:[ıiuü]z)?|y[ıiuü][mz])?(?![a-zçğıöşü])""").containsMatchIn(lowerText)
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

    /** Numeric dates: DD/MM, DD.MM.YYYY, or DD.MM when the text says "tarih" or gives a separate clock time after it. */
    private fun findNumericDates(text: String): List<MatchResult> =
        dayMonthNumericRegex.findAll(text).filter { m ->
            val day = m.groupValues[1].toIntOrNull() ?: 99
            val month = m.groupValues[2].toIntOrNull() ?: 99
            if (day !in 1..31 || month !in 1..12) return@filter false
            if (m.value.contains("/") || m.groupValues[3].isNotBlank() || text.contains("tarih")) return@filter true
            if (m.groupValues[2].length != 2 || text.substring(0, m.range.first).trimEnd().endsWith("saat")) {
                return@filter false
            }
            val rest = text.substring(m.range.last + 1)
            val clock = Regex("""(?<!\d)\d{1,2}:\d{2}|saat\s+\d""").find(rest) ?: return@filter false
            !Regex("""[-–—]|veya|ya\s+da|yoksa|(?<![a-z])m[ıiuü](?![a-z])""")
                .containsMatchIn(rest.substring(0, clock.range.first))
        }.toList()

    /** The day and clock times a message names; "1 saat sonra" gives both. */
    private fun readWhen(
        lowerText: String,
        sentZdt: ZonedDateTime,
        fallbackDate: LocalDate? = null
    ): Pair<DateRef?, List<ParsedTime>> {
        val date = parseDate(lowerText, sentZdt.toLocalDate())
        val times = extractTimes(lowerText, date?.date ?: fallbackDate, sentZdt)
        val minutes = RelativeDates.find(lowerText, sentZdt.toLocalDate()).minutesAhead
        if (minutes == null || times.isNotEmpty() || (date != null && date.date != sentZdt.toLocalDate())) {
            return date to times
        }
        val at = sentZdt.truncatedTo(ChronoUnit.MINUTES).plusMinutes(minutes)
        val time = ParsedTime(at.hour, at.minute, PeriodHint.NONE, String.format(java.util.Locale.ROOT, "%02d:%02d", at.hour, at.minute))
        return DateRef(at.toLocalDate()) to listOf(time)
    }

    private fun extractTimes(
        lowerText: String,
        parsedDate: LocalDate?,
        nowZdt: ZonedDateTime
    ): List<ParsedTime> {
        fun blank(m: MatchResult): String = " ".repeat(m.value.length)

        // "2 ay sonra 22'de": what was read as a date must not be read again as a clock time.
        // "ayın 28'i" goes first, or blanking only the "28" would let "ayın" swallow the hour after it.
        val undated = StringBuilder(lowerText.replace(monthDayRegex, ::blank))
        RelativeDates.find(lowerText, nowZdt.toLocalDate()).consumed.forEach { range ->
            for (i in range) undated.setCharAt(i, ' ')
        }

        // Remove duration/price/quantity noise, "ayın 28'i" and rejected times ("3'te değil") before scanning
        val denoised = undated.toString()
            .replace(roomNumberRegex, ::blank)
            .replace(durationNoiseRegex, ::blank)
            .replace(negatedTimeRegex, ::blank)
        // "5'e çeyrek kala" / "8'i 10 geçe" become plain clock times
        val sanitized = quarterPhraseRegex.replace(denoised) { m ->
            val before = m.groupValues[5] == "kala"
            // "-e ... kala" and "-i ... geçe" are the only valid pairings
            if (before != m.groupValues[2].isNotEmpty()) return@replace m.value
            val minutes = m.groupValues[4].toIntOrNull() ?: 15
            val hour = resolveHour(
                m.groupValues[1], 0, false,
                detectPeriodHint(denoised.removeRange(m.range)), parsedDate, nowZdt
            )
            val total = Math.floorMod(hour * 60 + if (before) -minutes else minutes, 24 * 60)
            String.format(java.util.Locale.ROOT, "%02d:%02d ", total / 60, total % 60)
        }
        val results = mutableListOf<ParsedTime>()
        val usedRanges = mutableListOf<IntRange>()

        fun overlaps(range: IntRange): Boolean = usedRanges.any { it.first <= range.last && range.first <= it.last }
        fun afterMatchSnippet(range: IntRange): String {
            val idx = range.last + 1
            return if (idx < sanitized.length) sanitized.substring(idx).trimStart() else ""
        }

        val globalPeriod = detectPeriodHint(sanitized)

        // Identify numeric date ranges (DD/MM[/YYYY], DD.MM.YYYY, or DD.MM near "tarih") so they are never read as times
        val dateRanges = findNumericDates(sanitized).map { it.range }

        fun overlapsDate(range: IntRange): Boolean = dateRanges.any { it.first <= range.last && range.first <= it.last }

        // 1. Hour ranges (e.g. "15-17 arası", "15:00 - 16:00", "akşam 7-8 gibi")
        for (match in hourRangeRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val after = afterMatchSnippet(match.range)
            if (trailingMonthRegex.containsMatchIn(after) || trailingUnitNoiseRegex.containsMatchIn(after)) continue

            val periodStr = match.groupValues[1]
            val rawH1 = match.groupValues[2].toIntOrNull() ?: continue
            val m1 = match.groupValues[3].toIntOrNull() ?: 0
            val m2 = match.groupValues[5].toIntOrNull() ?: 0
            val trailingHint = match.groupValues[6]

            val hasExplicitSignal = periodStr.isNotBlank() ||
                match.groupValues[3].isNotBlank() ||
                match.groupValues[5].isNotBlank() ||
                trailingHint.isNotBlank() ||
                match.value.lowercase(TurkishTextUtils.TR_LOCALE).contains("saat")

            val period = if (periodStr.isNotBlank()) detectPeriodHint(periodStr) else globalPeriod
            val adjacent = periodStr.isNotBlank()
            val h1 = resolveHour(match.groupValues[2], m1, match.groupValues[3].isNotBlank(), period, parsedDate, nowZdt, adjacent)
            val h2 = resolveHour(match.groupValues[4], m2, match.groupValues[5].isNotBlank(), period, parsedDate, nowZdt, adjacent)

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
            val explicitM1 = match.groupValues[3].toIntOrNull()
            val wordM1 = match.groupValues[4]
            val p2Str = match.groupValues[5]
            val explicitM2 = match.groupValues[7].toIntOrNull()
            val wordM2 = match.groupValues[8]

            val m1 = explicitM1 ?: wordMinuteToInt(wordM1)
            val m2 = explicitM2 ?: wordMinuteToInt(wordM2)
            val p1 = if (p1Str.isNotBlank()) detectPeriodHint(p1Str) else globalPeriod
            val p2 = if (p2Str.isNotBlank()) detectPeriodHint(p2Str) else p1

            val h1 = resolveHour(match.groupValues[2], m1, explicitM1 != null, p1, parsedDate, nowZdt, p1Str.isNotBlank())
            val h2 = resolveHour(match.groupValues[6], m2, explicitM2 != null, p2, parsedDate, nowZdt, (p1Str + p2Str).isNotBlank())

            if (h1 in 0..23 && m1 in 0..59 && h2 in 0..23 && m2 in 0..59) {
                results.add(ParsedTime(h1, m1, p1, match.value.trim()))
                results.add(ParsedTime(h2, m2, p2, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 3. Question-particle paired hours (e.g. "3 mü 5 mi?", "15:00 mı olsun 17:00 mi?")
        for (match in questionPairHourRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val explicitM1 = match.groupValues[2].toIntOrNull()
            val explicitM2 = match.groupValues[4].toIntOrNull()
            val m1 = explicitM1 ?: 0
            val m2 = explicitM2 ?: 0
            val h1 = resolveHour(match.groupValues[1], m1, explicitM1 != null, globalPeriod, parsedDate, nowZdt)
            val h2 = resolveHour(match.groupValues[3], m2, explicitM2 != null, globalPeriod, parsedDate, nowZdt)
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
            val explicitMin = match.groupValues[3].toIntOrNull()
            val wordMin = match.groupValues[4]
            val minute = explicitMin ?: wordMinuteToInt(wordMin)
            val hour = resolveHour(match.groupValues[2], minute, explicitMin != null, period, parsedDate, nowZdt, adjacentPeriod = true)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, period, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 5. "saat 15", "saat 19:30", "saat 8 buçuk"
        for (match in saatWordRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val explicitMin = match.groupValues[2].toIntOrNull()
            val wordMin = match.groupValues[3]
            val minute = explicitMin ?: wordMinuteToInt(wordMin)
            val hour = resolveHour(match.groupValues[1], minute, explicitMin != null, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 6. Explicit HH:MM or HH.MM (skip numeric dates)
        for (match in hhmmRegex.findAll(sanitized)) {
            if (overlaps(match.range) || overlapsDate(match.range)) continue
            val minute = match.groupValues[2].toIntOrNull() ?: continue
            val hour = resolveHour(match.groupValues[1], minute, true, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 7. Spoken half/quarter (e.g. "8 buçuk", "8 buçukta", "9 çeyrekte")
        for (match in spokenHalfRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val minute = wordMinuteToInt(match.groupValues[2])
            val hour = resolveHour(match.groupValues[1], minute, false, globalPeriod, parsedDate, nowZdt)
            if (hour in 0..23 && minute in 0..59) {
                results.add(ParsedTime(hour, minute, globalPeriod, match.value.trim()))
                usedRanges.add(match.range)
            }
        }

        // 8. Suffixed hours (e.g. "17'de", "10'da", "20de", "7 gibi")
        for (match in suffixedHourRegex.findAll(sanitized)) {
            if (overlaps(match.range)) continue
            val after = afterMatchSnippet(match.range)
            if (trailingMonthRegex.containsMatchIn(after) || trailingUnitNoiseRegex.containsMatchIn(after)) continue
            val hour = resolveHour(match.groupValues[1], 0, false, globalPeriod, parsedDate, nowZdt)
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

    private val nightWordRegex = Regex("""(?<![a-zçğıöşü])gece(?:ye|nin|si|ki|leyin)?(?![a-zçğıöşü])""")

    private fun detectPeriodHint(lowerText: String): PeriodHint {
        val folded = TurkishTextUtils.asciiFoldTr(lowerText)
        fun hasWord(stem: String) = Regex("(?<![a-z])$stem").containsMatchIn(folded)
        return when {
            hasWord("ogleden sonra") -> PeriodHint.AFTERNOON
            hasWord("aksam") -> PeriodHint.EVENING
            // Matched unfolded: "geçen", "geçerli" and "geçe" would all fold into "gece"
            nightWordRegex.containsMatchIn(lowerText) -> PeriodHint.NIGHT
            hasWord("sabah") -> PeriodHint.MORNING
            hasWord("ogle") -> PeriodHint.NOON
            else -> PeriodHint.NONE
        }
    }

    /**
     * Maps a written hour to 0..23. A leading zero ("08:30") is 24-hour notation and stays literal
     * unless a period word stands right next to it ("akşam 08:30").
     */
    private fun resolveHour(
        rawText: String,
        minute: Int,
        explicitMinutes: Boolean,
        period: PeriodHint,
        parsedDate: LocalDate?,
        sentZdt: ZonedDateTime,
        adjacentPeriod: Boolean = false
    ): Int {
        val raw = rawText.toInt()
        if (raw >= 13 || raw == 0) return raw
        if (rawText.startsWith("0") && !adjacentPeriod) return raw
        return when (period) {
            PeriodHint.MORNING -> if (raw == 12) 0 else raw
            PeriodHint.NOON -> if (raw <= 5) raw + 12 else raw
            PeriodHint.AFTERNOON -> if (raw < 12) raw + 12 else raw
            PeriodHint.EVENING -> if (raw < 12) raw + 12 else 0
            PeriodHint.NIGHT -> when (raw) {
                12 -> 0
                in 8..11 -> raw + 12
                else -> raw
            }
            PeriodHint.NONE -> {
                val date = parsedDate ?: sentZdt.toLocalDate()
                val morningPassed = date == sentZdt.toLocalDate() &&
                    date.atTime(raw, minute).atZone(zoneId).isBefore(sentZdt)
                when {
                    // Colloquial Turkish: "5'te" / "5:30'da" mean the afternoon
                    raw <= 6 -> raw + 12
                    raw == 7 && !explicitMinutes -> 19
                    raw in 7..9 && morningPassed -> raw + 12
                    // "10:00" is unambiguous 24-hour notation; "10'da" may still mean 22:00
                    raw in 10..11 && !explicitMinutes && morningPassed -> raw + 12
                    else -> raw
                }
            }
        }
    }

    private fun dateOrNull(year: Int?, month: Int, day: Int, today: LocalDate): DateRef? = try {
        val candidate = LocalDate.of(year ?: today.year, month, day)
        DateRef(if (year == null && candidate.isBefore(today)) candidate.plusYears(1) else candidate)
    } catch (_: Exception) {
        null
    }

    private fun weekdayPattern(name: String): String =
        TurkishTextUtils.asciiFoldTr(name) + "(?:['’]?(?:ye|ya|yi|a|i|nin|in|dan|den|leri|lari|ki|si))?"

    /** A written calendar date: "22 şubat", "22.02.2027". */
    private fun calendarDate(lowerText: String, today: LocalDate): DateRef? {
        // DD <monthName or abbrev> [YYYY]
        dayMonthWordRegex.find(lowerText)?.let { match ->
            val monthKey = match.groupValues[2].ifBlank { match.groupValues[3] }
            val month = monthMap[monthKey] ?: monthMap[TurkishTextUtils.asciiFoldTr(monthKey)]
            if (month != null) {
                return dateOrNull(match.groupValues[4].toIntOrNull(), month, match.groupValues[1].toInt(), today)
            }
        }

        // DD/MM[/YYYY], DD.MM.YYYY or DD.MM next to a clock time
        findNumericDates(lowerText).firstOrNull()?.let { match ->
            val year = match.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            return dateOrNull(year, match.groupValues[2].toInt(), match.groupValues[1].toInt(), today)
        }
        return null
    }

    /**
     * "2 gün sonra sınav var, yarın 3'te toplanalım" names two days: the one written next to the clock time,
     * or to the meeting word when there is no time, is the plan's. Null keeps the counted day.
     */
    private fun plainDayNearerThePlan(folded: String, counted: List<IntRange>, today: LocalDate): DateRef? {
        val plain = plainDayRegex.find(folded) ?: return null
        val rest = StringBuilder(folded)
        counted.forEach { range -> for (i in range) rest.setCharAt(i, ' ') }
        val anchor = foldedClockRegex.find(rest)?.range
            ?: meetingKeywords.map { TurkishTextUtils.asciiFoldTr(it) }
                .map { it to folded.indexOf(it) }
                .filter { it.second >= 0 }
                .minByOrNull { it.second }
                ?.let { (word, at) -> at until at + word.length }
            ?: return null

        fun distance(range: IntRange) = maxOf(anchor.first - range.last, range.first - anchor.last, 0)
        val countedDistance = counted.minOfOrNull { distance(it) } ?: return null
        if (distance(plain.range) > countedDistance) return null
        if (distance(plain.range) == countedDistance && plain.range.first > anchor.first) return null
        return DateRef(if (plain.groupValues[1] == "yarin") today.plusDays(1) else today)
    }

    private val plainDayRegex = Regex("""(?<![a-z])(yarin|bugun)(?:ki)?(?![a-z])(?!\s+degil)""")
    private val foldedClockRegex = Regex(
        """saat\s*\d{1,2}|\d{1,2}[:.]\d\d|\d{1,2}\s*['’]?\s*(?:de|da|te|ta|ye|ya|e|a)(?![a-z0-9])"""
    )

    /** True when a day that was counted out ("2 ay sonra 22'de") disagrees with what [other] answered. */
    fun countedDayDiffers(message: AnalyzerMessage, own: MeetingAnalysisResult, other: MeetingAnalysisResult): Boolean {
        if (own.status != MeetingStatus.CONFIRMED || other.status != MeetingStatus.CONFIRMED) return false
        val ownMillis = own.confirmedTimeMillis ?: return false
        val otherMillis = other.confirmedTimeMillis ?: return false
        val sent = Instant.ofEpochMilli(message.timestampMillis).atZone(zoneId).toLocalDate()
        if (RelativeDates.find(prepareText(message.text), sent).offsetDate == null) return false
        fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
        return day(ownMillis) != day(otherMillis)
    }

    private fun parseDate(lowerText: String, today: LocalDate): DateRef? {
        val full = TurkishTextUtils.asciiFoldTr(lowerText)
        fun has(pattern: String, text: String = full) = Regex("(?<![a-z])(?:$pattern)(?![a-z])").containsMatchIn(text)

        if (has("obur gun[a-z]*|yarindan sonra[a-z]*|yarin degil ertesi gun[a-z]*")) return DateRef(today.plusDays(2))

        // Drop rejected days ("yarın değil cuma") but keep "yarın değil mi?"
        val weekdayNames = weekdayMap.keys.map { TurkishTextUtils.asciiFoldTr(it) }.distinct()
        val folded = full.replace(
            Regex("(?<![a-z])(?:bugun|yarin|${weekdayNames.joinToString("|")}) degil(?![a-z])(?! *mi)"),
            " "
        )
        val nextWeek = has("haftaya|gelecek hafta|onumuzdeki hafta", folded)
        val relative = RelativeDates.find(lowerText, today)
        // "seneye 15 martta" said before March still means next year
        val nextYear = has("seneye|gelecek (?:yil|sene)", folded)
        fun yearAdjusted(date: LocalDate) = if (nextYear && date.year == today.year) date.plusYears(1) else date
        val calendar = calendarDate(lowerText, today)?.let { DateRef(yearAdjusted(it.date)) }
        // "2 hafta sonra salı": that weekday of the week two weeks ahead
        relative.weekOf?.let { monday ->
            weekdayMap.entries
                .firstOrNull { has(weekdayPattern(it.key), folded) }
                ?.let { return DateRef(monday.plusDays((it.value.value - 1).toLong())) }
        }
        relative.offsetDate?.let {
            return calendar ?: plainDayNearerThePlan(folded, relative.consumed, today) ?: DateRef(yearAdjusted(it))
        }
        when {
            has("haftaya bugun", folded) -> return DateRef(today.plusDays(7))
            has("ertesi gun[a-z]*", folded) -> return DateRef(today.plusDays(1))
            has("yarin(?:ki[a-z]*|a|da)?", folded) -> return DateRef(today.plusDays(1))
            has("bugun(?:ku[a-z]*|e)?|bu (?:sabah|ogle|oglen|aksam|gece)[a-z]*", folded) -> return DateRef(today)
        }

        calendar?.let { return it }

        // "ayın 28'inde"
        monthDayRegex.find(lowerText)?.let { match ->
            val day = match.groupValues[1].toInt()
            val month = if (day < today.dayOfMonth) today.plusMonths(1) else today
            return dateOrNull(month.year, month.monthValue, day, today)
        }
        relative.namedDate?.let { return DateRef(it) }

        // Weekdays with optional case suffix (e.g. "pazartesi", "cumaya", "haftaya salı")
        for ((name, dow) in weekdayMap) {
            if (has(weekdayPattern(name), folded)) {
                if (nextWeek) {
                    val nextMonday = today.plusDays((8 - today.dayOfWeek.value).toLong())
                    return DateRef(nextMonday.plusDays((dow.value - 1).toLong()))
                }
                val daysAhead = (dow.value - today.dayOfWeek.value + 7) % 7
                return DateRef(today.plusDays(daysAhead.toLong()), rollsWeekly = daysAhead == 0)
            }
        }

        return if (nextWeek) DateRef(today.plusDays(7)) else null
    }

    private fun inferInheritedDate(
        parsedTime: ParsedTime,
        activeMeeting: ActiveMeetingContext?,
        recentMessages: List<AnalyzerMessage>,
        nowZdt: ZonedDateTime
    ): DateRef? {
        val today = nowZdt.toLocalDate()

        // 1. A new time for an already confirmed meeting keeps that meeting's day
        if (activeMeeting?.status == MeetingStatus.CONFIRMED && activeMeeting.meetingTimeMillis != null) {
            val current = Instant.ofEpochMilli(activeMeeting.meetingTimeMillis).atZone(zoneId)
            val date = current.toLocalDate()
            // After-midnight meetings belong to the previous evening; resolveDate adds that day back
            return DateRef(if (current.hour < 6 && isAfterMidnight(parsedTime)) date.minusDays(1) else date)
        }

        // 2. Prefer an explicit date already attached to the matching candidate in activeMeeting
        val timeFormatted = parsedTime.formatted()
        activeMeeting?.candidateTimes?.forEach { candidate ->
            if (candidate.endsWith(timeFormatted)) {
                val candidateDate = parseDate(TurkishTextUtils.lowercaseTr(candidate), today)
                if (candidateDate != null && !candidateDate.date.isBefore(today)) {
                    return candidateDate
                }
            }
        }

        // 3. While nothing is agreed, an earlier message may already have named the day
        // ("yarın toplantı yapalım" ... "8'de olsun")
        if (activeMeeting?.status != MeetingStatus.CONFIRMED) {
            for (msg in recentMessages.dropLast(1).asReversed()) {
                val lower = prepareText(msg.text)
                if (activeMeeting == null && !hasBuiltInMeetingKeyword(lower)) continue
                val sent = sentAt(msg, nowZdt.toInstant().toEpochMilli())
                val priorDate = parseDate(lower, sent.toLocalDate())
                if (priorDate != null && !priorDate.date.isBefore(today)) {
                    return priorDate
                }
            }
        }

        return null
    }

    private fun isAfterMidnight(time: ParsedTime): Boolean =
        time.hour < 6 && (time.explicitPeriod == PeriodHint.NIGHT || time.explicitPeriod == PeriodHint.EVENING)

    /** "bu gece 1'de" said in the evening means the calendar day after. */
    private fun resolveDate(time: ParsedTime, ref: DateRef?, sentZdt: ZonedDateTime): LocalDate {
        val date = ref?.date ?: sentZdt.toLocalDate()
        val alreadyThatNight = date == sentZdt.toLocalDate() && sentZdt.hour < 6
        return if (isAfterMidnight(time) && !alreadyThatNight) date.plusDays(1) else date
    }

    private fun resolveFutureDateTime(
        parsedTime: ParsedTime,
        parsedDate: DateRef?,
        sentZdt: ZonedDateTime,
        nowZdt: ZonedDateTime
    ): ZonedDateTime? {
        var candidate = resolveDate(parsedTime, parsedDate, sentZdt)
            .atTime(LocalTime.of(parsedTime.hour, parsedTime.minute))
            .atZone(zoneId)
        if (parsedDate?.rollsWeekly == true && candidate.isBefore(sentZdt)) {
            candidate = candidate.plusWeeks(1)
        }
        // Strict past-time rejection! Never roll past times forward unless the user explicitly specified a future date
        return candidate.takeIf { it.isAfter(nowZdt.minusMinutes(1)) }
    }

    private fun formatCandidateLabel(
        parsedTime: ParsedTime,
        parsedDate: DateRef?,
        sentZdt: ZonedDateTime,
        nowZdt: ZonedDateTime
    ): String {
        val date = resolveDate(parsedTime, parsedDate, sentZdt)
        return if (date != nowZdt.toLocalDate()) {
            date.atTime(parsedTime.hour, parsedTime.minute).atZone(zoneId).format(displayDateTimeFormatter)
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
            val lower = prepareText(msg.text)
            val sent = sentAt(msg, nowZdt.toInstant().toEpochMilli())
            val (date, times) = readWhen(lower, sent)
            val time = times.singleOrNull() ?: continue
            val effectiveDate = date ?: inferInheritedDate(time, activeMeeting, recentMessages, nowZdt)
            resolveFutureDateTime(time, effectiveDate, sent, nowZdt)?.let { return it }
        }
        return null
    }

    private fun parseCandidateLabelToFuture(label: String, nowZdt: ZonedDateTime): ZonedDateTime? {
        val lower = TurkishTextUtils.lowercaseTr(label)
        val date = parseDate(lower, nowZdt.toLocalDate())
        val time = extractTimes(lower, date?.date, nowZdt).firstOrNull() ?: return null
        return resolveFutureDateTime(time, date, nowZdt, nowZdt)
    }

    private fun inferMeetingTitle(
        latestText: String,
        activeMeeting: ActiveMeetingContext?,
        recentMessages: List<AnalyzerMessage>,
        customKeywords: Set<String>,
        everydayPlan: Boolean,
        activityTitle: String?
    ): String {
        if (activeMeeting != null && activeMeeting.title.isNotBlank() &&
            activeMeeting.title != DEFAULT_TITLE && activeMeeting.title != PLAN_TITLE
        ) {
            return activeMeeting.title
        }
        return topicTitleOf(latestText, customKeywords)
            ?: activityTitle
            ?: recentMessages.asReversed().firstNotNullOfOrNull { topicTitleOf(it.text, customKeywords) }
            ?: activeMeeting?.title?.takeIf { it.isNotBlank() }
            ?: if (everydayPlan) PLAN_TITLE else DEFAULT_TITLE
    }

    /** What a single message is about, or null when it names no topic. */
    private fun topicTitleOf(text: String, customKeywords: Set<String>): String? {
        val lowerText = TurkishTextUtils.lowercaseTr(text)
        val foldedText = TurkishTextUtils.asciiFoldTr(lowerText)

        // 1. Prefer specific custom keywords (e.g. "halı saha" -> "Halı Saha", "sınav" -> "Sınav")
        customKeywords
            .map { it.trim() }
            .filter { kw ->
                val folded = TurkishTextUtils.asciiFoldTr(kw)
                folded.isNotEmpty() && folded !in builtInTitleKeywords
            }
            .sortedByDescending { it.length }
            .firstOrNull { matchesSingleCustomKeyword(text, lowerText, foldedText, it) }
            ?.let { return TurkishTextUtils.capitalizeTitleTr(it) }

        // 2. Built-in rich titles
        val lower = foldedText
        when {
            lower.contains("mulakat") -> return "Mülakat"
            lower.contains("odev") || lower.contains("teslim") || lower.contains("deadline") -> return "Ödev Teslimi"
            lower.contains("vize") || lower.contains("sinav") || lower.contains("quiz") || lower.contains("imtihan") || lower.contains("butunleme") || Regex("""(?<![a-z0-9])final(?!ly)""").containsMatchIn(lower) -> return "Vize / Sınav"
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
            lower.contains("bulusma") || lower.contains("bulusuyoruz") || lower.contains("bulusalim") ||
                lower.contains("bulusaca") || lower.contains("bulusuruz") -> return "Buluşma"
            lower.contains("toplanti") || lower.contains("toplanalim") || lower.contains("toplaniyoruz") ||
                lower.contains("toplanacagiz") || lower.contains("toplanicaz") -> return "Toplantı"
            lower.contains("gorusme") || lower.contains("gorusuruz") || lower.contains("goruselim") ||
                lower.contains("gorusecegiz") || lower.contains("gorusucez") -> return "Görüşme"
            lower.contains("brifing") -> return "Brifing"
            lower.contains("egitim") -> return "Eğitim"
            lower.contains("kongre") -> return "Kongre"
            lower.contains("turnuva") -> return "Turnuva"
            lower.contains("mezuniyet") -> return "Mezuniyet"
            lower.contains("toren") -> return "Tören"
            lower.contains("nikah") -> return "Nikah"
        }
        return null
    }

    private fun buildTrail(messages: List<AnalyzerMessage>): List<String> {
        return messages.takeLast(6).map { msg ->
            val timeStr = Instant.ofEpochMilli(msg.timestampMillis).atZone(zoneId).format(displayTimeFormatter)
            "[$timeStr] ${msg.sender}: ${msg.text}"
        }
    }

    companion object {
        private const val DEFAULT_TITLE = "Toplantı"

        /** Title of a plan whose subject was never named ("yarın 8'de bizde"). */
        private const val PLAN_TITLE = "Plan"
    }
}
