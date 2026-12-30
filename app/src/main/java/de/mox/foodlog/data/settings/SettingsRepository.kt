package de.mox.foodlog.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.mox.foodlog.data.goals.GoalPlan
import de.mox.foodlog.data.llm.DEFAULT_MODEL_ID
import de.mox.foodlog.data.llm.RETIRED_MODEL_IDS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class NutritionGoals(
    val kcal: Int = 2000,
    val carbs: Int = 250,
    val protein: Int = 100,
    val fat: Int = 70,
    val fiber: Int = 30,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"

data class AppSettings(
    val goals: NutritionGoals = NutritionGoals(),
    val includeBurn: Boolean = false,
    /** Second mark in the burn bar: eat [burnTargetKcal] less (negative) or more than burned. */
    val burnTargetOn: Boolean = false,
    val burnTargetKcal: Int = -500,
    val syncHealth: Boolean = false,
    val reviewBeforeSave: Boolean = true,
    val modelId: String = "",
    /** Model used when a meal includes photos; blank means the text model is used. */
    val photoModelId: String = "",
    val baseUrl: String = "",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Custom accent (ARGB); only used when system colors are off. Null = built-in green. */
    val accentColor: Int? = null,
    val nutrientOrder: List<Nutrient> = Nutrient.DEFAULT_ORDER,
    /** Records tokens and model of each analysis and shows them when editing the meal; kept on this device only. */
    val showTokenUsage: Boolean = false,
    /** Nutrients the user does not want to see; they are still stored, so switching back on loses nothing. */
    val hiddenNutrients: Set<Nutrient> = emptySet(),
    /** Master switch: off means no Health Connect export, no burned-energy import and no permission prompts. */
    val healthEnabled: Boolean = true,
    /** Master switch for everything that talks to a language model. */
    val aiEnabled: Boolean = true,
) {
    /** The nutrients to show, in the user's order. */
    val burnOffset: Int? get() = burnTargetKcal.takeIf { burnTargetOn && includeBurn }
    val shownNutrients: List<Nutrient> get() = nutrientOrder.filter { it !in hiddenNutrients }
    val effectiveModel: String get() = modelId.takeUnless { it.isBlank() || it in RETIRED_MODEL_IDS } ?: DEFAULT_MODEL_ID
    val effectivePhotoModel: String get() = photoModelId.takeUnless { it.isBlank() || it in RETIRED_MODEL_IDS } ?: effectiveModel
    val effectiveBaseUrl: String get() = baseUrl.trim().ifBlank { DEFAULT_BASE_URL }.trimEnd('/')
}

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(
    private val context: Context,
    private val keyStore: ApiKeyStore,
) {
    private val _hasApiKey = MutableStateFlow(keyStore.load() != null)
    val hasApiKey: StateFlow<Boolean> = _hasApiKey

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun legacyGoals(prefs: androidx.datastore.preferences.core.Preferences): NutritionGoals {
        val defaults = NutritionGoals()
        return NutritionGoals(
            kcal = prefs[KCAL] ?: defaults.kcal,
            carbs = prefs[CARBS] ?: defaults.carbs,
            protein = prefs[PROTEIN] ?: defaults.protein,
            fat = prefs[FAT] ?: defaults.fat,
            fiber = prefs[FIBER] ?: defaults.fiber,
        )
    }

    /** The goal plan; for someone who only ever had one set of goals, a plan with just that set as default. */
    private fun planOf(prefs: androidx.datastore.preferences.core.Preferences): GoalPlan =
        prefs[GOAL_PLAN]?.let { raw -> runCatching { json.decodeFromString<GoalPlan>(raw) }.getOrNull() }?.takeIf { it.profiles.isNotEmpty() }
            ?: GoalPlan.fromGoals(legacyGoals(prefs))

    /** Any number of goal profiles, the default one, the weekday plan and single-day choices. */
    val goalPlan: Flow<GoalPlan> = context.dataStore.data.map { planOf(it) }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            // The goals of the default profile; which goals apply on a given day is GoalPlan.goalsFor.
            goals = planOf(prefs).defaultProfile()?.goals() ?: legacyGoals(prefs),
            includeBurn = (prefs[HEALTH_ENABLED] ?: true) && (prefs[INCLUDE_BURN] ?: false),
            burnTargetOn = prefs[BURN_TARGET_ON] ?: false,
            burnTargetKcal = prefs[BURN_TARGET] ?: -500,
            syncHealth = (prefs[HEALTH_ENABLED] ?: true) && (prefs[SYNC_HEALTH] ?: false),
            reviewBeforeSave = prefs[REVIEW_BEFORE_SAVE] ?: true,
            modelId = prefs[MODEL_ID].orEmpty(),
            photoModelId = prefs[PHOTO_MODEL_ID].orEmpty(),
            baseUrl = prefs[BASE_URL].orEmpty(),
            dynamicColor = prefs[DYNAMIC_COLOR] ?: true,
            accentColor = prefs[ACCENT_COLOR],
            nutrientOrder = Nutrient.parseOrder(prefs[NUTRIENT_ORDER]),
            showTokenUsage = prefs[SHOW_TOKEN_USAGE] ?: false,
            hiddenNutrients = Nutrient.entries.filter { it.name in prefs[HIDDEN_NUTRIENTS].orEmpty().split(',') }.toSet(),
            healthEnabled = prefs[HEALTH_ENABLED] ?: true,
            aiEnabled = prefs[AI_ENABLED] ?: true,
            theme = runCatching { ThemeMode.valueOf(prefs[THEME].orEmpty()) }.getOrDefault(ThemeMode.SYSTEM),
        )
    }

    suspend fun currentPlan(): GoalPlan = goalPlan.first()

    /** Changes the plan and keeps the old single-goal values equal to the default profile. */
    suspend fun updatePlan(transform: (GoalPlan) -> GoalPlan) {
        context.dataStore.edit { prefs -> storePlan(prefs, transform(planOf(prefs))) }
    }

    /** Takes in the plan another device uploaded. */
    suspend fun mergePlan(remote: GoalPlan) = updatePlan { it.merge(remote) }

    private fun storePlan(prefs: androidx.datastore.preferences.core.MutablePreferences, plan: GoalPlan) {
        prefs[GOAL_PLAN] = json.encodeToString(plan)
        plan.defaultProfile()?.goals()?.let { g ->
            prefs[KCAL] = g.kcal; prefs[CARBS] = g.carbs; prefs[PROTEIN] = g.protein; prefs[FAT] = g.fat; prefs[FIBER] = g.fiber
        }
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun save(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            // Goals are edited as goal profiles (ui/goals), not through the settings.
            storePlan(prefs, planOf(prefs))
            // While Health Connect is switched off the two single choices are kept for later.
            if (settings.healthEnabled) {
                prefs[INCLUDE_BURN] = settings.includeBurn
                prefs[SYNC_HEALTH] = settings.syncHealth
            }
            prefs[HEALTH_ENABLED] = settings.healthEnabled
            prefs[BURN_TARGET_ON] = settings.burnTargetOn
            prefs[BURN_TARGET] = settings.burnTargetKcal
            prefs[AI_ENABLED] = settings.aiEnabled
            prefs[HIDDEN_NUTRIENTS] = Nutrient.serialize(settings.hiddenNutrients.toList())
            prefs[REVIEW_BEFORE_SAVE] = settings.reviewBeforeSave
            prefs[MODEL_ID] = settings.modelId.trim()
            prefs[PHOTO_MODEL_ID] = settings.photoModelId.trim()
            prefs[BASE_URL] = settings.baseUrl.trim()
            prefs[THEME] = settings.theme.name
            prefs[DYNAMIC_COLOR] = settings.dynamicColor
            settings.accentColor?.let { prefs[ACCENT_COLOR] = it } ?: prefs.remove(ACCENT_COLOR)
            prefs[NUTRIENT_ORDER] = Nutrient.serialize(settings.nutrientOrder)
            prefs[SHOW_TOKEN_USAGE] = settings.showTokenUsage
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) = save(transform(current()))

    fun apiKey(): String = keyStore.load().orEmpty()

    fun saveApiKey(key: String) {
        keyStore.save(key.trim())
        _hasApiKey.value = key.isNotBlank()
    }

    private companion object {
        val GOAL_PLAN = stringPreferencesKey("goal_plan")
        val KCAL = intPreferencesKey("goal_kcal")
        val CARBS = intPreferencesKey("goal_carbs")
        val PROTEIN = intPreferencesKey("goal_protein")
        val FAT = intPreferencesKey("goal_fat")
        val FIBER = intPreferencesKey("goal_fiber")
        val INCLUDE_BURN = booleanPreferencesKey("include_burn")
        val BURN_TARGET_ON = booleanPreferencesKey("burn_target_on")
        val BURN_TARGET = intPreferencesKey("burn_target")
        val SYNC_HEALTH = booleanPreferencesKey("sync_health")
        val REVIEW_BEFORE_SAVE = booleanPreferencesKey("review_before_save")
        val MODEL_ID = stringPreferencesKey("model_id")
        val PHOTO_MODEL_ID = stringPreferencesKey("photo_model_id")
        val BASE_URL = stringPreferencesKey("base_url")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_COLOR = intPreferencesKey("accent_color")
        val NUTRIENT_ORDER = stringPreferencesKey("nutrient_order")
        val SHOW_TOKEN_USAGE = booleanPreferencesKey("show_token_usage")
        val HIDDEN_NUTRIENTS = stringPreferencesKey("hidden_nutrients")
        val HEALTH_ENABLED = booleanPreferencesKey("health_enabled")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
    }
}
