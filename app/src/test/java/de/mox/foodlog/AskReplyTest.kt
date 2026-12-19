package de.mox.foodlog

import de.mox.foodlog.data.llm.OpenRouterClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskReplyTest {
    private val client = OpenRouterClient()
    private fun parse(s: String) = client.parseAskReply(Json.parseToJsonElement(s).jsonObject)

    @Test fun cutOffAtTheLengthLimitIsFlagged() {
        val r = parse("""{"choices":[{"finish_reason":"length","message":{"content":" Gesundheit: 72/100. "}}]}""")!!
        assertEquals("Gesundheit: 72/100.", r.text)
        assertTrue(r.truncated)
    }

    @Test fun normalAnswerIsNotFlaggedAndEmptyOnesAreNull() {
        assertFalse(parse("""{"choices":[{"finish_reason":"stop","message":{"content":"Alles gut."}}]}""")!!.truncated)
        assertNull(parse("""{"choices":[{"finish_reason":"length","message":{"content":"  "}}]}"""))
    }
}
