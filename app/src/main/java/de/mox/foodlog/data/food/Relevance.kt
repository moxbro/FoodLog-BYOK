package de.mox.foodlog.data.food

import java.text.Normalizer

/** One search hit with its relevance; [rank] breaks ties between sources (lower first). */
data class Scored(val product: FoodProduct, val score: Double, val rank: Int)

/** Word matching shared by all food sources, so hits from different databases can be sorted together. */
object Relevance {
    fun fold(s: String): String = Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    fun words(query: String): List<String> = fold(query).split(' ').filter { it.length >= 2 }

    /**
     * Whole word beats word start beats part of a compound ("Dönerfleisch"); a match in the first word of the name counts
     * extra and shorter names win. With [needAll] every query word has to match, otherwise 0 is returned.
     */
    fun score(words: List<String>, tokens: List<String>, nameLength: Int, needAll: Boolean): Double {
        if (words.isEmpty()) return 0.0
        var total = 0.0
        for (w in words) {
            var best = 0.0
            for ((i, t) in tokens.withIndex()) {
                val v = when {
                    t == w -> 3.0
                    w.length >= 4 && (t.startsWith(w) || (w.startsWith(t) && t.length >= 4)) -> 2.0
                    w.length >= 4 && t.contains(w) -> 1.5
                    else -> 0.0
                }
                best = maxOf(best, if (i == 0 && v > 0) v + 1 else v)
            }
            if (best == 0.0 && needAll) return 0.0
            total += best
        }
        return if (total > 0) total - 0.02 * nameLength else 0.0
    }

    fun tokens(text: String): List<String> = fold(text).split(' ').filter { it.isNotEmpty() }

    /** BLS and the Swiss database always come first (best match first, equal scores BLS before Swiss), then Open Food Facts; repeated names are dropped. */
    fun merge(hits: List<Scored>, limit: Int = 30): List<Scored> {
        val seen = HashSet<String>()
        return hits.sortedWith(compareBy<Scored> { it.product.source == "OFF" }.thenByDescending { it.score }.thenBy { it.rank })
            .filter { seen.add(it.product.source + "|" + fold(it.product.name) + "|" + it.product.brand.orEmpty() + "|" + it.product.kcal.toInt()) }
            .take(limit)
    }
}
