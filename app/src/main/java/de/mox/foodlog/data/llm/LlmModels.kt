package de.mox.foodlog.data.llm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val DEFAULT_MODEL_ID = "google/gemini-3.5-flash-lite"

/** Models OpenRouter no longer offers; a stored choice of one of them falls back to the default. */
val RETIRED_MODEL_IDS = setOf("google/gemini-2.5-flash")

data class LlmModel(
    val id: String,
    val name: String,
    val supportsImages: Boolean,
    val supportsStructuredOutput: Boolean,
    val promptPerMillion: Double?,
    val completionPerMillion: Double?,
) {
    val isFree: Boolean get() = promptPerMillion == 0.0 && completionPerMillion == 0.0
}

@Serializable
private data class ModelsResponse(val data: List<ModelDto> = emptyList())

@Serializable
private data class ModelDto(
    val id: String,
    val name: String? = null,
    val pricing: PricingDto? = null,
    val architecture: ArchitectureDto? = null,
    @SerialName("supported_parameters") val supportedParameters: List<String> = emptyList(),
)

@Serializable
private data class PricingDto(val prompt: String? = null, val completion: String? = null)

@Serializable
private data class ArchitectureDto(
    @SerialName("input_modalities") val inputModalities: List<String> = emptyList(),
    val modality: String? = null,
)

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

object ModelListParser {
    /** Parses the body of `GET /models`; entries without a usable text output are skipped. */
    fun parse(body: String): List<LlmModel> {
        val response = lenientJson.decodeFromString<ModelsResponse>(body)
        return response.data.map { dto ->
            val images = "image" in dto.architecture?.inputModalities.orEmpty() ||
                dto.architecture?.modality?.substringBefore("->")?.contains("image") == true
            LlmModel(
                id = dto.id,
                name = dto.name?.takeIf { it.isNotBlank() } ?: dto.id,
                supportsImages = images,
                supportsStructuredOutput = "structured_outputs" in dto.supportedParameters,
                promptPerMillion = dto.pricing?.prompt?.toDoubleOrNull()?.times(1_000_000),
                completionPerMillion = dto.pricing?.completion?.toDoubleOrNull()?.times(1_000_000),
            )
        }.sortedBy { it.name.lowercase() }
    }
}
