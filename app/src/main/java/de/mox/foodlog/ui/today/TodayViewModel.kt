package de.mox.foodlog.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.data.settings.Nutrient
import de.mox.foodlog.AppContainer
import de.mox.foodlog.R
import de.mox.foodlog.data.db.EntryWithItems
import de.mox.foodlog.data.health.HealthStatus
import de.mox.foodlog.data.llm.OpenRouterClient
import de.mox.foodlog.data.pending.PendingAnalysis
import de.mox.foodlog.data.settings.AppSettings
import de.mox.foodlog.ui.container
import de.mox.foodlog.util.BurnDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(private val container: AppContainer) : ViewModel() {
    val date: StateFlow<LocalDate> = container.selectedDate

    val settings: StateFlow<AppSettings?> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val hasApiKey: StateFlow<Boolean> = container.settings.hasApiKey

    /** All goal profiles with the weekday plan and the single-day choices; the goals of a day come from here. */
    val goalPlan: StateFlow<de.mox.foodlog.data.goals.GoalPlan> = container.settings.goalPlan
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), de.mox.foodlog.data.goals.GoalPlan())

    fun setDayGoal(date: LocalDate, profileId: String?) {
        viewModelScope.launch { container.settings.updatePlan { it.setDay(date, profileId, System.currentTimeMillis()) } }
    }

    val entries: StateFlow<List<EntryWithItems>> = date
        .flatMapLatest { container.foods.observeDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val refresh = MutableStateFlow(0)

    /** Everything the burn bar and its card need for the shown day; null when disabled, not permitted or no data. */
    val burnInfo: StateFlow<BurnInfo?> = combine(date, settings, refresh) { d, s, _ -> d to s }
        .mapLatest { (day, current) ->
            if (current?.includeBurn != true) return@mapLatest null
            val gateway = container.health
            if (gateway.status() != HealthStatus.AVAILABLE) return@mapLatest null
            if (!gateway.grantedPermissions().containsAll(gateway.burnPermissions)) return@mapLatest null
            val b = runCatching { gateway.burnBreakdown(day) }.getOrNull() ?: return@mapLatest null
            val today = b.burnDay() ?: return@mapLatest null
            val projection = de.mox.foodlog.data.health.projectBurn(b)?.takeIf { it.untilNow }
            val before = (1L..7L).map { day.minusDays(it) }.mapNotNull { d ->
                runCatching { gateway.burnBreakdown(d, withSources = false).burnDay() }.getOrNull()?.let { d to it }
            }.toMap()
            val info = BurnInfo(
                day = day, burned = today.burned, active = today.active,
                forecast = projection?.dayTotal?.roundToInt(), basalPerDay = projection?.basalPerDay?.roundToInt(),
                at = System.currentTimeMillis(), sources = b.sources.map { (pkg, kcal) -> appName(pkg) to kcal.roundToInt() }, before = before,
            )
            container.sync.pushBurn(before + (day to today), info.takeIf { day == LocalDate.now() })
            info
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val burned: StateFlow<Int?> = burnInfo.map { it?.burned }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Food eaten per day in the week before the shown day, for the card's weekly balance. */
    val eatenBefore: StateFlow<Map<LocalDate, Double>> = date
        .flatMapLatest { day -> container.foods.observeRange(day.minusDays(7), day.minusDays(1)) }
        .map { list ->
            list.groupBy { java.time.Instant.ofEpochMilli(it.entry.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
                .mapValues { (_, entries) -> entries.sumOf { it.entry.kcal } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private fun de.mox.foodlog.data.health.BurnBreakdown.burnDay(): BurnDay? {
        val kcal = total?.takeIf { it > 0 } ?: active?.takeIf { it > 0 } ?: return null
        return BurnDay(kcal.roundToInt(), active?.roundToInt()?.takeIf { total != null && total > 0 })
    }

    private fun appName(pkg: String): String = runCatching {
        val pm = container.app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** An analysis that could not be sent earlier, offered once after the app was opened. */
    val pendingPrompt: StateFlow<PendingAnalysis?> =
        combine(container.promptPending, container.pending.pending) { prompt, pending -> if (prompt) pending else null }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismissPending() { container.promptPending.value = false }

    fun discardPending() {
        container.promptPending.value = false
        container.pending.clear(deletePhotos = true)
    }

    fun resumePending() {
        container.promptPending.value = false
        container.resumePending = true
    }

    fun refreshBurn() = refresh.update { it + 1 }

    /** The conversation shown in the question card and what is going on with it right now. */
    data class AskUi(
        val conversation: AskConversation? = null,
        val loading: Boolean = false,
        val error: de.mox.foodlog.data.llm.LlmException? = null,
    )

    val askState = MutableStateFlow(AskUi())

    private val askStore = container.askHistory
    val askHistory: StateFlow<List<AskConversation>> = askStore.conversations

    fun clearAskHistory() { askStore.clear() }

    /** Continues an earlier conversation from the history. */
    fun openConversation(conversation: AskConversation) {
        if (!askState.value.loading) askState.value = AskUi(conversation)
    }

    /** Asks the text model; a first question starts a conversation, later ones are follow-ups in it.
     *  The shown day's goals, nutrition and meals are always given as fresh context. */
    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || askState.value.loading) return
        val before = askState.value.conversation
        val turns = before?.messages.orEmpty() + AskMessage(fromUser = true, text = q)
        val now = System.currentTimeMillis()
        askState.value = AskUi(AskConversation(before?.id ?: now, turns, now), loading = true)
        val day = date.value
        val dayEntries = entries.value
        val goals = goalPlan.value.takeIf { it.profiles.isNotEmpty() }?.goalsFor(day, settings.value?.goals ?: de.mox.foodlog.data.settings.NutritionGoals()) ?: settings.value?.goals
        val burnedNow = burned.value
        viewModelScope.launch {
            askState.value = try {
                val s = container.settings.current()
                val reply = container.llm.ask(
                    baseUrl = s.effectiveBaseUrl,
                    apiKey = container.settings.apiKey(),
                    modelId = s.effectiveModel,
                    system = ASK_SYSTEM + "\nReply in this language: ${java.util.Locale.getDefault().getDisplayLanguage(java.util.Locale.ENGLISH)}." +
                        "\n\nDay data:\n" + buildAskContext(day, dayEntries, goals ?: s.goals, burnedNow),
                    turns = turns.takeLast(MAX_SENT_MESSAGES).map { OpenRouterClient.ChatTurn(it.fromUser, it.text) },
                )
                val answer = reply.text + if (reply.truncated) "\n\n" + container.app.getString(R.string.ask_truncated) else ""
                val updated = AskConversation(before?.id ?: now, turns + AskMessage(fromUser = false, text = answer), System.currentTimeMillis())
                askStore.save(updated)
                AskUi(updated)
            } catch (e: de.mox.foodlog.data.llm.LlmException) {
                AskUi(before, error = e)
            }
        }
    }

    /** Closes the shown conversation; it stays in the history. */
    fun closeAsk() { askState.value = AskUi() }

    private fun buildAskContext(
        day: LocalDate,
        entries: List<EntryWithItems>,
        goals: de.mox.foodlog.data.settings.NutritionGoals,
        burned: Int?,
    ): String {
        fun n(v: Double) = v.roundToInt()
        val tracked = settings.value?.shownNutrients ?: Nutrient.DEFAULT_ORDER
        val kcal = entries.sumOf { it.entry.kcal }
        val protein = entries.sumOf { it.entry.protein }
        val carbs = entries.sumOf { it.entry.carbs }
        val fat = entries.sumOf { it.entry.fat }
        val fiber = entries.sumOf { it.entry.fiber }
        val zone = java.time.ZoneId.systemDefault()
        return buildString {
            append("Day: ").append(day).append(if (day == LocalDate.now()) " (today)" else "")
            append(", local time now: ").append(java.time.LocalTime.now().withSecond(0).withNano(0)).append('\n')
            val eaten = mapOf(Nutrient.PROTEIN to protein, Nutrient.CARBS to carbs, Nutrient.FAT to fat, Nutrient.FIBER to fiber)
            fun list(value: (Nutrient) -> Int) = tracked.joinToString("") { ", ${it.name.lowercase()} ${value(it)} g" }
            append("Daily goals: ${goals.kcal} kcal").append(list { it.goal(goals) }).append('\n')
            append("Eaten so far: ${n(kcal)} kcal").append(list { n(eaten.getValue(it)) }).append('\n')
            append("Remaining: ${goals.kcal - n(kcal)} kcal").append(list { it.goal(goals) - n(eaten.getValue(it)) }).append('\n')
            burned?.let { append("Energy burned so far (Health Connect): $it kcal\n") }
            if (entries.isEmpty()) append("Meals: none logged yet\n") else {
                append("Meals:\n")
                entries.sortedBy { it.entry.timestamp }.forEach { e ->
                    val time = java.time.Instant.ofEpochMilli(e.entry.timestamp).atZone(zone).toLocalTime().withSecond(0).withNano(0)
                    append("- $time ${e.entry.meal.name.lowercase()}: ")
                    append(e.items.joinToString("; ") { i -> "${i.name}${i.grams?.let { g -> " ${n(g)} g" } ?: ""} ${n(i.kcal)} kcal" })
                    append('\n')
                }
            }
        }
    }

    fun previousDay() = container.selectedDate.update { it.minusDays(1) }

    fun nextDay() = container.selectedDate.update { if (it < LocalDate.now()) it.plusDays(1) else it }

    companion object {
        /** Longest tail of a conversation sent to the model (starts with a question: the new one is last). */
        private const val MAX_SENT_MESSAGES = 11

        private const val ASK_SYSTEM = "You are a friendly, practical nutrition coach inside a calorie tracking app. " +
            "Answer the user's question in at most 5 short sentences, using the day data given. " +
            "If asked how much of a food to eat, calculate concrete amounts in grams from the remaining calories and macros and typical nutrition values of that food, and name your assumptions briefly. " +
            "No medical advice, no tables, plain text."

        val Factory = viewModelFactory {
            initializer { TodayViewModel(container()) }
        }
    }
}
