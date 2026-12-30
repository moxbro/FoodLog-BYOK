package de.mox.foodlog

import android.app.Application
import de.mox.foodlog.data.db.AppDatabase
import de.mox.foodlog.data.health.HealthGateway
import de.mox.foodlog.data.health.HealthSync
import de.mox.foodlog.data.llm.ModelCatalog
import de.mox.foodlog.data.llm.OpenRouterClient
import de.mox.foodlog.data.pending.PendingStore
import de.mox.foodlog.data.repo.FoodRepository
import de.mox.foodlog.data.repo.FrequentRemovals
import de.mox.foodlog.data.settings.ApiKeyStore
import de.mox.foodlog.data.settings.SettingsRepository
import de.mox.foodlog.data.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

class AppContainer(val app: Application) {
    /** Work that must outlive a single screen, e.g. pushing a saved meal to Health Connect. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase = AppDatabase.create(app)
    val settings = SettingsRepository(app, ApiKeyStore(app))
    val foods = FoodRepository(database, FrequentRemovals(app))
    val llm by lazy { OpenRouterClient() }
    val connect by lazy { de.mox.foodlog.data.llm.OpenRouterConnect(app, settings, llm, appScope) }
    val usage by lazy { de.mox.foodlog.data.llm.UsageStore(app) }
    val pending = PendingStore(File(app.filesDir, "pending_analysis.json"))
    val openFoodFacts by lazy { de.mox.foodlog.data.food.OpenFoodFacts() }
    val bls by lazy { de.mox.foodlog.data.food.LocalFoods(app, "BLS", 0, "bls.tsv") }
    val swiss by lazy { de.mox.foodlog.data.food.LocalFoods(app, "CH", 1, "swiss.tsv") }
    /** The offline tables for the device language. BLS also has English names; the Swiss table is German only. */
    val localFoods get() = if (java.util.Locale.getDefault().language == "de") listOf(bls, swiss) else listOf(blsEnglish)
    private val blsEnglish by lazy { de.mox.foodlog.data.food.LocalFoods(app, "BLS", 0, "bls.tsv", english = true) }

    /** The last five actions on meals, for the undo screen. */
    val actions by lazy { de.mox.foodlog.data.repo.ActionLog(File(app.filesDir, "action_log.json")) }

    /** Set by "log again" in the meal editor; the next new meal starts with these items. */
    @Volatile var duplicateDraft: de.mox.foodlog.data.repo.DuplicateDraft? = null

    /** Set by the "send again" prompt so the next Add screen restores and resends the pending analysis. */
    @Volatile var resumePending = false

    /** True after the app came to the foreground, so Today can offer to resend an unsent analysis once. */
    val promptPending = MutableStateFlow(false)
    // Created on first use, which for these happens in the background at start (see FoodLogApp), not on the main thread:
    // the model cache is read from disk and the sync key is decrypted with the Keystore.
    val models by lazy { ModelCatalog(llm, File(app.filesDir, "models.json")) }
    val health by lazy { HealthGateway(app) }
    val healthSync by lazy { HealthSync(health, foods, settings) }
    val askHistory by lazy { de.mox.foodlog.ui.today.AskHistory(app) }
    val sync by lazy { SyncManager(app, foods, settings, healthSync, appScope, askHistory) }

    /** Day shown on the Today screen and used as the target day when logging. */
    val selectedDate = MutableStateFlow(LocalDate.now())

    /** The calendar day this container last saw as "today"; used to jump to the new day after midnight. */
    val today = MutableStateFlow(LocalDate.now())

    /** True while the main screen is visible; a finished analysis only notifies when it is not. */
    @Volatile var appVisible = false

    /** Moves to the new current day when midnight has passed since the app last looked. */
    fun rollDayIfNeeded() {
        val now = LocalDate.now()
        if (now != today.value) {
            today.value = now
            selectedDate.value = now
        }
    }

    /** One meal analysis at a time; keeps running in the background (with a foreground service) and notifies when done. */
    val analysis by lazy { de.mox.foodlog.data.llm.AnalysisRunner(app, appScope) { running, finished ->
        if (running) {
            AnalysisNotifications.clearResult(app)
            AnalysisService.start(app)
        } else {
            AnalysisService.stop(app)
            if (finished != null && !appVisible) AnalysisNotifications.finished(app, finished)
        }
    } }
}

class FoodLogApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.sync.init()
            val settings = container.settings.current()
            if (container.models.models.value.isEmpty()) container.models.refresh(settings.effectiveBaseUrl)
            container.healthSync.pushPending()
        }
    }
}
