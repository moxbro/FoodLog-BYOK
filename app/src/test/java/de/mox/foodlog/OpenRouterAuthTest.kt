package de.mox.foodlog

import de.mox.foodlog.data.llm.DEFAULT_MODEL_ID
import de.mox.foodlog.data.llm.OpenRouterAuth
import de.mox.foodlog.data.settings.AppSettings
import com.sun.net.httpserver.HttpServer
import de.mox.foodlog.data.llm.OpenRouterClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterAuthTest {
    @Test
    fun challengeMatchesTheRfcExample() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", OpenRouterAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun authUrlCarriesCallbackChallengeAndState() {
        val url = OpenRouterAuth.authUrl("verifier", "abc")
        assertTrue(url.startsWith("https://openrouter.ai/auth?callback_url=https%3A%2F%2F"))
        assertTrue("connect.html&code_challenge=" in url)
        assertTrue(OpenRouterAuth.newState("byok").matches(Regex("byok\\.[A-Za-z0-9_-]{43}")))
        assertTrue("&code_challenge_method=S256&state=abc" in url)
        assertTrue(OpenRouterAuth.randomToken().matches(Regex("[A-Za-z0-9_-]{43}")))
    }

    @Test
    fun keyIsReadFromTheReply() {
        assertEquals("k-1", OpenRouterAuth.parseKey("""{"key":"k-1","user_id":null}"""))
        assertNull(OpenRouterAuth.parseKey("""{"error":{}}"""))
        assertNull(OpenRouterAuth.parseKey("not json"))
    }

    @Test
    fun codeIsTradedForTheKey() {
        var sent = ""
        val server = HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/keys") { exchange ->
            sent = exchange.requestBody.readBytes().decodeToString()
            val reply = """{"key":"k-2"}""".toByteArray()
            exchange.sendResponseHeaders(200, reply.size.toLong())
            exchange.responseBody.use { it.write(reply) }
        }
        server.start()
        try {
            val key = runBlocking { OpenRouterClient().exchangeCode("c1", "v1", "http://127.0.0.1:${server.address.port}/keys") }
            assertEquals("k-2", key)
            assertEquals("""{"code":"c1","code_verifier":"v1","code_challenge_method":"S256"}""", sent)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun retiredModelFallsBackToTheDefault() {
        val settings = AppSettings(modelId = "google/gemini-2.5-flash", photoModelId = "google/gemini-2.5-flash")
        assertEquals(DEFAULT_MODEL_ID, settings.effectiveModel)
        assertEquals(DEFAULT_MODEL_ID, settings.effectivePhotoModel)
        assertEquals("a/b", AppSettings(modelId = "a/b").effectivePhotoModel)
    }
}
