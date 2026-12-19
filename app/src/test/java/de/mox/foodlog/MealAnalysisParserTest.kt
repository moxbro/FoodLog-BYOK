package de.mox.foodlog

import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.data.llm.MealAnalysisParser
import de.mox.foodlog.data.llm.ModelListParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MealAnalysisParserTest {
    @Test
    fun parsesPlainJson() {
        val result = MealAnalysisParser.parse(
            """{"title":"Frühstück","items":[{"name":"Haferflocken","grams":60,"kcal":220,"carbs_g":38,"protein_g":8,"fat_g":4,"fiber_g":6}],"notes":"geschätzt"}""",
        )
        assertEquals("Frühstück", result.title)
        assertEquals(1, result.items.size)
        assertEquals(220.0, result.items[0].kcal, 0.0)
        assertEquals(6.0, result.items[0].fiber, 0.0)
        assertEquals("geschätzt", result.notes)
    }

    @Test
    fun toleratesCodeFencesAndProse() {
        val reply = "Hier ist das Ergebnis:\n```json\n{\"title\":\"x\",\"items\":[{\"name\":\"Apfel\",\"kcal\":\"52\",\"carbs\":14}]}\n```\nGuten Appetit!"
        val result = MealAnalysisParser.parse(reply)
        assertEquals("Apfel", result.items.single().name)
        assertEquals(52.0, result.items.single().kcal, 0.0)
        assertEquals(14.0, result.items.single().carbs, 0.0)
        assertNull(result.items.single().grams)
    }

    @Test
    fun acceptsDecimalCommaStrings() {
        val result = MealAnalysisParser.parse("""{"items":[{"name":"Brot","kcal":"120,5","protein_g":"4,2"}]}""")
        assertEquals(120.5, result.items.single().kcal, 0.0)
        assertEquals(4.2, result.items.single().protein, 0.0)
    }

    @Test
    fun clampsNegativeValues() {
        val result = MealAnalysisParser.parse("""{"items":[{"name":"X","kcal":-5,"fat_g":-1}]}""")
        assertEquals(0.0, result.items.single().kcal, 0.0)
        assertEquals(0.0, result.items.single().fat, 0.0)
    }

    @Test
    fun rejectsReplyWithoutItems() {
        listOf("no json here", """{"title":"t","items":[]}""", """{"items":[{"kcal":3}]}""").forEach { reply ->
            try {
                MealAnalysisParser.parse(reply)
                fail("expected BadResponse for: $reply")
            } catch (expected: LlmException.BadResponse) {
                // ok
            }
        }
    }

    @Test
    fun roundTripsThroughJson() {
        val original = MealAnalysisParser.parse(
            """{"title":"T","items":[{"name":"A","grams":10,"kcal":1,"carbs_g":2,"protein_g":3,"fat_g":4,"fiber_g":5}]}""",
        )
        val again = MealAnalysisParser.parse(original.toJson())
        assertEquals(original, again)
    }

    @Test
    fun parsesModelList() {
        val body = """
            {"data":[
              {"id":"vendor/vision-a","name":"Vision A","pricing":{"prompt":"0.0000003","completion":"0.0000025"},
               "architecture":{"input_modalities":["text","image"]},"supported_parameters":["structured_outputs","temperature"]},
              {"id":"vendor/text-b","name":"Text B","pricing":{"prompt":"0","completion":"0"},
               "architecture":{"input_modalities":["text"]},"supported_parameters":["temperature"]}
            ]}
        """.trimIndent()
        val models = ModelListParser.parse(body)
        assertEquals(2, models.size)
        val vision = models.first { it.id == "vendor/vision-a" }
        assertTrue(vision.supportsImages)
        assertTrue(vision.supportsStructuredOutput)
        assertEquals(0.3, vision.promptPerMillion!!, 1e-9)
        val text = models.first { it.id == "vendor/text-b" }
        assertFalse(text.supportsImages)
        assertTrue(text.isFree)
    }
}
