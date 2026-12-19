package de.mox.foodlog.data.llm

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Tokens one meal analysis used, and the model that answered. Only recorded while the usage option is on. */
@Serializable
data class TokenUsage(val model: String, val promptTokens: Int, val completionTokens: Int) {
    val total: Int get() = promptTokens + completionTokens
}

/** Adds [usage] to the list; the same model is summed, another model is listed separately. */
fun List<TokenUsage>.plusUsage(usage: TokenUsage): List<TokenUsage> {
    val same = firstOrNull { it.model == usage.model } ?: return this + usage
    return map { if (it === same) it.copy(promptTokens = it.promptTokens + usage.promptTokens, completionTokens = it.completionTokens + usage.completionTokens) else it }
}

/**
 * Token usage per saved meal (by its sync uuid). A plain cache on this device: it is not synced or backed up,
 * and losing it is fine. Turning the option off deletes it.
 */
class UsageStore(context: Context) {
    private val prefs = context.getSharedPreferences("token_usage", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun get(uuid: String): List<TokenUsage> =
        prefs.getString(uuid, null)?.let { runCatching { json.decodeFromString<List<TokenUsage>>(it) }.getOrNull() }.orEmpty()

    fun put(uuid: String, usage: List<TokenUsage>) {
        if (usage.isEmpty()) remove(uuid) else prefs.edit().putString(uuid, json.encodeToString(usage)).apply()
    }

    fun remove(uuid: String) { prefs.edit().remove(uuid).apply() }

    fun clear() { prefs.edit().clear().apply() }
}
