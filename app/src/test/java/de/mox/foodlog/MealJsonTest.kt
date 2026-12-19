package de.mox.foodlog

import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.DraftItem
import de.mox.foodlog.util.MealJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MealJsonTest {
    private val items = listOf(
        DraftItem("Haferflocken", 50.0, 180.0, 30.0, 6.0, 3.0, 4.0),
        DraftItem("Milch", null, 130.0, 9.6, 6.6, 7.2, 0.0),
    )

    private fun ok(text: String) = (MealJson.decode(text) as MealJson.Parsed.Ok).meal
    private fun err(text: String) = (MealJson.decode(text) as MealJson.Parsed.Error).detail

    @Test fun exportAndImportRoundTrip() {
        val text = MealJson.encode("Müsli", Meal.BREAKFAST, items)
        val m = ok(text)
        assertEquals("Müsli", m.title)
        assertEquals(Meal.BREAKFAST, m.meal)
        assertEquals(items, m.items)
    }

    @Test fun wholeNumbersAreWrittenWithoutDecimals() {
        assertTrue(MealJson.encode("x", Meal.LUNCH, items).contains("\"kcal\": 180,"))
    }

    @Test fun chatAnswersWithFencesAndTextAreAccepted() {
        val m = ok("Hier ist dein Gericht:\n```json\n{\"foodlog\":1,\"title\":\"Apfel\",\"items\":[{\"name\":\"Apfel\",\"grams\":150,\"kcal\":78,\"carbs\":16,\"protein\":0.4,\"fat\":0.3,\"fiber\":3}]}\n```\nGuten Appetit!")
        assertEquals("Apfel", m.title)
        assertNull(m.meal)
        assertEquals(78.0, m.items.single().kcal, 0.0)
    }

    @Test fun numbersAsTextWithCommaAndMissingKcalAreTolerated() {
        val m = ok("""{"items":[{"name":"Reis","grams":"150","carbs":"30,5","protein":3,"fat":0}]}""")
        assertEquals(150.0, m.items.single().grams!!, 0.0)
        assertEquals(30.5 * 4 + 3 * 4, m.items.single().kcal, 0.001)
    }

    @Test fun unknownMealSlotIsIgnored() {
        assertNull(ok("""{"meal":"brunch","items":[{"name":"A","kcal":1}]}""").meal)
        assertEquals(Meal.DINNER, ok("""{"meal":"dinner","items":[{"name":"A","kcal":1}]}""").meal)
    }

    @Test fun invalidInputGivesAReason() {
        assertTrue(err("hallo").contains("JSON"))
        assertTrue(err("{ nope }").contains("JSON"))
        assertTrue(err("""{"items":[]}""").contains("empty"))
        assertTrue(err("""{"title":"x"}""").contains("items"))
        assertTrue(err("""{"items":[{"kcal":5}]}""").contains("name"))
        assertTrue(err("""{"items":[{"name":"A"}]}""").contains("kcal"))
        assertTrue(err("""{"items":[{"name":"A","kcal":"viel"}]}""").contains("number"))
        assertTrue(err("""{"items":[{"name":"A","kcal":-5}]}""").contains("negative"))
        assertTrue(err("""{"meals":[{"items":[]}]}""").contains("one meal"))
    }

    @Test fun skillHeaderIsStripped() {
        assertEquals("# Titel\nText", MealJson.stripFrontMatter("---\nname: x\n---\n\n# Titel\nText\n"))
        assertEquals("ohne", MealJson.stripFrontMatter("ohne"))
    }

    @Test fun dayExportListsAllMealsWithTotals() {
        val day = java.time.LocalDate.of(2026, 12, 14)
        val text = MealJson.encodeDay(
            day,
            listOf(
                MealJson.DayMeal("Müsli", Meal.BREAKFAST, 8 * 60 + 12, items),
                MealJson.DayMeal("Apfel", Meal.SNACK, 15 * 60, listOf(DraftItem("Apfel", 150.0, 78.0, 16.0, 0.4, 0.3, 3.0))),
            ),
        )
        val o = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        assertEquals("2026-12-14", (o["day"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(388.0, ((o["total"] as kotlinx.serialization.json.JsonObject)["kcal"] as kotlinx.serialization.json.JsonPrimitive).content.toDouble(), 0.01)
        val meals = o["meals"] as kotlinx.serialization.json.JsonArray
        assertEquals(2, meals.size)
        assertTrue(text.contains("\"time\": \"08:12\""))
        // the import takes one meal at a time and says so
        assertTrue((MealJson.decode(text) as MealJson.Parsed.Error).detail.contains("one meal"))
    }
}
