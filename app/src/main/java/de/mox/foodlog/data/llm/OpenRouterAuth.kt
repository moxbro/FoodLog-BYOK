package de.mox.foodlog.data.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * "Connect with OpenRouter": OAuth with PKCE (https://openrouter.ai/docs/guides/overview/auth/oauth). The browser ends up on
 * a small web page that hands the one-time code back to the app; the code is useless without the verifier kept here.
 */
object OpenRouterAuth {
    private const val CALLBACK = "https://moxbro.github.io/FoodLog-BYOK/connect.html"
    const val KEYS_URL = "https://openrouter.ai/api/v1/auth/keys"

    /** A random URL-safe token, used for the verifier and the state. */
    fun randomToken(): String = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })

    fun challenge(verifier: String): String =
        encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    /**
     * [app] ("byok" or "private") leads the state, which tells the callback page which of the two builds to return to.
     * It cannot go into the callback address: OpenRouter drops the query of that address.
     */
    fun newState(app: String): String = "$app.${randomToken()}"

    fun authUrl(verifier: String, state: String): String =
        "https://openrouter.ai/auth?callback_url=" + URLEncoder.encode(CALLBACK, "UTF-8") +
            "&code_challenge=" + challenge(verifier) + "&code_challenge_method=S256&state=" + state + "&key_label=FoodLog"

    fun exchangeBody(code: String, verifier: String): String = buildJsonObject {
        put("code", code)
        put("code_verifier", verifier)
        put("code_challenge_method", "S256")
    }.toString()

    fun parseKey(body: String): String? = runCatching {
        Json.parseToJsonElement(body).jsonObject["key"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
