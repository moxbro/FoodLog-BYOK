package de.mox.foodlog.data.food

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A nutrient table bundled with the app (values per 100 g), searched offline: BLS 4.0 (Max Rubner-Institut, CC BY 4.0)
 * the Swiss Nutrient Database (BLV, free with source credit) Columns: code, name, other names, kcal, protein, carbs, fat[, fibre].
 */
class LocalFoods(val source: String, private val rank: Int, private val load: () -> List<Entry>) {
    /** [english] shows the second name column (BLS has the English name there) instead of the first. */
    constructor(context: Context, source: String, rank: Int, asset: String, english: Boolean = false) :
        this(source, rank, {
            val entries = parse(context.assets.open(asset).bufferedReader().readLines())
            if (english) entries.map(::englishFirst) else entries
        })

    class Entry(val code: String, val name: String, val other: String, val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fiber: Double) {
        internal val tokens: List<String> = Relevance.tokens("$name $other")
    }

    private val all: List<Entry> by lazy(load)

    suspend fun search(query: String, limit: Int = 8): List<Scored> = withContext(Dispatchers.Default) { rank(all, query, limit) }

    private fun rank(entries: List<Entry>, query: String, limit: Int): List<Scored> {
        val qs = Relevance.words(query)
        if (qs.isEmpty()) return emptyList()
        var scored = entries.map { it to Relevance.score(qs, it.tokens, it.name.length, needAll = true) }.filter { it.second > 0 }
        if (scored.size < 3) scored = entries.map { it to Relevance.score(qs, it.tokens, it.name.length, needAll = false) }.filter { it.second > 0 }
        return scored.sortedByDescending { it.second }.take(limit).map { (e, s) -> Scored(toProduct(e), s, rank) }
    }

    private fun toProduct(e: Entry) = FoodProduct(
        barcode = e.code, name = e.name, brand = null, kcal = e.kcal, carbs = e.carbs, protein = e.protein, fat = e.fat, fiber = e.fiber,
        servingGrams = Portions.forName(e.name), source = source,
    )

    companion object {
        internal fun englishFirst(e: Entry) =
            if (e.other.isBlank()) e else Entry(e.code, e.other, e.name, e.kcal, e.protein, e.carbs, e.fat, e.fiber)

        fun parse(lines: List<String>): List<Entry> = lines.mapNotNull { l ->
            val p = l.split('\t')
            if (p.size < 7) return@mapNotNull null
            runCatching { Entry(p[0], p[1], p[2], p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[6].toDouble(), p.getOrNull(7)?.toDoubleOrNull() ?: 0.0) }.getOrNull()
        }

        /** For tests: the same ranking on a given list. */
        internal fun rankOf(entries: List<Entry>, query: String, limit: Int = 8): List<Entry> {
            val qs = Relevance.words(query)
            return entries.map { it to Relevance.score(qs, it.tokens, it.name.length, true) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
        }
    }
}
