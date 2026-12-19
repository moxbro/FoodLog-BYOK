package de.mox.foodlog.util

import java.text.Normalizer

/**
 * Typo-tolerant name search for the frequent/favourite lists. Every word of the query must be found in the name,
 * either as plain text (umlauts and accents folded) or, for words of 5+ letters, as a close misspelling of one
 * name word ("dounout" finds "Donut"). Must stay in sync with `nameMatch` in web/public/app.js.
 */
object NameMatch {
    fun fold(s: String): String =
        Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Allowed edits for a query word: none below 5 letters, 1 for 5-6, 2 from 7. */
    private fun tolerance(len: Int) = if (len >= 7) 2 else if (len >= 5) 1 else 0

    /** Edit distance with swapped neighbours counted as one edit (optimal string alignment). */
    fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    /** 0 for an exact hit, the number of edits for a misspelling, null when the name does not match. */
    fun penalty(name: String, query: String): Int? {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return 0
        val n = fold(name)
        val tokens = n.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        var total = 0
        for (w in words) {
            if (n.contains(w)) continue
            val tol = tolerance(w.length)
            if (tol == 0) return null
            val best = tokens.minOfOrNull { t -> minOf(distance(w, t), distance(w, t.take(w.length))) } ?: return null
            if (best > tol) return null
            total += best
        }
        return total
    }
}
