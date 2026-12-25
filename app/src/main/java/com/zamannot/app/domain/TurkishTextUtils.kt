package com.zamannot.app.domain

import java.util.Locale

object TurkishTextUtils {
    val TR_LOCALE: Locale = Locale("tr", "TR")

    private val UNREAD_BADGE_REGEX = Regex(
        """\s*\(\s*\d+\s*(?:yeni\s*)?(?:mesaj|message|messages|okunmamış|unread)\s*\)\s*$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val TURKISH_SUFFIXES = listOf(
        "cılar", "ciler", "cular", "cüler",
        "çılar", "çiler", "çular", "çüler",
        "ları", "leri",
        "lar", "ler",
        "lık", "lik", "luk", "lük",
        "cılık", "cilik", "culuk", "cülük",
        "çı", "çi", "çu", "çü",
        "cı", "ci", "cu", "cü",
        "nın", "nin", "nun", "nün",
        "ın", "in", "un", "ün",
        "dan", "den", "tan", "ten",
        "da", "de", "ta", "te",
        "ya", "ye", "yı", "yi",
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
                    tTok == kwTok || tStem == kwStem || (kwStem.length >= 5 && tTok.startsWith(kwStem))
                }
            }
        }

        val textTokens = tokenizeFolded(text)
        val kwStem = stemTurkishWord(foldedKeyword)

        return textTokens.any { token ->
            if (token == foldedKeyword) return@any true
            val tokenStem = stemTurkishWord(token)
            if (tokenStem == kwStem && kwStem.length >= 3) return@any true
            if (kwStem.length >= 5 && (token.startsWith(kwStem) || foldedKeyword.startsWith(tokenStem) && tokenStem.length >= 5)) {
                return@any true
            }
            false
        }
    }
}
