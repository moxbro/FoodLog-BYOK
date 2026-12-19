package de.mox.foodlog.util

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.DraftItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Text format to move one meal between FoodLog and other tools (clipboard, AI chat). Must stay in sync with `mealToJson` /
 * `mealFromJson` in web/public/app.js and with tools/ki-skill/foodlog-gericht.md.
 *
 * ```
 * { "foodlog": 1, "title": "…", "meal": "BREAKFAST", "items": [ { "name": "…", "grams": 50, "kcal": 180, "carbs": 30, "protein": 6, "fat": 3, "fiber": 4 } ] }
 * ```
 */
object MealJson {
    data class Imported(val title: String, val meal: Meal?, val items: List<DraftItem>)

    sealed interface Parsed {
        data class Ok(val meal: Imported) : Parsed
        /** [detail] is a short technical reason (shown as is). */
        data class Error(val detail: String) : Parsed
    }

    private class Bad(val detail: String) : Exception(detail)

    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    private fun number(v: Double): JsonPrimitive {
        val r = Math.round(v * 10) / 10.0
        return if (r == Math.rint(r) && Math.abs(r) < 1e15) JsonPrimitive(r.toLong()) else JsonPrimitive(r)
    }

    fun encode(title: String, meal: Meal, items: List<DraftItem>): String =
        pretty.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("foodlog", 1)
                put("title", title.trim())
                put("meal", meal.name)
                put(
                    "items",
                    buildJsonArray {
                        items.forEach { i ->
                            add(
                                buildJsonObject {
                                    put("name", i.name.trim())
                                    i.grams?.takeIf { it > 0 }?.let { put("grams", number(it)) }
                                    put("kcal", number(i.kcal)); put("carbs", number(i.carbs)); put("protein", number(i.protein))
                                    put("fat", number(i.fat)); put("fiber", number(i.fiber))
                                },
                            )
                        }
                    },
                )
            },
        )

    /** One logged meal of a day for [encodeDay]. */
    data class DayMeal(val title: String, val meal: Meal, val minuteOfDay: Int, val items: List<DraftItem>)

    /** All meals of one day as text to copy, e.g. into an AI chat; it is for reading, the import takes one meal at a time. */
    fun encodeDay(date: java.time.LocalDate, meals: List<DayMeal>): String {
        fun sum(f: (DraftItem) -> Double) = meals.sumOf { m -> m.items.sumOf(f) }
        return pretty.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("foodlog", 1)
                put("day", date.toString())
                put(
                    "total",
                    buildJsonObject {
                        put("kcal", number(sum { it.kcal })); put("carbs", number(sum { it.carbs })); put("protein", number(sum { it.protein }))
                        put("fat", number(sum { it.fat })); put("fiber", number(sum { it.fiber }))
                    },
                )
                put(
                    "meals",
                    buildJsonArray {
                        meals.forEach { m ->
                            add(
                                buildJsonObject {
                                    put("title", m.title.trim())
                                    put("meal", m.meal.name)
                                    put("time", "%02d:%02d".format(m.minuteOfDay / 60, m.minuteOfDay % 60))
                                    put(
                                        "items",
                                        buildJsonArray {
                                            m.items.forEach { i ->
                                                add(
                                                    buildJsonObject {
                                                        put("name", i.name.trim())
                                                        i.grams?.takeIf { it > 0 }?.let { put("grams", number(it)) }
                                                        put("kcal", number(i.kcal)); put("carbs", number(i.carbs)); put("protein", number(i.protein))
                                                        put("fat", number(i.fat)); put("fiber", number(i.fiber))
                                                    },
                                                )
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            },
        )
    }

    /** Reads one meal out of pasted text; code fences and text around the JSON object (as chat answers have) are ignored. */
    fun decode(text: String): Parsed {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return Parsed.Error("no JSON object found")
        val root = try { Json.parseToJsonElement(text.substring(start, end + 1)) } catch (e: Exception) { return Parsed.Error("not valid JSON") }
        if (root !is JsonObject) return Parsed.Error("not a JSON object")
        if (root["meals"] is JsonArray) return Parsed.Error("several meals: paste one meal at a time")
        val rawItems = root["items"] as? JsonArray ?: return Parsed.Error("\"items\" list is missing")
        if (rawItems.isEmpty()) return Parsed.Error("\"items\" is empty")
        val items = ArrayList<DraftItem>()
        try {
            rawItems.forEachIndexed { idx, el ->
                val o = el as? JsonObject ?: throw Bad("item ${idx + 1} is not an object")
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
                if (name.isEmpty()) throw Bad("item ${idx + 1}: name is missing")
                fun num(key: String): Double? = when (val v = o[key]) {
                    null, is JsonNull -> null
                    is JsonPrimitive -> v.content.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw Bad("$name: \"$key\" is not a number")
                    else -> throw Bad("$name: \"$key\" is not a number")
                }
                val carbs = num("carbs") ?: 0.0
                val protein = num("protein") ?: 0.0
                val fat = num("fat") ?: 0.0
                val fiber = num("fiber") ?: 0.0
                val kcal = num("kcal")
                    ?: if (o["carbs"] != null || o["protein"] != null || o["fat"] != null) carbs * 4 + protein * 4 + fat * 9
                    else throw Bad("$name: \"kcal\" is missing")
                val grams = num("grams")?.takeIf { it > 0 }
                if (listOf(kcal, carbs, protein, fat, fiber).any { it < 0 }) throw Bad("$name: negative value")
                items += DraftItem(name, grams, kcal, carbs, protein, fat, fiber)
            }
        } catch (b: Bad) {
            return Parsed.Error(b.detail)
        }
        val title = (root["title"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim().orEmpty()
        val meal = (root["meal"] as? JsonPrimitive)?.content?.trim()?.uppercase()?.let { m -> Meal.entries.firstOrNull { it.name == m } }
        return Parsed.Ok(Imported(title, meal, items))
    }

    /** The AI instructions (tools/ki-skill/foodlog-gericht.md, bundled as an asset) without the skill header. */
    fun stripFrontMatter(md: String): String {
        val t = md.trimStart()
        if (!t.startsWith("---")) return md.trim()
        val close = t.indexOf("\n---", 3)
        return if (close < 0) md.trim() else t.substring(close + 4).trim()
    }
}
