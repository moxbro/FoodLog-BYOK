package de.mox.foodlog.data.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

data class AnalyzedItem(
    val name: String,
    val grams: Double?,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
)

data class MealAnalysis(
    val title: String,
    val items: List<AnalyzedItem>,
    val notes: String?,
    /** Set only when the token usage option is on. */
    val usage: TokenUsage? = null,
) {
    fun toJson(): String = buildJsonObject {
        put("title", title)
        put(
            "items",
            buildJsonArray {
                items.forEach { item ->
                    add(
                        buildJsonObject {
                            put("name", item.name)
                            item.grams?.let { put("grams", it) }
                            put("kcal", item.kcal)
                            put("carbs_g", item.carbs)
                            put("protein_g", item.protein)
                            put("fat_g", item.fat)
                            put("fiber_g", item.fiber)
                        },
                    )
                }
            },
        )
        notes?.let { put("notes", it) }
    }.toString()
}

object MealAnalysisParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Extracts the first JSON object from a model reply (tolerates code fences and surrounding prose). */
    fun parse(content: String): MealAnalysis {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) throw LlmException.BadResponse("No JSON object in reply")
        val root = try {
            json.parseToJsonElement(content.substring(start, end + 1)).jsonObject
        } catch (e: Exception) {
            throw LlmException.BadResponse("Reply is not valid JSON")
        }
        val itemsJson = (root["items"] as? JsonArray) ?: throw LlmException.BadResponse("Reply has no items")
        val items = itemsJson.mapNotNull { (it as? JsonObject)?.toItem() }
        if (items.isEmpty()) throw LlmException.BadResponse("Reply contains no food items")
        return MealAnalysis(
            title = root.string("title").orEmpty().trim(),
            items = items,
            notes = root.string("notes")?.trim()?.ifBlank { null },
        )
    }

    private fun JsonObject.toItem(): AnalyzedItem? {
        val name = string("name")?.trim().orEmpty()
        if (name.isEmpty()) return null
        return AnalyzedItem(
            name = name,
            grams = number("grams", "amount_g", "weight_g")?.let { it.coerceAtLeast(0.0) },
            kcal = number("kcal", "calories", "energy_kcal")?.coerceAtLeast(0.0) ?: 0.0,
            carbs = number("carbs_g", "carbs", "carbohydrates", "carbohydrates_g")?.coerceAtLeast(0.0) ?: 0.0,
            protein = number("protein_g", "protein")?.coerceAtLeast(0.0) ?: 0.0,
            fat = number("fat_g", "fat")?.coerceAtLeast(0.0) ?: 0.0,
            fiber = number("fiber_g", "fiber", "fibre_g", "dietary_fiber_g")?.coerceAtLeast(0.0) ?: 0.0,
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content

    private fun JsonObject.number(vararg keys: String): Double? = keys.firstNotNullOfOrNull { key ->
        val element: JsonElement = this[key] ?: return@firstNotNullOfOrNull null
        (element as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.replace(',', '.').toDoubleOrNull() }
    }
}

sealed class LlmException(message: String) : Exception(message) {
    class MissingKey : LlmException("No API key set")
    class NoVision : LlmException("Model cannot read images")
    class Unauthorized(detail: String) : LlmException(detail)
    class NoCredits(detail: String) : LlmException(detail)
    class RateLimited(detail: String) : LlmException(detail)
    class Network(detail: String) : LlmException(detail)
    class Server(val code: Int, detail: String) : LlmException(detail)
    class BadResponse(detail: String) : LlmException(detail)
    /** The food database (not the AI) answered with an error. */
    class FoodSource(val code: Int, detail: String) : LlmException(detail)
}
