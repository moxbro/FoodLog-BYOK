package de.mox.foodlog.data.repo

import android.util.AtomicFile
import de.mox.foodlog.data.db.EntryWithItems
import de.mox.foodlog.data.db.Meal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SnapshotItem(
    val name: String, val grams: Double?, val kcal: Double, val carbs: Double, val protein: Double, val fat: Double, val fiber: Double,
)

/** A meal as it was, enough to put it back. */
@Serializable
data class MealSnapshot(
    val timestamp: Long, val meal: String, val description: String, val photoPath: String?, val items: List<SnapshotItem>,
) {
    fun toDraft(id: Long): EntryDraft = EntryDraft(
        id = id, timestamp = timestamp, meal = Meal.valueOf(meal), title = description,
        photoPath = photoPath?.takeIf { File(it).exists() },
        items = items.map { DraftItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) },
    )

    companion object {
        fun of(e: EntryWithItems) = MealSnapshot(
            e.entry.timestamp, e.entry.meal.name, e.entry.description, e.entry.photoPath,
            e.items.map { SnapshotItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) },
        )
    }
}

enum class ActionType { CREATED, UPDATED, DELETED }

/** One saved, changed or deleted meal. [before] is the state to go back to for a change or a deletion. */
@Serializable
data class LoggedAction(
    val at: Long, val type: ActionType, val entryId: Long, val description: String, val kcal: Double, val before: MealSnapshot? = null,
)

/** The last [MAX] actions on meals, kept in a small file so they can be undone. */
class ActionLog(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _actions = MutableStateFlow(read())
    val actions: StateFlow<List<LoggedAction>> = _actions

    /** Notes a save: new meal, a real change of an existing one, or nothing when it was saved unchanged. */
    fun recordSave(before: EntryWithItems?, after: EntryWithItems?, now: Long = System.currentTimeMillis()) {
        if (after == null) return
        val action = when {
            before == null -> LoggedAction(now, ActionType.CREATED, after.entry.id, after.entry.description, after.entry.kcal)
            MealSnapshot.of(before) != MealSnapshot.of(after) ->
                LoggedAction(now, ActionType.UPDATED, after.entry.id, after.entry.description, after.entry.kcal, MealSnapshot.of(before))
            else -> return
        }
        add(action)
    }

    fun recordDelete(before: EntryWithItems?, now: Long = System.currentTimeMillis()) {
        before ?: return
        add(LoggedAction(now, ActionType.DELETED, before.entry.id, before.entry.description, before.entry.kcal, MealSnapshot.of(before)))
    }

    fun remove(at: Long) = write(_actions.value.filterNot { it.at == at })

    private fun add(action: LoggedAction) = write((listOf(action) + _actions.value).take(MAX))

    private fun write(list: List<LoggedAction>) {
        runCatching {
            val atomic = AtomicFile(file)
            val out = atomic.startWrite()
            try {
                out.write(json.encodeToString(ListSerializer(LoggedAction.serializer()), list).toByteArray())
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }
        _actions.value = list
    }

    private fun read(): List<LoggedAction> = runCatching {
        json.decodeFromString(ListSerializer(LoggedAction.serializer()), file.readText()).take(MAX)
    }.getOrDefault(emptyList())

    companion object { const val MAX = 5 }
}
