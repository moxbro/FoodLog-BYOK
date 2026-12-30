package de.mox.foodlog.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.AppContainer
import de.mox.foodlog.data.health.HealthStatus
import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.data.settings.NutritionGoals
import de.mox.foodlog.data.settings.ThemeMode
import de.mox.foodlog.ui.container
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface KeyCheck {
    data object Idle : KeyCheck
    data object Checking : KeyCheck
    data class Valid(val usage: Double?) : KeyCheck
    data class Failed(val error: LlmException) : KeyCheck
}

data class Baseline(
    val apiKey: String = "",
    val baseUrl: String = "",
    val kcal: String = "",
    val carbs: String = "",
    val protein: String = "",
    val fat: String = "",
    val fiber: String = "",
)

data class SettingsForm(
    val apiKey: String = "",
    val baseUrl: String = "",
    val kcal: String = "",
    val carbs: String = "",
    val protein: String = "",
    val fat: String = "",
    val fiber: String = "",
    val modelId: String = "",
    val photoModelId: String = "",
    val includeBurn: Boolean = false,
    val burnTargetOn: Boolean = false,
    val burnTargetKcal: Int = -500,
    val syncHealth: Boolean = false,
    val hiddenNutrients: Set<Nutrient> = emptySet(),
    val healthEnabled: Boolean = true,
    val aiEnabled: Boolean = true,
    val reviewBeforeSave: Boolean = true,
    val showTokenUsage: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accentColor: Int? = null,
    val nutrientOrder: List<Nutrient> = Nutrient.DEFAULT_ORDER,
    val loaded: Boolean = false,
    /** Values as last persisted; the form is "dirty" while the editable fields differ from this. */
    val baseline: Baseline = Baseline(),
    val keyCheck: KeyCheck = KeyCheck.Idle,
    val healthStatus: HealthStatus = HealthStatus.UNAVAILABLE,
    val writeGranted: Boolean = false,
    val burnGranted: Boolean = false,
    val syncedCount: Int? = null,
) {
    val current: Baseline
        get() = Baseline(apiKey.trim(), baseUrl.trim(), kcal, carbs, protein, fat, fiber)

    val dirty: Boolean get() = loaded && current != baseline

    val goalsValid: Boolean
        get() = listOf(kcal, carbs, protein, fat, fiber).all { (it.toIntOrNull() ?: -1) >= 0 }
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.settings
    private val _form = MutableStateFlow(SettingsForm())
    val form: StateFlow<SettingsForm> = _form.asStateFlow()

    val sync: StateFlow<de.mox.foodlog.data.sync.SyncUiState> = container.sync.state

    fun syncSignIn(activity: android.app.Activity) {
        container.appScope.launch { container.sync.signIn(activity) }
    }

    fun syncSetUp(passphrase: String) {
        container.appScope.launch { container.sync.setUpPassphrase(passphrase) }
    }

    fun syncUnlock(passphrase: String) {
        container.appScope.launch { container.sync.unlock(passphrase) }
    }

    fun cloudSyncNow() = container.sync.syncNow()

    fun syncSignOut() = container.sync.signOut()

    fun syncReset() {
        container.appScope.launch { container.sync.resetCloud() }
    }

    val writePermissions get() = container.health.writePermissions
    val burnPermissions get() = container.health.burnPermissions
    val allPermissions get() = container.health.allPermissions

    init {
        viewModelScope.launch {
            val saved = repository.settings.first()
            val form = SettingsForm(
                apiKey = repository.apiKey(),
                baseUrl = saved.baseUrl,
                kcal = saved.goals.kcal.toString(),
                carbs = saved.goals.carbs.toString(),
                protein = saved.goals.protein.toString(),
                fat = saved.goals.fat.toString(),
                fiber = saved.goals.fiber.toString(),
                modelId = saved.effectiveModel,
                photoModelId = saved.photoModelId,
                includeBurn = saved.includeBurn,
                burnTargetOn = saved.burnTargetOn,
                burnTargetKcal = saved.burnTargetKcal,
                syncHealth = saved.syncHealth,
                hiddenNutrients = saved.hiddenNutrients,
                healthEnabled = saved.healthEnabled,
                aiEnabled = saved.aiEnabled,
                reviewBeforeSave = saved.reviewBeforeSave,
                showTokenUsage = saved.showTokenUsage,
                theme = saved.theme,
                dynamicColor = saved.dynamicColor,
                accentColor = saved.accentColor,
                nutrientOrder = saved.nutrientOrder,
                loaded = true,
            )
            _form.value = form.copy(baseline = form.current)
            refreshHealth()
            // A sign-in with OpenRouter stores the key on its own; show it here.
            launch {
                container.connect.connected.collect { count ->
                    if (count == 0) return@collect
                    val key = repository.apiKey()
                    _form.update { it.copy(apiKey = key, keyCheck = KeyCheck.Idle, baseline = it.baseline.copy(apiKey = key)) }
                }
            }
            // The model picker and toggles write straight to the repository; mirror them here.
            repository.settings.collect { s ->
                _form.update {
                    it.copy(
                        modelId = s.effectiveModel, photoModelId = s.photoModelId, includeBurn = s.includeBurn, burnTargetOn = s.burnTargetOn, burnTargetKcal = s.burnTargetKcal,
                        syncHealth = s.syncHealth, hiddenNutrients = s.hiddenNutrients, healthEnabled = s.healthEnabled, aiEnabled = s.aiEnabled, reviewBeforeSave = s.reviewBeforeSave, showTokenUsage = s.showTokenUsage, theme = s.theme,
                        dynamicColor = s.dynamicColor, accentColor = s.accentColor,
                        nutrientOrder = s.nutrientOrder,
                    )
                }
            }
        }
    }

    fun edit(transform: SettingsForm.() -> SettingsForm) {
        _form.update { it.transform() }
    }

    fun save(onDone: () -> Unit = {}) {
        val f = _form.value
        if (!f.goalsValid) return
        viewModelScope.launch {
            repository.saveApiKey(f.apiKey)
            repository.update {
                it.copy(
                    goals = NutritionGoals(
                        kcal = f.kcal.toInt(), carbs = f.carbs.toInt(), protein = f.protein.toInt(),
                        fat = f.fat.toInt(), fiber = f.fiber.toInt(),
                    ),
                    baseUrl = f.baseUrl.trim(),
                )
            }
            _form.update { it.copy(baseline = f.current) }
            onDone()
        }
    }

    fun connectOpenRouter(context: android.content.Context) = container.connect.start(context)

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { repository.update { it.copy(theme = mode) } }
    }

    fun setAccentColor(color: Int?) {
        viewModelScope.launch { repository.update { it.copy(accentColor = color) } }
    }

    fun moveNutrient(nutrient: Nutrient, delta: Int) {
        val order = _form.value.nutrientOrder.toMutableList()
        val from = order.indexOf(nutrient)
        val to = from + delta
        if (from < 0 || to !in order.indices) return
        order.add(to, order.removeAt(from))
        viewModelScope.launch { repository.update { it.copy(nutrientOrder = order) } }
    }

    fun setNutrientShown(nutrient: Nutrient, shown: Boolean) {
        val hidden = _form.value.hiddenNutrients.let { if (shown) it - nutrient else it + nutrient }
        viewModelScope.launch { repository.update { it.copy(hiddenNutrients = hidden) } }
    }

    fun setHealthEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.update { it.copy(healthEnabled = enabled) }
            if (enabled) container.healthSync.pushPending()
        }
    }

    fun setAiEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.update { it.copy(aiEnabled = enabled) } }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.update { it.copy(dynamicColor = enabled) } }
    }

    fun setIncludeBurn(enabled: Boolean) {
        viewModelScope.launch { repository.update { it.copy(includeBurn = enabled) } }
    }

    fun setBurnTargetOn(enabled: Boolean) {
        viewModelScope.launch { repository.update { it.copy(burnTargetOn = enabled) } }
    }

    fun stepBurnTarget(delta: Int) {
        viewModelScope.launch { repository.update { it.copy(burnTargetKcal = (it.burnTargetKcal + delta).coerceIn(-1500, 1500)) } }
    }

    fun setReviewBeforeSave(enabled: Boolean) {
        viewModelScope.launch { repository.update { it.copy(reviewBeforeSave = enabled) } }
    }

    /** Turning the option off also deletes everything recorded so far. */
    fun setShowTokenUsage(enabled: Boolean) {
        viewModelScope.launch {
            if (!enabled) container.usage.clear()
            repository.update { it.copy(showTokenUsage = enabled) }
        }
    }

    fun setSyncHealth(enabled: Boolean) {
        viewModelScope.launch {
            repository.update { it.copy(syncHealth = enabled) }
            if (enabled) {
                val written = container.healthSync.pushPending()
                _form.update { it.copy(syncedCount = written) }
            }
        }
    }

    fun refreshHealth() {
        viewModelScope.launch {
            val gateway = container.health
            val status = gateway.status()
            val granted = gateway.grantedPermissions()
            _form.update {
                it.copy(
                    healthStatus = status,
                    writeGranted = granted.containsAll(gateway.writePermissions),
                    burnGranted = granted.containsAll(gateway.burnPermissions),
                )
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            // Re-send everything, e.g. after the user cleared Health Connect data.
            container.foods.clearSyncState()
            val written = container.healthSync.pushPending()
            _form.update { it.copy(syncedCount = written) }
        }
    }

    fun checkKey() {
        val f = _form.value
        _form.update { it.copy(keyCheck = KeyCheck.Checking) }
        viewModelScope.launch {
            val base = f.baseUrl.trim().ifBlank { de.mox.foodlog.data.settings.DEFAULT_BASE_URL }.trimEnd('/')
            val result = try {
                val info = container.llm.checkKey(base, f.apiKey.trim())
                KeyCheck.Valid(info.usage)
            } catch (e: LlmException) {
                KeyCheck.Failed(e)
            } catch (e: Exception) {
                KeyCheck.Failed(LlmException.BadResponse(e.message ?: "Unexpected error"))
            }
            // A key that just passed the check is persisted right away so it cannot get lost on leaving.
            if (result is KeyCheck.Valid) repository.saveApiKey(f.apiKey.trim())
            _form.update {
                if (result is KeyCheck.Valid) it.copy(keyCheck = result, baseline = it.baseline.copy(apiKey = f.apiKey.trim()))
                else it.copy(keyCheck = result)
            }
        }
    }

    fun insertTestBurn() {
        viewModelScope.launch { runCatching { container.health.insertTestBurn() } }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { SettingsViewModel(container()) }
        }
    }
}
