package de.mox.foodlog.data.sync

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.DraftItem
import de.mox.foodlog.data.repo.EntryDraft
import de.mox.foodlog.data.db.EntryWithItems
import kotlinx.serialization.Serializable

/** The plaintext that gets encrypted into a cloud document. Field names are shared with the web page. */
@Serializable
data class EntryPayload(
    val v: Int = 1,
    val timestamp: Long,
    val meal: String,
    val title: String,
    val items: List<ItemPayload>,
)

@Serializable
data class ItemPayload(
    val name: String,
    val grams: Double? = null,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
)

@Serializable
data class SettingsPayload(
    val v: Int = 1,
    val kcal: Int,
    val carbs: Int,
    val protein: Int,
    val fat: Int,
    val fiber: Int,
    val order: List<String>,
    /** Selected OpenRouter model id, shared so the web page uses the same model as the phone. */
    val model: String? = null,
    /** Model for meals with photos; null or blank = same as [model]. */
    val photoModel: String? = null,
)

fun EntryWithItems.toPayload() = EntryPayload(
    timestamp = entry.timestamp,
    meal = entry.meal.name,
    title = entry.description,
    items = items.map { ItemPayload(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) },
)

fun EntryPayload.toDraft() = EntryDraft(
    timestamp = timestamp,
    meal = runCatching { Meal.valueOf(meal) }.getOrDefault(Meal.SNACK),
    title = title,
    photoPath = null,
    items = items.map { DraftItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) },
)

/** Frequent foods and saved dishes, synced as one encrypted document. Keys are "t:<name key>" / "d:<name key>". */
@Serializable
data class FrequentPayload(
    val v: Int = 1,
    val templates: List<TemplatePayload> = emptyList(),
    val dishes: List<DishPayload> = emptyList(),
    /** Key -> time it was removed; a food used after that time counts as new again. */
    val removed: Map<String, Long> = emptyMap(),
    /** Starred foods; removals use the key "f:<name key>" in [removed]. */
    val favorites: List<FavoritePayload> = emptyList(),
)

@Serializable
data class FavoritePayload(
    val key: String,
    val name: String,
    val items: List<ItemPayload>,
    val updatedAt: Long,
)

@Serializable
data class TemplatePayload(
    val key: String,
    val name: String,
    val grams: Double? = null,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
    val useCount: Int,
    val lastUsed: Long,
    val minuteSum: Int,
)

@Serializable
data class DishPayload(
    val key: String,
    val name: String,
    val items: List<ItemPayload>,
    val kcal: Double,
    val useCount: Int,
    val lastUsed: Long,
    val minuteSum: Int,
)
