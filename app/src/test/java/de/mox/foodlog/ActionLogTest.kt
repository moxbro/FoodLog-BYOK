package de.mox.foodlog

import de.mox.foodlog.data.db.EntryWithItems
import de.mox.foodlog.data.db.FoodEntry
import de.mox.foodlog.data.db.FoodItem
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.repo.ActionLog
import de.mox.foodlog.data.repo.ActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ActionLogTest {
    private fun log() = ActionLog(File.createTempFile("actions", ".json").also { it.delete() })

    private fun meal(id: Long, desc: String, grams: Double = 100.0, kcal: Double = 150.0) = EntryWithItems(
        FoodEntry(id = id, timestamp = 1_000, meal = Meal.LUNCH, description = desc, kcal = kcal, carbs = 1.0, protein = 2.0, fat = 3.0, fiber = 4.0),
        listOf(FoodItem(entryId = id, name = "Skyr", grams = grams, kcal = kcal, carbs = 1.0, protein = 2.0, fat = 3.0, fiber = 4.0)),
    )

    @Test fun newMealIsRecordedAsCreated() {
        val l = log()
        l.recordSave(null, meal(1, "Skyr"), now = 10)
        val a = l.actions.value.single()
        assertEquals(ActionType.CREATED, a.type)
        assertEquals(1L, a.entryId)
        assertNull(a.before)
    }

    @Test fun changedMealKeepsTheEarlierStateAndAnUnchangedSaveIsIgnored() {
        val l = log()
        l.recordSave(meal(1, "Skyr", grams = 100.0), meal(1, "Skyr", grams = 100.0), now = 10)
        assertEquals(0, l.actions.value.size)
        l.recordSave(meal(1, "Skyr", grams = 100.0), meal(1, "Skyr", grams = 150.0, kcal = 225.0), now = 20)
        val a = l.actions.value.single()
        assertEquals(ActionType.UPDATED, a.type)
        assertEquals(100.0, a.before!!.items.single().grams!!, 1e-9)
        assertEquals(225.0, a.kcal, 1e-9)
    }

    @Test fun deletionKeepsTheMealAndOnlyTheLastFiveAreKept() {
        val l = log()
        l.recordDelete(meal(9, "Weg"), now = 1)
        assertNotNull(l.actions.value.single().before)
        (2L..8L).forEach { l.recordSave(null, meal(it, "M$it"), now = it) }
        assertEquals(5, l.actions.value.size)
        assertEquals(8L, l.actions.value.first().at)
        l.remove(8L)
        assertEquals(listOf(7L, 6L, 5L, 4L), l.actions.value.map { it.at })
    }
}
