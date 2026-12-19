package de.mox.foodlog.ui.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.data.goals.GoalPlan
import de.mox.foodlog.data.goals.GoalProfile
import de.mox.foodlog.ui.container
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/** The goal profiles: choosing the goals of a day, editing profiles, the default and the weekly plan. */
class GoalsViewModel(private val container: de.mox.foodlog.AppContainer) : ViewModel() {
    val plan: StateFlow<GoalPlan> = container.settings.goalPlan
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalPlan())

    private fun change(transform: (GoalPlan, Long) -> GoalPlan) {
        viewModelScope.launch { container.settings.updatePlan { transform(it, System.currentTimeMillis()) } }
    }

    /** [id] null returns the day to the weekly plan or the default. */
    fun pickDay(date: LocalDate, id: String?) = change { p, now -> p.setDay(date, id, now) }

    fun save(profile: GoalProfile) = change { p, now -> p.upsert(profile, now) }

    fun delete(id: String) = change { p, now -> p.remove(id, now) }

    fun setDefault(id: String) = change { p, now -> p.setDefault(id, now) }

    /** The plan of the current week: a choice for one date of this week (also clears an old, endless weekday plan). */
    fun setWeekDay(date: LocalDate, id: String?) = change { p, now -> p.setDay(date, id, now).setWeekday(date.dayOfWeek.value, null, now) }

    fun duplicate(id: String, name: String) = change { p, now -> p.duplicate(id, UUID.randomUUID().toString(), name, now) }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()

        val Factory = viewModelFactory {
            initializer { GoalsViewModel(container()) }
        }
    }
}
