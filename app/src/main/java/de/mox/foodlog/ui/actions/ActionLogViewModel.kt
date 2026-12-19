package de.mox.foodlog.ui.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.mox.foodlog.AppContainer
import de.mox.foodlog.data.repo.ActionType
import de.mox.foodlog.data.repo.LoggedAction
import de.mox.foodlog.ui.container
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ActionLogViewModel(private val container: AppContainer) : ViewModel() {
    val actions: StateFlow<List<LoggedAction>> = container.actions.actions

    /** Puts the meal back as it was before the action; [onResult] gets false when that is no longer possible. */
    fun undo(action: LoggedAction, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val foods = container.foods
            val ok = when (action.type) {
                ActionType.CREATED -> if (foods.get(action.entryId) == null) false else {
                    foods.delete(action.entryId)
                    container.appScope.launch { container.healthSync.remove(action.entryId) }
                    true
                }
                ActionType.UPDATED -> {
                    val before = action.before
                    if (before == null || foods.get(action.entryId) == null) false else {
                        foods.save(before.toDraft(action.entryId))
                        container.appScope.launch { container.healthSync.push(action.entryId) }
                        true
                    }
                }
                // A deleted meal comes back as a new one: its old id and cloud entry stay deleted.
                ActionType.DELETED -> action.before?.let { before ->
                    val id = foods.save(before.toDraft(0))
                    container.appScope.launch { container.healthSync.push(id) }
                    true
                } ?: false
            }
            container.actions.remove(action.at)
            onResult(ok)
        }
    }

    companion object {
        val Factory = viewModelFactory { initializer { ActionLogViewModel(container()) } }
    }
}
