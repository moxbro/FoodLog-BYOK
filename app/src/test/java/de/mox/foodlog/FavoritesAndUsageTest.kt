package de.mox.foodlog

import de.mox.foodlog.data.llm.TokenUsage
import de.mox.foodlog.data.llm.plusUsage
import de.mox.foodlog.data.sync.FrequentPayload
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesAndUsageTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun usageOfTheSameModelIsSummedAndOtherModelsAreListed() {
        val a = TokenUsage("m1", 100, 20)
        val sum = listOf(a).plusUsage(TokenUsage("m1", 50, 5))
        assertEquals(listOf(TokenUsage("m1", 150, 25)), sum)
        assertEquals(175, sum.single().total)
        val two = sum.plusUsage(TokenUsage("m2", 1, 2))
        assertEquals(listOf("m1", "m2"), two.map { it.model })
    }

    @Test fun webFavoritesDecodeAndOlderPayloadsStillWork() {
        val web = """{"v":1,"templates":[],"dishes":[],"removed":{"f:old":5},"favorites":[
            {"key":"skyr","name":"Skyr","updatedAt":42,"items":[{"name":"Skyr","grams":300,"kcal":200,"carbs":12,"protein":34,"fat":0,"fiber":0}]},
            {"key":"mix","name":"Mix","updatedAt":43,"items":[{"name":"A","grams":null,"kcal":1,"carbs":0,"protein":0,"fat":0,"fiber":0}]}]}"""
        val p = json.decodeFromString<FrequentPayload>(web)
        assertEquals(2, p.favorites.size)
        assertEquals(300.0, p.favorites[0].items[0].grams!!, 0.0)
        assertEquals(null, p.favorites[1].items[0].grams)
        assertEquals(5L, p.removed["f:old"])
        // a payload written before favorites existed has none
        val old = json.decodeFromString<FrequentPayload>("""{"v":1,"templates":[],"dishes":[],"removed":{}}""")
        assertTrue(old.favorites.isEmpty())
        // and the encoded form carries the favorites array for the web page
        assertTrue(json.encodeToString(p).contains("\"favorites\":["))
    }
}
