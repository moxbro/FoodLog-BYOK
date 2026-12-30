package de.mox.foodlog.data.llm

import de.mox.foodlog.BuildConfig

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class AnalysisRequest(
    val text: String,
    val images: List<ByteArray> = emptyList(),
    val language: String,
    val mealLabel: String,
    val previous: MealAnalysis? = null,
    val correction: String? = null,
    /** A correction is sent without the photo again; the previous answer already holds its analysis. */
    val photoOmitted: Boolean = false,
)

/** What the running request is doing right now; [fraction] is the progress inside that step (only the upload knows it). */
enum class AnalysisStep { PREPARING, UPLOADING, WAITING, RECEIVING, PARSING }

data class AnalysisProgress(val step: AnalysisStep, val fraction: Float = 0f)

data class KeyInfo(val label: String?, val usage: Double?, val limit: Double?, val isFreeTier: Boolean?)

class OpenRouterClient(
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun listModelsRaw(baseUrl: String): String {
        val request = Request.Builder().url("$baseUrl/models").get().build()
        return execute(request)
    }

    /** Trades the one-time code of the OpenRouter sign-in for an API key. */
    suspend fun exchangeCode(code: String, verifier: String, url: String = OpenRouterAuth.KEYS_URL): String {
        val request = Request.Builder().url(url)
            .post(OpenRouterAuth.exchangeBody(code, verifier).toRequestBody(JSON_MEDIA)).build()
        return OpenRouterAuth.parseKey(execute(request)) ?: throw LlmException.BadResponse("Reply has no key")
    }

    suspend fun checkKey(baseUrl: String, apiKey: String): KeyInfo {
        if (apiKey.isBlank()) throw LlmException.MissingKey()
        val request = Request.Builder().url("$baseUrl/key").header("Authorization", "Bearer $apiKey").get().build()
        val data = json.parseToJsonElement(execute(request)).jsonObject["data"] as? JsonObject
        return KeyInfo(
            label = data?.get("label")?.jsonPrimitive?.contentOrNull,
            usage = data?.get("usage")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull(),
            limit = data?.get("limit")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull(),
            isFreeTier = data?.get("is_free_tier")?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull(),
        )
    }

    suspend fun analyze(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        structuredOutput: Boolean,
        analysis: AnalysisRequest,
        captureUsage: Boolean = false,
        onAttempt: (attempt: Int, total: Int) -> Unit = { _, _ -> },
        onProgress: (AnalysisProgress) -> Unit = {},
        beforeRetry: suspend (error: LlmException, delayMs: Long, nextAttempt: Int, total: Int) -> Unit = { _, d, _, _ -> kotlinx.coroutines.delay(d) },
    ): MealAnalysis {
        if (apiKey.isBlank()) throw LlmException.MissingKey()
        onProgress(AnalysisProgress(AnalysisStep.PREPARING))
        val body = buildRequestBody(modelId, structuredOutput, analysis).toString()
        return withRetry(onAttempt = onAttempt, beforeRetry = beforeRetry) {
            onProgress(AnalysisProgress(AnalysisStep.UPLOADING, 0f))
            val request = Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("X-Title", "FoodLog")
                .post(ProgressBody(body.toRequestBody(JSON_MEDIA)) { f ->
                    onProgress(if (f >= 1f) AnalysisProgress(AnalysisStep.WAITING) else AnalysisProgress(AnalysisStep.UPLOADING, f))
                })
                .build()
            val response = try {
                json.parseToJsonElement(execute(request, onProgress)).jsonObject
            } catch (e: kotlinx.serialization.SerializationException) {
                throw LlmException.BadResponse("Reply is not valid JSON")
            } catch (e: IllegalArgumentException) {
                throw LlmException.BadResponse("Reply is not valid JSON")
            }
            val choice = response["choices"]?.let { it as? JsonArray }?.firstOrNull()?.jsonObject
            val finish = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
            val content = choice?.get("message")?.jsonObject?.get("content")
                ?.let { runCatching { contentText(it) }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
                ?: throw LlmException.BadResponse("Reply has no content (finish_reason=$finish)")
            onProgress(AnalysisProgress(AnalysisStep.PARSING))
            try {
                val parsed = MealAnalysisParser.parse(content)
                if (!captureUsage) parsed else parsed.copy(usage = readUsage(response, modelId))
            } catch (e: LlmException.BadResponse) {
                // The reply text can contain what the user ate; only debug builds write it to the log.
                if (BuildConfig.DEBUG) Log.w("FoodLog", "Unusable reply from $modelId (finish_reason=$finish): ${content.take(300)}")
                throw LlmException.BadResponse("${e.message} (finish_reason=$finish)")
            }
        }
    }

    /** Token counts and answering model from the reply; null when the provider sent no usage block. */
    private fun readUsage(response: JsonObject, requestedModel: String): TokenUsage? {
        val usage = response["usage"] as? JsonObject ?: return null
        val input = usage["prompt_tokens"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
        val output = usage["completion_tokens"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
        if (input == 0 && output == 0) return null
        val model = response["model"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: requestedModel
        return TokenUsage(model, input, output)
    }

    /** One turn of a conversation sent to the model. */
    data class ChatTurn(val fromUser: Boolean, val text: String)

    /** Free-text conversation with a model (no JSON schema); [turns] end with the new question. Returns the answer text. */
    /** The answer of the model and whether it was cut off at the length limit (finish_reason "length"). */
    data class AskReply(val text: String, val truncated: Boolean)

    suspend fun ask(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        system: String,
        turns: List<ChatTurn>,
    ): AskReply {
        if (apiKey.isBlank()) throw LlmException.MissingKey()
        val body = buildJsonObject {
            put("model", modelId)
            put("temperature", 0.4)
            // Reasoning models count their thinking against this limit too, so it must leave room for a long, reasoned answer.
            put("max_tokens", 4000)
            putJsonArray("messages") {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                turns.forEach { add(buildJsonObject { put("role", if (it.fromUser) "user" else "assistant"); put("content", it.text) }) }
            }
        }.toString()
        return withRetry(delaysMs = listOf(4_000L, 12_000L)) {
            val request = Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("X-Title", "FoodLog")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            val response = try {
                json.parseToJsonElement(execute(request)).jsonObject
            } catch (e: kotlinx.serialization.SerializationException) {
                throw LlmException.BadResponse("Reply is not valid JSON")
            } catch (e: IllegalArgumentException) {
                throw LlmException.BadResponse("Reply is not valid JSON")
            }
            val reply = parseAskReply(response) ?: throw LlmException.BadResponse("Reply has no content")
            if (BuildConfig.DEBUG) Log.i("FoodLog", "ask reply: model=$modelId finish_reason=${if (reply.truncated) "length" else "other"} chars=${reply.text.length} usage=${response["usage"]}")
            reply
        }
    }

    /** Text and truncation flag of a chat reply; null when it has no text. */
    internal fun parseAskReply(response: JsonObject): AskReply? {
        val choice = response["choices"]?.let { it as? JsonArray }?.firstOrNull()?.jsonObject
        val content = choice?.get("message")?.jsonObject?.get("content")?.let(::contentText)?.trim()
        if (content.isNullOrEmpty()) return null
        return AskReply(content, truncated = choice["finish_reason"]?.jsonPrimitive?.contentOrNull == "length")
    }

    private fun contentText(element: JsonElement): String = when (element) {
        is JsonArray -> element.joinToString("") { part ->
            (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        else -> element.jsonPrimitive.content
    }

    private suspend fun execute(request: Request, onProgress: (AnalysisProgress) -> Unit = {}): String = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(request).await()
        } catch (e: IOException) {
            Log.w("FoodLog", "Request to ${request.url.host} failed", e)
            throw LlmException.Network(e.message ?: "Network error")
        }
        // The reply headers are here; reading the body is the "receiving" step.
        onProgress(AnalysisProgress(AnalysisStep.RECEIVING))
        response.use {
            val text = try {
                it.body.string()
            } catch (e: IOException) {
                throw LlmException.Network(e.message ?: "Network error")
            }
            if (it.isSuccessful) return@use text
            val detail = errorDetail(text) ?: "HTTP ${it.code}"
            throw when (it.code) {
                401, 403 -> LlmException.Unauthorized(detail)
                402 -> LlmException.NoCredits(detail)
                429 -> LlmException.RateLimited(detail)
                else -> LlmException.Server(it.code, detail)
            }
        }
    }

    private fun errorDetail(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            // Generous limits: reasoning models can think for a minute and a train connection can stall for a while.
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        private val SYSTEM_PROMPT = """
            You are a nutrition assistant in a calorie tracking app. The user describes a meal in text and/or shows photos.
            List each food or drink with its portion in grams (millilitres for drinks) and its nutrition for the whole portion, not per 100 g.
            Use the amounts the user states; otherwise assume realistic, typical portions or estimate the portion from the photo.
            kcal is the total energy of the portion and need not equal the macro sum (alcohol about 7 kcal/g, sugar alcohols, fibre).
            Reply with ONLY a JSON object, no prose or code fences: {"title": "short meal name", "items": [{"name": "...", "grams": 0, "kcal": 0, "carbs_g": 0, "protein_g": 0, "fat_g": 0, "fiber_g": 0}], "notes": "optional short remark about your assumptions"}
            Never return an empty items list; if unsure, give your best estimate.
        """.trimIndent()

        internal fun buildRequestBody(
            modelId: String,
            structuredOutput: Boolean,
            analysis: AnalysisRequest,
        ): JsonObject = buildJsonObject {
            put("model", modelId)
            put("temperature", 0.2)
            // Reasoning models spend part of this budget on thinking; too small a limit leaves an empty or cut-off answer.
            put("max_tokens", 4000)
            putJsonObject("reasoning") { put("effort", "low") }
            if (structuredOutput) {
                putJsonObject("response_format") {
                    put("type", "json_schema")
                    putJsonObject("json_schema") {
                        put("name", "meal_analysis")
                        put("strict", true)
                        put("schema", mealSchema())
                    }
                }
            } else {
                putJsonObject("response_format") { put("type", "json_object") }
            }
            putJsonArray("messages") {
                add(message("system", "$SYSTEM_PROMPT\nWrite the title, item names and notes in this language: ${analysis.language}."))
                add(userMessage(analysis))
                val previous = analysis.previous
                val correction = analysis.correction
                if (previous != null && !correction.isNullOrBlank()) {
                    add(message("assistant", previous.toJson()))
                    add(message("user", "Correction from the user: $correction\nReturn the complete updated JSON object."))
                }
            }
        }

        private fun message(role: String, text: String) = buildJsonObject {
            put("role", role)
            put("content", text)
        }

        private fun userMessage(analysis: AnalysisRequest) = buildJsonObject {
            put("role", "user")
            putJsonArray("content") {
                val text = buildString {
                    append("Meal: ").append(analysis.mealLabel).append('\n')
                    if (analysis.text.isNotBlank()) append("Description: ").append(analysis.text.trim())
                    else if (analysis.photoOmitted) append("No text description. The meal was shown in a photo that is not attached again; your previous answer is its analysis.")
                    else append("No text description - analyse the photo(s).")
                }
                add(buildJsonObject { put("type", "text"); put("text", text) })
                analysis.images.forEach { bytes ->
                    val dataUrl = "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(bytes)
                    add(
                        buildJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") { put("url", dataUrl) }
                        },
                    )
                }
            }
        }

        private fun mealSchema(): JsonObject = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("title") { put("type", "string") }
                putJsonObject("notes") { put("type", "string") }
                putJsonObject("items") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("name") { put("type", "string") }
                            for (key in listOf("grams", "kcal", "carbs_g", "protein_g", "fat_g", "fiber_g")) {
                                putJsonObject(key) { put("type", "number") }
                            }
                        }
                        putJsonArray("required") {
                            for (key in listOf("name", "grams", "kcal", "carbs_g", "protein_g", "fat_g", "fiber_g")) add(kotlinx.serialization.json.JsonPrimitive(key))
                        }
                        put("additionalProperties", false)
                    }
                }
            }
            putJsonArray("required") {
                for (key in listOf("title", "items", "notes")) add(kotlinx.serialization.json.JsonPrimitive(key))
            }
            put("additionalProperties", false)
        }
    }
}

/** Reports how much of the request body has been written to the socket. */
private class ProgressBody(private val delegate: RequestBody, private val onFraction: (Float) -> Unit) : RequestBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun writeTo(sink: BufferedSink) {
        val total = contentLength().coerceAtLeast(1)
        val counting = object : ForwardingSink(sink) {
            var written = 0L
            override fun write(source: Buffer, byteCount: Long) {
                super.write(source, byteCount)
                written += byteCount
                onFraction((written.toFloat() / total).coerceAtMost(1f))
            }
        }.buffer()
        delegate.writeTo(counting)
        counting.flush()
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
}
