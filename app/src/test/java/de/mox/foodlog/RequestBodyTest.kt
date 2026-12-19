package de.mox.foodlog

import de.mox.foodlog.data.llm.AnalysisRequest
import de.mox.foodlog.data.llm.OpenRouterClient
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestBodyTest {
    private fun userContent(images: Int) = OpenRouterClient.buildRequestBody(
        modelId = "m",
        structuredOutput = false,
        analysis = AnalysisRequest(
            text = "Pizza", images = List(images) { byteArrayOf(1, 2, 3) },
            language = "German", mealLabel = "lunch",
        ),
    )["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray

    @Test
    fun everyPhotoBecomesAnImagePart() {
        val parts = userContent(3)
        assertEquals(1, parts.count { it.jsonObject["type"]!!.jsonPrimitive.content == "text" })
        assertEquals(3, parts.count { it.jsonObject["type"]!!.jsonPrimitive.content == "image_url" })
    }

    @Test
    fun textOnlyHasNoImageParts() {
        assertEquals(1, userContent(0).size)
    }
}
