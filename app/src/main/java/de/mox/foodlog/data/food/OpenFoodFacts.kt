package de.mox.foodlog.data.food

import de.mox.foodlog.data.llm.LlmException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A packaged product from Open Food Facts with its values per 100 g (or 100 ml). */
data class FoodProduct(
    val barcode: String,
    val name: String,
    val brand: String?,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
    /** Serving size in grams, when the database knows it. */
    val servingGrams: Double?,
    /** Where the entry comes from: "OFF" (Open Food Facts) or "BLS". */
    val source: String = "OFF",
    /** False for search hits that only have a name; the nutrients are then loaded when the product is picked. */
    val detailed: Boolean = true,
)

/**
 * Client for Open Food Facts (open database, strong coverage of German supermarket products).
 * Only the search words or the scanned barcode are sent; no account, no personal data.
 */
class OpenFoodFacts(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun search(query: String, limit: Int = 25): List<FoodProduct> {
        val locale = java.util.Locale.getDefault()
        // Open Food Facts tags countries by their English name, e.g. "en:united-kingdom".
        val country = locale.getDisplayCountry(java.util.Locale.ENGLISH).lowercase(java.util.Locale.ENGLISH).replace(' ', '-')
        val words = query.replace(Regex("[\":()\\[\\]{}^~*?!\\\\/]"), " ").trim()
        val url = "https://search.openfoodfacts.org/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", if (country.isEmpty()) words else "$words countries:\"en:$country\"")
            .addQueryParameter("langs", locale.language.ifEmpty { "en" })
            .addQueryParameter("page_size", limit.toString())
            .addQueryParameter("fields", FIELDS)
            .build()
        val root = get(url.toString())
        // The search index no longer carries nutrients: hits are names only, the values come with byBarcode().
        return (root["hits"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::parseHit) }
    }

    private val cache = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<FoodProduct>>()

    /** The product with its nutrients, or null when the database has no entry or no energy value for it. */
    suspend fun byBarcode(code: String): FoodProduct? {
        val digits = code.filter { it.isDigit() }
        cache[digits]?.let { return it.orElse(null) }
        val product = fetch(digits)
        cache[digits] = java.util.Optional.ofNullable(product)
        return product
    }

    private suspend fun fetch(code: String): FoodProduct? {
        val url = "https://world.openfoodfacts.org/api/v2/product/$code".toHttpUrl().newBuilder()
            .addQueryParameter("fields", FIELDS)
            .build()
        val product = get(url.toString())["product"] as? JsonObject ?: return null
        return parseProduct(product)
    }

    private suspend fun get(url: String): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "FoodLog/${de.mox.foodlog.BuildConfig.VERSION_NAME} (Android)").get().build()
        try {
            http.newCall(request).execute().use { response ->
                if (response.code == 404) return@use JsonObject(emptyMap())
                if (!response.isSuccessful) throw LlmException.FoodSource(response.code, "Open Food Facts HTTP ${response.code}")
                json.parseToJsonElement(response.body.string()).jsonObject
            }
        } catch (e: IOException) {
            throw LlmException.Network(e.message ?: "Network error")
        } catch (e: kotlinx.serialization.SerializationException) {
            throw LlmException.BadResponse("Invalid Open Food Facts reply")
        }
    }

    companion object {
        private const val FIELDS = "code,product_name,brands,quantity,serving_quantity,nutriments"

        internal fun parseHit(obj: JsonObject): FoodProduct? {
            val code = obj.text("code").orEmpty()
            val name = (obj.text("product_name") ?: obj.text("product_name_de"))?.trim().orEmpty()
            if (code.isEmpty() || name.isEmpty()) return null
            val brand = obj["brands"].let { b ->
                when (b) {
                    is JsonArray -> b.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
                    is JsonPrimitive -> b.contentOrNull?.split(',')?.firstOrNull()
                    else -> null
                }
            }?.trim()?.removePrefix("xx:")?.ifEmpty { null }
            return FoodProduct(code, name, brand, 0.0, 0.0, 0.0, 0.0, 0.0, null, detailed = false)
        }

        internal fun parseProduct(obj: JsonObject): FoodProduct? {
            val name = obj.text("product_name")?.trim().orEmpty()
            val nutriments = obj["nutriments"] as? JsonObject ?: return null
            if (name.isEmpty()) return null
            val kcal = nutriments.number("energy-kcal_100g")
                ?: nutriments.number("energy-kj_100g")?.let { it / 4.184 }
                ?: return null
            val brand = obj["brands"].let { b ->
                when (b) {
                    is JsonArray -> b.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
                    is JsonPrimitive -> b.contentOrNull?.split(',')?.firstOrNull()
                    else -> null
                }
            }?.trim()?.ifEmpty { null }
            return FoodProduct(
                barcode = obj.text("code").orEmpty(),
                name = name,
                brand = brand,
                kcal = kcal,
                carbs = nutriments.number("carbohydrates_100g") ?: 0.0,
                protein = nutriments.number("proteins_100g") ?: 0.0,
                fat = nutriments.number("fat_100g") ?: 0.0,
                fiber = nutriments.number("fiber_100g") ?: 0.0,
                servingGrams = obj.number("serving_quantity")?.takeIf { it > 0 },
            )
        }

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.number(key: String): Double? {
            val e: JsonElement = this[key] ?: return null
            return (e as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.replace(',', '.')?.toDoubleOrNull() }
        }
    }
}
