package de.mox.foodlog.data.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

sealed interface CatalogState {
    data object Idle : CatalogState
    data object Loading : CatalogState
    data class Failed(val error: LlmException) : CatalogState
}

/** The OpenRouter model list, cached on disk so the picker also works offline. */
class ModelCatalog(
    private val client: OpenRouterClient,
    private val cacheFile: File,
) {
    private val _models = MutableStateFlow(readCache())
    val models: StateFlow<List<LlmModel>> = _models.asStateFlow()

    private val _state = MutableStateFlow<CatalogState>(CatalogState.Idle)
    val state: StateFlow<CatalogState> = _state.asStateFlow()

    suspend fun refresh(baseUrl: String) {
        if (_state.value == CatalogState.Loading) return
        _state.value = CatalogState.Loading
        try {
            val raw = client.listModelsRaw(baseUrl)
            val parsed = ModelListParser.parse(raw)
            _models.value = parsed
            withContext(Dispatchers.IO) { runCatching { cacheFile.writeText(raw) } }
            _state.value = CatalogState.Idle
        } catch (e: LlmException) {
            _state.value = CatalogState.Failed(e)
        } catch (e: Exception) {
            _state.value = CatalogState.Failed(LlmException.BadResponse(e.message ?: "Invalid model list"))
        }
    }

    fun find(id: String): LlmModel? = _models.value.firstOrNull { it.id == id }

    private fun readCache(): List<LlmModel> = runCatching {
        if (cacheFile.exists()) ModelListParser.parse(cacheFile.readText()) else emptyList()
    }.getOrDefault(emptyList())
}
