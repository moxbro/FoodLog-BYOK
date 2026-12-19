package de.mox.foodlog.data.goals

import de.mox.foodlog.data.settings.NutritionGoals
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * One set of daily goals with a name, a symbol and a colour (for example "Lauftag"). [at] is the time of its last change
 * and decides which copy wins when two devices changed it. Must stay in sync with the goal plan in web/public/app.js.
 */
@Serializable
data class GoalProfile(
    val id: String,
    val name: String,
    val icon: String = "flame",
    val color: String = "#4ADE80",
    val kcal: Int,
    val carbs: Int,
    val protein: Int,
    val fat: Int,
    val fiber: Int,
    val at: Long = 0,
) {
    fun goals() = NutritionGoals(kcal = kcal, carbs = carbs, protein = protein, fat = fat, fiber = fiber)
    fun withGoals(g: NutritionGoals, now: Long) = copy(kcal = g.kcal, carbs = g.carbs, protein = g.protein, fat = g.fat, fiber = g.fiber, at = now)
}

/** A choice of a profile id (null = "none, fall back") with the time it was made. */
@Serializable
data class Stamped(val id: String? = null, val at: Long = 0)

/**
 * Any number of goal profiles, one of them the default, optionally one per weekday and optionally one for single days.
 * Which goals apply to a date: the profile chosen for that day, else the one planned for its weekday, else the default.
 */
@Serializable
data class GoalPlan(
    val profiles: List<GoalProfile> = emptyList(),
    /** Ids of deleted profiles with the time of deletion, so a deletion also reaches the other devices. */
    val removed: Map<String, Long> = emptyMap(),
    val default: Stamped = Stamped(),
    /** Weekday number (Monday = 1 … Sunday = 7) to profile. */
    val weekdays: Map<String, Stamped> = emptyMap(),
    /** ISO date to profile, only for days that differ from the weekday plan or the default. */
    val days: Map<String, Stamped> = emptyMap(),
) {
    fun profile(id: String?): GoalProfile? = id?.let { i -> profiles.firstOrNull { it.id == i } }

    fun defaultProfile(): GoalProfile? = profile(default.id) ?: profiles.firstOrNull()

    /** The profile that applies on [date]; null only while there are no profiles at all. */
    fun profileFor(date: LocalDate): GoalProfile? =
        profile(days[date.toString()]?.id)
            ?: profile(weekdays[date.dayOfWeek.value.toString()]?.id)
            ?: defaultProfile()

    fun goalsFor(date: LocalDate, fallback: NutritionGoals): NutritionGoals = profileFor(date)?.goals() ?: fallback

    /** Where the profile of [date] comes from, to show it differently in the UI. */
    fun sourceFor(date: LocalDate): Source = when {
        profile(days[date.toString()]?.id) != null -> Source.DAY
        profile(weekdays[date.dayOfWeek.value.toString()]?.id) != null -> Source.WEEKDAY
        else -> Source.DEFAULT
    }

    enum class Source { DAY, WEEKDAY, DEFAULT }

    // ---- changes: each stamps what it touches with [now] ----------------------------------------------------

    /** Adds the profile or replaces the one with the same id. */
    fun upsert(profile: GoalProfile, now: Long): GoalPlan {
        val p = profile.copy(at = now)
        val list = if (profiles.any { it.id == p.id }) profiles.map { if (it.id == p.id) p else it } else profiles + p
        val dflt = if (default.id == null || profile(default.id) == null && list.none { it.id == default.id }) Stamped(p.id, now) else default
        return copy(profiles = list, removed = removed - p.id, default = dflt)
    }

    /** Deletes a profile; the last one cannot be deleted. Days and weekdays that pointed to it fall back to the default. */
    fun remove(id: String, now: Long): GoalPlan {
        if (profiles.size <= 1 || profiles.none { it.id == id }) return this
        val list = profiles.filter { it.id != id }
        val dflt = if (default.id == id) Stamped(list.first().id, now) else default
        return copy(profiles = list, removed = removed + (id to now), default = dflt)
    }

    fun setDefault(id: String, now: Long): GoalPlan = if (profile(id) == null) this else copy(default = Stamped(id, now))

    /** [dayOfWeek] is 1 (Monday) to 7 (Sunday); [id] null removes the plan for that weekday. */
    fun setWeekday(dayOfWeek: Int, id: String?, now: Long): GoalPlan =
        if (dayOfWeek !in 1..7 || (id != null && profile(id) == null)) this else copy(weekdays = weekdays + (dayOfWeek.toString() to Stamped(id, now)))

    /** [id] null returns the day to the weekday plan or the default. */
    fun setDay(date: LocalDate, id: String?, now: Long): GoalPlan =
        if (id != null && profile(id) == null) this else copy(days = days + (date.toString() to Stamped(id, now)))

    fun duplicate(id: String, newId: String, newName: String, now: Long): GoalPlan {
        val src = profile(id) ?: return this
        return upsert(src.copy(id = newId, name = newName), now).let { if (it.default.id == newId && default.id != null) it.copy(default = default) else it }
    }

    // ---- sync -----------------------------------------------------------------------------------------------

    /**
     * Combines two copies: a profile, the default, a weekday or a day is taken from the side that changed it later, a deleted
     * profile stays deleted unless it was changed after the deletion, and old day choices are dropped.
     */
    fun merge(other: GoalPlan, today: LocalDate = LocalDate.now()): GoalPlan {
        val byId = LinkedHashMap<String, GoalProfile>()
        for (p in profiles + other.profiles) {
            val old = byId[p.id]
            if (old == null || p.at > old.at) byId[p.id] = p
        }
        val gone = HashMap<String, Long>(removed)
        for ((id, at) in other.removed) if (at > (gone[id] ?: 0)) gone[id] = at
        gone.forEach { (id, at) -> byId[id]?.let { if (it.at <= at) byId.remove(id) } }
        val kept = gone.filterKeys { id -> byId.containsKey(id).not() }
        val list = byId.values.toList()
        fun newer(a: Stamped?, b: Stamped?): Stamped? = if (a == null) b else if (b == null) a else if (b.at > a.at) b else a
        var dflt = newer(default.takeIf { it.id != null || it.at > 0 }, other.default.takeIf { it.id != null || it.at > 0 }) ?: Stamped()
        if (list.isNotEmpty() && list.none { it.id == dflt.id }) dflt = Stamped(list.first().id, dflt.at)
        fun mergeMaps(a: Map<String, Stamped>, b: Map<String, Stamped>): Map<String, Stamped> {
            val out = HashMap(a)
            for ((k, v) in b) out[k] = newer(out[k], v) ?: v
            return out
        }
        val limit = today.minusDays(MAX_DAY_AGE_DAYS).toString()
        val daysMerged = mergeMaps(days, other.days).filterKeys { it >= limit }
        return GoalPlan(list, kept, dflt, mergeMaps(weekdays, other.weekdays), daysMerged)
    }

    companion object {
        const val MAX_DAY_AGE_DAYS = 800L
        const val STANDARD_ID = "p-standard"

        /** The plan of someone who had only one set of goals so far: one profile, the default. The same on every device. */
        fun fromGoals(goals: NutritionGoals, name: String = "Standard") = GoalPlan(
            profiles = listOf(GoalProfile(STANDARD_ID, name, "flame", "#4ADE80", goals.kcal, goals.carbs, goals.protein, goals.fat, goals.fiber, at = 0)),
            default = Stamped(STANDARD_ID, 0),
        )
    }
}
