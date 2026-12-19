package de.mox.foodlog.data.repo

import de.mox.foodlog.data.db.FoodDish
import de.mox.foodlog.data.db.FoodFavorite
import de.mox.foodlog.data.db.FoodTemplate
import de.mox.foodlog.util.NameMatch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** One entry of the "frequently eaten" list: a single food or a saved dish of several items. */
sealed interface FrequentFood {
    val name: String
    val kcal: Double
    val useCount: Int
    val minuteSum: Int

    data class Single(val template: FoodTemplate) : FrequentFood {
        override val name get() = template.name
        override val kcal get() = template.kcal
        override val useCount get() = template.useCount
        override val minuteSum get() = template.minuteSum
    }

    data class Dish(val dish: FoodDish, val items: List<DraftItem>) : FrequentFood {
        override val name get() = dish.name
        override val kcal get() = dish.kcal
        override val useCount get() = dish.useCount
        override val minuteSum get() = dish.minuteSum
    }

    /** A starred food or dish with its own editable standard portion; not part of the frequency ranking, but listed by use. */
    data class Favorite(val favorite: FoodFavorite, val items: List<DraftItem>, val uses: Int = 0) : FrequentFood {
        override val name get() = favorite.name
        override val kcal get() = favorite.kcal
        /** How often the food of the same name was eaten (from the frequent lists); favorites are not ranked by it. */
        override val useCount get() = uses
        override val minuteSum get() = 0
    }
}

/** The list shown on the add page: favorites first, then the other frequent foods; each group most used first (ties keep their order). */
fun listOrder(favorites: List<FrequentFood.Favorite>, frequent: List<FrequentFood>, keyOf: (String) -> String): List<FrequentFood> {
    val starred = favorites.map { keyOf(it.name) }.toSet()
    return favorites.sortedByDescending { it.useCount } + frequent.filter { keyOf(it.name) !in starred }.sortedByDescending { it.useCount }
}

/** Orders frequent foods by how often they are eaten, favouring those usually eaten around the current time of day. */
object FrequentRanking {
    private const val DAY = 24 * 60
    private const val SPREAD_MIN = 120.0

    fun score(food: FrequentFood, nowMinute: Int): Double {
        val uses = food.useCount.coerceAtLeast(1)
        val usual = food.minuteSum / uses
        val gap = abs(usual - nowMinute).let { min(it, DAY - it) } / SPREAD_MIN
        val timeFit = 1.0 / (1.0 + gap * gap)
        return sqrt(uses.toDouble()) * (0.25 + 0.75 * timeFit)
    }

    /** Best [limit] foods for this time of day; a non-blank [query] keeps foods whose name contains it or is a close misspelling of it (exact hits first). */
    fun rank(all: List<FrequentFood>, nowMinute: Int, limit: Int, query: String = ""): List<FrequentFood> {
        val q = query.trim()
        if (q.isEmpty()) return all.sortedByDescending { score(it, nowMinute) }.take(limit)
        return all.mapNotNull { f -> NameMatch.penalty(f.name, q)?.let { f to it } }
            .sortedWith(compareBy({ it.second }, { -score(it.first, nowMinute) })).map { it.first }.take(limit)
    }
}

/** The editable items behind a list entry: one item for a single food, all items of a dish or favorite. */
fun FrequentFood.toDrafts(): List<DraftItem> = when (this) {
    is FrequentFood.Single -> listOf(template.let { DraftItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) })
    is FrequentFood.Dish -> items
    is FrequentFood.Favorite -> items
}
