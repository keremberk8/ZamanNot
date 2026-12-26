package com.zamannot.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** What a message says about time relative to the day it was sent. */
data class RelativeWhen(
    /** A day counted from the send date ("3 gün sonra", "gelecek ay 5'inde"); beats "yarın" and "bugün". */
    val offsetDate: LocalDate? = null,
    /** Monday of the week meant by "2 hafta sonra salı". */
    val weekOf: LocalDate? = null,
    /** A part of the calendar ("22'sinde", "ay sonunda"); used when nothing else names a day. */
    val namedDate: LocalDate? = null,
    /** "1 saat sonra", "10 dakikaya". */
    val minutesAhead: Long? = null,
    /** A later time is meant but no day can be named ("ileride", "martta", "gelecek ay"). */
    val vague: Boolean = false,
    /** Text that must not be read again as a clock time or a duration. */
    val consumed: List<IntRange> = emptyList()
)

/** "1 saat ertelendi": how far an agreed plan moves. */
data class PlanShift(val amount: Long, val unit: ChronoUnit)

/**
 * "2 ay sonra 22'de", "3 güne", "yarım saat sonra", "ay sonunda".
 * Matches on ASCII-folded text, whose indices equal those of the lowercased input.
 */
object RelativeDates {
    private const val ONES = "bir|iki|uc|dort|bes|alti|yedi|sekiz|dokuz"
    private val oneWords = ONES.split("|")
    private val tenWords = mapOf("on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50)
    private const val NUMBER =
        """(?<![a-z0-9:.,%])(\d{1,3}|(?:on|yirmi|otuz|kirk|elli)(?: ?(?:$ONES))?|$ONES|yarim)( bucuk)?"""
    private const val MONTHS = "ocak|subat|mart|nisan|mayis|haziran|temmuz|agustos|eylul|ekim|kasim|aralik"
    private val monthNames = MONTHS.split("|")

    private val ahead = Regex(
        """$NUMBER\s*(dakika|dk|saat|gun|hafta|ay|yil|sene)\s+(?:sonra(?:ya|ki|da|si|sina|sinda)?|icinde|icerisinde|kaldi)(?![a-z])"""
    )

    /** "3 güne sınav var", "10 dakikaya"; "3 güne bir" means every three days. */
    private val dative = Regex(
        """$NUMBER\s*(gune|aya|haftaya|saate|dakikaya|dk ?ya|yila|seneye)(?![a-z])(?!\s+bir(?![a-z]))"""
    )
    private val past = Regex("""$NUMBER\s*(?:gun|hafta|ay|yil|sene)\s+(?:once|evvel)(?:ki|si)?(?![a-z])""")
    private val noticeAhead = Regex("""^\s+(?:haber|hatirlat|hazir|gel)""")
    private val nextMonthOrYear = Regex(
        """(?<![a-z])(?:(?:gelecek|onumuzdeki|obur|bir dahaki|sonraki)\s+(ay|yil|sene)(?:in|da|de)?|seneye)(?![a-z])"""
    )

    /** The day of month right after "2 ay sonra": "22", "22 de", "22'sinde". */
    private val dayAfterOffset = Regex(
        """^\s*(?:ayin\s+)?([0-3]?\d)(?![\d:]|\.\d)(?:\s*['’]?\s*(?:s?[iu]n[dt][ae]|s?[iu]|[dt][ae]|inci|nci|uncu|ncu)(?![a-z]))?(?![a-z0-9])(?!\s*(?:(?:kisi|tane|adet)[a-z]*|saat(?![a-z])(?!\s*\d)|(?:gun|hafta|ay|dakika|dk|bucuk|tl|yil|sene)(?![a-z])))"""
    )

    /** "22'sinde", "5'inde", "30 unda" anywhere in the message. */
    private val ordinalDay = Regex("""(?<![a-z0-9:.%])([0-3]?\d)\s*['’]?\s*s?[iu]n(?:[dt][ae]|[ae](?=\s+kadar))(?![a-z])""")

    /** "ocak 5", "martın 15'inde", "mart ayının 15'i". */
    private val dayOfNamedMonth = Regex(
        """(?<![a-z])(?:($MONTHS)(?:\s+ayinin|['’]?[iu]n)|(ocag|aralig)in|($MONTHS))\s+([0-3]?\d)(?![\d:]|\.\d)(?:\s*['’]?\s*(?:s?[iu](?:n[dt][ae])?|[dt][ae])(?![a-z]))?(?!\s*(?:kisi|gun|hafta|dakika|dk|bucuk|tl|saatlik)(?![a-z]))"""
    )
    private val namesThatAreMonths = setOf("nisan", "haziran", "temmuz", "eylul", "ekim", "kasim")
    private val locativeEnd = Regex("""[dt][ae]$""")
    private val monthWithoutDay = Regex("""(?<![a-z])(?:$MONTHS)(?:['’]?(?:ta|te|da|de)|\s+ayinda)(?![a-z])""")
    private val vagueWords = Regex(
        """(?<![a-z])(?:birkac\s+(?:(?:gun|hafta|ay|yil|sene|saat|dakika)\s+(?:sonra|icinde|icerisinde)[a-z]*|gune|haftaya|aya|saate|seneye)|(?:ileride|ilerde)(?!\s+(?:sag|sol))|ilerleyen\s+[a-z]+)(?![a-z])"""
    )
    private val monthEnd = Regex("""(?<![a-z])ay(?:in)?\s+sonu(?:nda|na)?(?![a-z])""")
    private val monthStart = Regex("""(?<![a-z])ay(?:in)?\s+basi(?:nda|na)?(?![a-z])""")
    private val yearEnd = Regex("""(?<![a-z])yil(?:in)?\s+sonu(?:nda|na)?(?![a-z])""")
    private val partOfWeek = Regex(
        """(?<![a-z])(?:(haftaya|gelecek|onumuzdeki)\s+)?hafta\s?(sonu|basi|ortasi)(?:nda|na)?(?![a-z])"""
    )

    /** The count starts at another event, not now: "dersten 2 saat sonra". */
    private val otherAnchor = Regex(
        """ondan|isten|[a-z]+[dt][iu]kt[ae]n|(?:ders|toplanti|mac|sinav|yemek|okul|bulusma|gorusme|sunum|vize|final|kahvalti|iftar|mesai|antrenman|seminer|tatil|bayram|mezuniyet)[a-z]*[dt][ae]n"""
    )
    private val endingVerb = Regex("""(?<![a-z])bit(?:iyor|ecek|er|mis|ti|me)""")
    private val clockPrefixes = setOf("saat", "sabah", "aksam", "gece", "oglen")

    private const val SHIFT_UNIT = "(dakika|dk|saat|gun|hafta|ay)"
    private const val POSTPONED = "ertele(?:ndi|dik|niyor|yecegiz)"
    private val laterShift = listOf(
        Regex("""$NUMBER\s*$SHIFT_UNIT\s+(?:(?:sonraya|ileriye|ileri)\s+)?(?:$POSTPONED|sarkti|sarkittik)(?![a-z])"""),
        Regex("""$NUMBER\s*$SHIFT_UNIT\s+ileri(?:ye)?\s+(?:alindi|aldik|atildi|attik)(?![a-z])"""),
        Regex("""(?<![a-z])$POSTPONED\s+$NUMBER\s*$SHIFT_UNIT(?![a-z])""")
    )
    private val earlierShift =
        Regex("""$NUMBER\s*$SHIFT_UNIT\s+(?:one|erkene)\s+(?:alindi|aldik|cekildi|cektik)(?![a-z])""")

    /** "toplantı 1 saat ertelendi", "15 dk öne alındı": moves relative to the plan, not to today. */
    fun postponement(lowerText: String): PlanShift? {
        val text = TurkishTextUtils.asciiFoldTr(lowerText)
        val earlier = earlierShift.find(text)
        val match = earlier ?: laterShift.firstNotNullOfOrNull { it.find(text) } ?: return null
        val amount = amountOf(match.groupValues[1], match.groupValues[2].isNotEmpty()) ?: return null
        val (size, unit) = when (unitOf(match.groupValues[3])) {
            "dakika" -> amount to ChronoUnit.MINUTES
            "saat" -> amount * 60 to ChronoUnit.MINUTES
            "gun" -> amount to ChronoUnit.DAYS
            "hafta" -> amount * 7 to ChronoUnit.DAYS
            else -> amount to ChronoUnit.MONTHS
        }
        if (size % 1.0 != 0.0) return null
        return PlanShift(if (earlier != null) -size.toLong() else size.toLong(), unit)
    }

    fun find(lowerText: String, today: LocalDate): RelativeWhen {
        val text = TurkishTextUtils.asciiFoldTr(lowerText)
        val consumed = mutableListOf<IntRange>()
        var vague = vagueWords.containsMatchIn(text) ||
            monthWithoutDay.findAll(text).any { previousWord(text, it.range.first) !in setOf("o", "bu", "su") }
        var offsetDate: LocalDate? = null
        var weekOf: LocalDate? = null
        var namedDate: LocalDate? = null
        var minutesAhead: Long? = null
        var months: Long? = null
        var monthsEndIndex = 0
        var needsDay = false

        for (match in (ahead.findAll(text) + dative.findAll(text)).sortedBy { it.range.first }) {
            val before = previousWord(text, match.range.first)
            val unit = unitOf(match.groupValues[3])
            // "saat 3 haftaya" is three o'clock next week, not three weeks
            if (dative.matches(match.value) && before in clockPrefixes) continue
            consumed.add(match.range)
            val clockUnit = unit == "dakika" || unit == "saat"
            if (otherAnchor.matches(before)) {
                if (!clockUnit) vague = true
                continue
            }
            if (offsetDate != null || months != null || minutesAhead != null) continue
            val amount = amountOf(match.groupValues[1], match.groupValues[2].isNotEmpty()) ?: continue
            if (clockUnit) {
                if (!endingVerb.containsMatchIn(text)) {
                    minutesAhead = (if (unit == "saat") amount * 60 else amount).toLong()
                }
                continue
            }
            if (amount % 1.0 != 0.0) {
                vague = true
                continue
            }
            val count = amount.toLong()
            val base = if (before == "yarindan") today.plusDays(1) else today
            when (unit) {
                "gun" -> offsetDate = base.plusDays(count)
                "hafta" -> {
                    offsetDate = base.plusWeeks(count)
                    weekOf = base.plusWeeks(count).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                }
                else -> {
                    months = if (unit == "ay") count else count * 12
                    monthsEndIndex = match.range.last + 1
                }
            }
        }

        past.findAll(text).forEach {
            consumed.add(it.range)
            val instruction = otherAnchor.matches(previousWord(text, it.range.first)) ||
                noticeAhead.containsMatchIn(text.substring(it.range.last + 1))
            if (!instruction) vague = true
        }

        if (offsetDate == null && months == null) {
            nextMonthOrYear.find(text)?.let { match ->
                months = if (match.groupValues[1] == "ay") 1L else 12L
                monthsEndIndex = match.range.last + 1
                needsDay = true
                consumed.add(match.range)
            }
        }

        // "22 ocak 14'te" is the 22nd at 14, not 14 January
        dayOfNamedMonth.findAll(text)
            .firstOrNull { match ->
                val bare = match.groupValues[3]
                // "Eylül 5'te gelecek" is a person arriving at five
                bare.isEmpty() || (
                    text.substring(0, match.range.first).trimEnd().lastOrNull()?.isDigit() != true &&
                        !(bare in namesThatAreMonths && locativeEnd.containsMatchIn(match.value))
                    )
            }
            ?.let { match ->
            val name = match.groupValues[1].ifEmpty { match.groupValues[3] }
            val month = when {
                name.isNotEmpty() -> monthNames.indexOf(name) + 1
                match.groupValues[2] == "ocag" -> 1
                else -> 12
            }
            val date = runCatching { LocalDate.of(today.year, month, match.groupValues[4].toInt()) }.getOrNull()
            if (date != null) {
                offsetDate = if (date.isBefore(today)) date.plusYears(1) else date
                consumed.add(match.range)
            }
        }

        var day: Int? = null
        if (months != null) {
            dayAfterOffset.find(text.substring(monthsEndIndex))?.let { match ->
                day = match.groupValues[1].toInt()
                consumed.add(monthsEndIndex + match.range.first..monthsEndIndex + match.range.last)
            }
        }
        if (day == null) {
            ordinalDay.findAll(text)
                .firstOrNull { match ->
                    previousWord(text, match.range.first) != "saat" &&
                        consumed.none { match.range.first in it }
                }
                ?.let { match ->
                    day = match.groupValues[1].toInt()
                    consumed.add(match.range)
                }
        }
        val dayOfMonth = day?.takeIf { it in 1..31 }
        val atEnd = monthEnd.containsMatchIn(text)
        val atStart = monthStart.containsMatchIn(text)

        val shift = months
        if (shift != null) {
            val month = today.plusMonths(shift)
            offsetDate = when {
                dayOfMonth != null -> month.withDayOfMonth(minOf(dayOfMonth, month.lengthOfMonth()))
                atEnd -> month.withDayOfMonth(month.lengthOfMonth())
                atStart -> month.withDayOfMonth(1)
                needsDay -> null
                else -> month
            }
            if (offsetDate == null) vague = true
        } else {
            namedDate = when {
                dayOfMonth != null -> nextDayOfMonth(today, dayOfMonth)
                atEnd -> today.withDayOfMonth(today.lengthOfMonth())
                atStart -> today.plusMonths(1).withDayOfMonth(1)
                yearEnd.containsMatchIn(text) -> LocalDate.of(today.year, 12, 31)
                else -> partOfWeek.find(text)?.let { dayInWeek(today, it.groupValues[2], it.groupValues[1].isNotEmpty()) }
            }
        }

        return RelativeWhen(offsetDate, weekOf, namedDate, minutesAhead, vague, consumed)
    }

    private fun previousWord(text: String, index: Int): String =
        text.substring(0, index).trimEnd().takeLastWhile { it in 'a'..'z' }

    private fun unitOf(word: String): String = when {
        word.startsWith("dakika") || word.startsWith("dk") -> "dakika"
        word.startsWith("saat") -> "saat"
        word.startsWith("gun") -> "gun"
        word.startsWith("hafta") -> "hafta"
        word.startsWith("yil") -> "yil"
        word.startsWith("sene") -> "sene"
        else -> "ay"
    }

    private fun amountOf(word: String, andHalf: Boolean): Double? {
        val whole: Double? = word.toDoubleOrNull() ?: when {
            word == "yarim" -> 0.5
            word in oneWords -> oneWords.indexOf(word) + 1.0
            else -> tenWords.entries.firstOrNull { word.startsWith(it.key) }?.let { (ten, value) ->
                val one = word.removePrefix(ten).trim()
                value + if (one.isEmpty()) 0.0 else oneWords.indexOf(one) + 1.0
            }
        }
        return whole?.let { if (andHalf) it + 0.5 else it }
    }

    private fun nextDayOfMonth(today: LocalDate, day: Int): LocalDate {
        var month = if (day < today.dayOfMonth) today.plusMonths(1) else today
        while (month.lengthOfMonth() < day) month = month.plusMonths(1)
        return month.withDayOfMonth(day)
    }

    private fun dayInWeek(today: LocalDate, part: String, nextWeek: Boolean): LocalDate {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return when (part) {
            "sonu" -> when {
                nextWeek -> monday.plusDays(12)
                today.dayOfWeek == DayOfWeek.SUNDAY -> today
                else -> monday.plusDays(5)
            }
            else -> {
                val date = monday.plusDays(if (part == "basi") 0 else 2)
                if (nextWeek || date.isBefore(today)) date.plusDays(7) else date
            }
        }
    }
}
