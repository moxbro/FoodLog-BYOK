package de.mox.foodlog.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.AppContainer
import de.mox.foodlog.data.llm.CatalogState
import de.mox.foodlog.data.llm.LlmModel
import de.mox.foodlog.ui.container
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ModelPickerViewModel(private val container: AppContainer, val forPhotos: Boolean) : ViewModel() {
    val query = MutableStateFlow("")
    val visionOnly = MutableStateFlow(forPhotos)

    val catalogState: StateFlow<CatalogState> = container.models.state

    val selected: StateFlow<String> = container.settings.settings
        .map { if (forPhotos) it.photoModelId else it.effectiveModel }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val models: StateFlow<List<LlmModel>> = combine(container.models.models, query, visionOnly) { all, q, vision ->
        val needle = q.trim().lowercase()
        all.filter { m ->
            (!vision || m.supportsImages) &&
                (needle.isEmpty() || m.id.lowercase().contains(needle) || m.name.lowercase().contains(needle))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalModels: StateFlow<Int> = container.models.models.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    init {
        refresh()
    }

    fun setQuery(value: String) = query.update { value }
    fun setVisionOnly(value: Boolean) = visionOnly.update { value }

    fun refresh() {
        viewModelScope.launch { container.models.refresh(container.settings.current().effectiveBaseUrl) }
    }

    fun choose(id: String, onDone: () -> Unit) {
        viewModelScope.launch {
            container.settings.update { if (forPhotos) it.copy(photoModelId = id.trim()) else it.copy(modelId = id.trim()) }
            onDone()
        }
    }

    companion object {
        fun factory(forPhotos: Boolean) = viewModelFactory {
            initializer { ModelPickerViewModel(container(), forPhotos) }
        }
    }
}
