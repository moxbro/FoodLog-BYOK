package de.mox.foodlog.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.AppContainer
import de.mox.foodlog.ui.container
import de.mox.foodlog.util.HistoryStats
import de.mox.foodlog.util.HistoryStatsResult
import de.mox.foodlog.util.LoggedMealStat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import de.mox.foodlog.data.health.HealthStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class HistoryState(
    val today: LocalDate = LocalDate.now(),
    val goal: Int = 2000,
    val proteinGoal: Int = 100,
    val stats: HistoryStatsResult? = null,
    val burned: Map<LocalDate, Double> = emptyMap(),
    /** Mean signed / absolute deviation of eaten kcal from burned kcal in %, over the last 28 finished days. */
    val burnDeviation: Int? = null,
    val burnDeviationAbs: Int? = null,
    /** The goal profiles with weekday plan and day choices; each day is judged against its own goals. */
    val plan: de.mox.foodlog.data.goals.GoalPlan = de.mox.foodlog.data.goals.GoalPlan(),
) {
    /** The kcal goal of a day; the default goal while there is no plan. */
    fun kcalGoalFor(d: LocalDate): Int = plan.profileFor(d)?.kcal ?: goal

    val hasData: Boolean get() = stats?.byDay?.isNotEmpty() == true
}

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val burnedCache = MutableStateFlow<Map<LocalDate, Double>>(emptyMap())
    private val loading = kotlinx.coroutines.sync.Mutex()

    init {
        viewModelScope.launch { container.today.collect { t -> ensureBurned((1..30).map { t.minusDays(it.toLong()) }) } }
    }

    /** Loads burned kcal of finished days that are not cached yet (disabled, not permitted or no data: nothing is added). */
    fun ensureBurned(days: List<LocalDate>) {
        val today = container.today.value
        if (days.none { it < today && it !in burnedCache.value }) return
        viewModelScope.launch {
            // One after the other, so a request made while another is loading is not lost.
            loading.withLock {
                val missing = days.filter { it < today && it !in burnedCache.value }
                val found: Map<LocalDate, Double> = withContext(Dispatchers.IO) {
                    if (missing.isEmpty() || container.settings.current().includeBurn != true) return@withContext emptyMap()
                    val gateway = container.health
                    if (gateway.status() != HealthStatus.AVAILABLE) return@withContext emptyMap()
                    if (!gateway.grantedPermissions().containsAll(gateway.burnPermissions)) return@withContext emptyMap()
                    missing.mapNotNull { d -> runCatching { gateway.burnedKcal(d) }.getOrNull()?.let { d to it } }.toMap()
                }
                if (found.isNotEmpty()) burnedCache.value = burnedCache.value + found
            }
        }
    }

    val state: StateFlow<HistoryState> = container.today.flatMapLatest { today ->
        combine(
            // The whole history, so every past week can be paged through and "all time" really is all of it.
            container.foods.observeRange(LocalDate.of(2000, 1, 1), today),
            container.settings.settings,
            container.settings.goalPlan,
            burnedCache,
        ) { entries, settings, plan, burned ->
            val zone = ZoneId.systemDefault()
            val meals = entries.map { e ->
                val time = Instant.ofEpochMilli(e.entry.timestamp).atZone(zone)
                LoggedMealStat(
                    date = time.toLocalDate(), minuteOfDay = time.hour * 60 + time.minute, meal = e.entry.meal,
                    title = e.entry.description, kcal = e.entry.kcal, protein = e.entry.protein,
                    carbs = e.entry.carbs, fat = e.entry.fat, itemNames = e.items.map { it.name },
                )
            }
            val goalFor = { d: LocalDate -> plan.goalsFor(d, settings.goals) }
            val stats = HistoryStats.compute(meals, today, goalFor)
            HistoryState(
                today = today, goal = settings.goals.kcal, proteinGoal = settings.goals.protein,
                stats = stats, burned = burned,
                burnDeviation = HistoryStats.burnDeviation(stats.byDay, burned, today, absolute = false) { goalFor(it).kcal },
                burnDeviationAbs = HistoryStats.burnDeviation(stats.byDay, burned, today, absolute = true) { goalFor(it).kcal },
                plan = plan,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    fun select(date: LocalDate) {
        container.selectedDate.value = date
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { HistoryViewModel(container()) }
        }
    }
}
