package com.novaai.assistant.automation

import com.novaai.assistant.core.ScreenNodeInfo
import kotlin.math.abs
import kotlin.math.min

sealed class MatchOutcome {
    data class Exact(val node: ScreenNodeInfo, val score: Double, val reason: String) : MatchOutcome()
    data class Ambiguous(val candidates: List<ScreenNodeInfo>) : MatchOutcome()
    data object NotFound : MatchOutcome()
}

/**
 * Universal zero-hardcoding voice target matcher across any Android app.
 * Matching pipeline:
 * 1. Exact normalized match
 * 2. Role-stripped match (removes button/tab/icon/बटन suffixes)
 * 3. Word-boundary contains match
 * 4. Space-collapsed match
 * 5. Cross-script Hindi Devanagari <-> Latin consonant-skeleton matching (1-edit tolerance for len >= 4)
 * 6. Bounded Damerau-Levenshtein similarity with strict tie rejection
 */
object CrossScriptMatcher {
    private val ROLE_SUFFIXES = setOf(
        "button", "btn", "tab", "icon", "link", "option", "menu", "switch", "toggle",
        "बटन", "टैब", "आइकन", "मेनू", "ऑप्शन", "वाला"
    )

    private val DEVANAGARI_TO_LATIN = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        'क़' to "q", 'ख़' to "kh", 'ग़' to "gh", 'ज़' to "z", 'ड़' to "r", 'ढ़' to "rh", 'फ़' to "f",
        'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ं' to "n", 'ँ' to "n", '्' to ""
    )

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')

    fun match(query: String, nodes: List<ScreenNodeInfo>): MatchOutcome {
        val normQuery = normalize(query)
        val strippedQuery = stripRoleWords(normQuery)
        if (strippedQuery.isEmpty() || nodes.isEmpty()) return MatchOutcome.NotFound

        val scored = nodes.mapNotNull { node ->
            val normLabel = normalize(node.label)
            if (normLabel.isEmpty()) return@mapNotNull null
            val strippedLabel = stripRoleWords(normLabel)
            val scoreAndReason = scorePair(strippedQuery, strippedLabel, normQuery, normLabel)
            if (scoreAndReason.first > 0.0) {
                Triple(node, scoreAndReason.first, scoreAndReason.second)
            } else null
        }.sortedWith(
            compareByDescending<Triple<ScreenNodeInfo, Double, String>> { it.second }
                .thenByDescending { it.first.clickable }
                .thenBy { it.first.number }
        )

        if (scored.isEmpty()) return MatchOutcome.NotFound

        val top = scored.first()
        if (top.second < 0.62) return MatchOutcome.NotFound

        // Strict tie rejection: if runner-up is practically tied, prompt numbered labels!
        val tied = scored.filter { abs(it.second - top.second) <= 0.03 }
        if (tied.size > 1 && top.second < 0.99) {
            return MatchOutcome.Ambiguous(tied.map { it.first })
        }
        if (tied.size > 1 && tied.all { normalize(it.first.label) == normalize(top.first.label) }) {
            return MatchOutcome.Ambiguous(tied.map { it.first })
        }

        return MatchOutcome.Exact(top.first, top.second, top.third)
    }

    private fun scorePair(
        sq: String,
        sl: String,
        rawQ: String,
        rawL: String
    ): Pair<Double, String> {
        if (rawQ == rawL && rawQ.isNotEmpty()) return 1.0 to "exact"
        if (sq == sl && sq.isNotEmpty()) return 0.98 to "role-stripped"

        val qCollapsed = sq.replace(" ", "")
        val lCollapsed = sl.replace(" ", "")
        if (qCollapsed == lCollapsed && qCollapsed.isNotEmpty()) return 0.96 to "space-collapsed"

        val qLatin = transliterate(sq)
        val lLatin = transliterate(sl)
        if (qLatin == lLatin && qLatin.isNotEmpty()) return 0.94 to "cross-script"

        if (sl.split(" ").contains(sq) || rawL.split(" ").contains(sq)) {
            return 0.88 to "word-boundary"
        }

        val qSkel = consonantSkeleton(qLatin)
        val lSkel = consonantSkeleton(lLatin)
        if (qSkel.isNotEmpty() && lSkel.isNotEmpty()) {
            if (qSkel == lSkel) return 0.86 to "skeleton-exact"
            if (qSkel.length >= 4 && lSkel.length >= 4 && qSkel.first() == lSkel.first()) {
                val dist = damerauLevenshtein(qSkel, lSkel)
                if (dist <= 1) return 0.78 to "skeleton-fuzzy"
            }
        }

        if (lCollapsed.contains(qCollapsed) && qCollapsed.length >= 3) {
            return 0.76 to "contains"
        }

        val sim = similarity(qLatin.replace(" ", ""), lLatin.replace(" ", ""))
        if (sim >= 0.72) return (sim * 0.85) to "damerau"

        return 0.0 to "none"
    }

    fun normalize(input: String): String {
        return input.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s\u0900-\u097F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun stripRoleWords(input: String): String {
        val parts = input.split(" ").filter { it.isNotBlank() && it !in ROLE_SUFFIXES }
        return if (parts.isEmpty()) input else parts.joinToString(" ")
    }

    fun transliterate(input: String): String {
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            val mapped = DEVANAGARI_TO_LATIN[ch]
            if (mapped != null) sb.append(mapped) else sb.append(ch)
        }
        return sb.toString()
            .replace("ph", "f")
            .replace("w", "v")
            .replace("z", "j")
            .replace("ee", "i")
            .replace("oo", "u")
    }

    fun consonantSkeleton(input: String): String {
        val clean = input.replace(" ", "")
        if (clean.isEmpty()) return ""
        val sb = StringBuilder()
        var prev = '\u0000'
        for ((index, ch) in clean.withIndex()) {
            val keep = ch.isLetterOrDigit() && (index == 0 || ch !in VOWELS)
            if (keep && ch != prev) {
                sb.append(ch)
                prev = ch
            }
        }
        return sb.toString()
    }

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val maxLen = maxOf(a.length, b.length)
        return 1.0 - (damerauLevenshtein(a, b).toDouble() / maxLen.toDouble())
    }

    fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }
}
