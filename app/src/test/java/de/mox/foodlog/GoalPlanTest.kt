package de.mox.foodlog

import de.mox.foodlog.data.goals.GoalPlan
import de.mox.foodlog.data.goals.GoalProfile
import de.mox.foodlog.data.settings.NutritionGoals
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoalPlanTest {
    private val legacy = NutritionGoals(kcal = 2000, carbs = 250, protein = 100, fat = 70, fiber = 30)
    private val today = LocalDate.of(2026, 12, 15) // Tuesday
    private fun profile(id: String, name: String, kcal: Int) = GoalProfile(id, name, "flame", "#ffffff", kcal, 300, 120, 70, 30)

    private fun plan(): GoalPlan = GoalPlan.fromGoals(legacy)
        .upsert(profile("rest", "Ruhetag", 2700), 10)
        .upsert(profile("power", "Krafttag", 3000), 11)
        .upsert(profile("run", "Lauftag", 3000), 12)

    @Test fun anOldInstallBecomesOneDefaultProfile() {
        val p = GoalPlan.fromGoals(legacy)
        assertEquals(1, p.profiles.size)
        assertEquals(legacy, p.goalsFor(today, NutritionGoals()))
        assertEquals(GoalPlan.STANDARD_ID, p.defaultProfile()?.id)
    }

    @Test fun theFirstProfileStaysTheDefaultUntilAnotherIsChosen() {
        assertEquals(GoalPlan.STANDARD_ID, plan().defaultProfile()?.id)
        assertEquals("rest", plan().setDefault("rest", 20).defaultProfile()?.id)
    }

    @Test fun aDayBeatsTheWeekdayPlanWhichBeatsTheDefault() {
        val p = plan().setDefault("rest", 20).setWeekday(2, "power", 21) // Tuesday
        assertEquals("power", p.profileFor(today)?.id)
        assertEquals("rest", p.profileFor(today.plusDays(1))?.id) // Wednesday: default
        val q = p.setDay(today, "run", 22)
        assertEquals("run", q.profileFor(today)?.id)
        assertEquals(GoalPlan.Source.DAY, q.sourceFor(today))
        assertEquals(GoalPlan.Source.WEEKDAY, p.sourceFor(today))
        assertEquals(GoalPlan.Source.DEFAULT, p.sourceFor(today.plusDays(1)))
        // clearing a day returns it to the weekday plan
        assertEquals("power", q.setDay(today, null, 23).profileFor(today)?.id)
    }

    @Test fun unknownIdsAreIgnored() {
        val p = plan()
        assertEquals(p, p.setDefault("nope", 5))
        assertEquals(p, p.setDay(today, "nope", 5))
        assertEquals(p, p.setWeekday(9, "run", 5))
    }

    @Test fun deletingAProfileFallsBackAndTheLastOneStays() {
        val p = plan().setDefault("run", 20).setDay(today, "power", 21).remove("power", 30)
        assertEquals("run", p.profileFor(today)?.id) // the day pointed to the deleted profile
        assertTrue(p.removed.containsKey("power"))
        val q = p.remove("run", 31)
        assertEquals(GoalPlan.STANDARD_ID.let { setOf(it, "rest") }.contains(q.default.id), true)
        var single = GoalPlan.fromGoals(legacy)
        assertEquals(single, single.remove(GoalPlan.STANDARD_ID, 1))
    }

    @Test fun mergeTakesTheNewerSideForEverything() {
        val a = plan().setDefault("rest", 100).setDay(today, "run", 100)
        val b = plan().setDefault("power", 200).setDay(today, "power", 90).upsert(profile("rest", "Ruhetag neu", 2650), 150)
        val m = a.merge(b, today)
        assertEquals("power", m.default.id)                       // 200 beats 100
        assertEquals("run", m.days[today.toString()]?.id)         // 100 beats 90
        assertEquals("Ruhetag neu", m.profile("rest")?.name)      // 150 beats 10
    }

    @Test fun aDeletionReachesTheOtherDeviceButNotAnEditMadeAfterIt() {
        val a = plan().remove("run", 100)
        val b = plan()
        assertEquals(null, a.merge(b, today).profile("run"))
        assertEquals(null, b.merge(a, today).profile("run"))
        val editedLater = plan().upsert(profile("run", "Lauftag 2", 3100), 200)
        assertEquals("Lauftag 2", a.merge(editedLater, today).profile("run")?.name)
    }

    @Test fun mergeIsTheSameInBothDirections() {
        val a = plan().setWeekday(1, "power", 40).setDay(today, "run", 41)
        val b = plan().setWeekday(1, "rest", 50).setDay(today.plusDays(1), "power", 51).remove("rest", 60)
        assertEquals(a.merge(b, today), b.merge(a, today))
    }

    @Test fun oldDayChoicesAreDroppedOnMerge() {
        val old = LocalDate.of(2023, 1, 1)
        val m = plan().setDay(old, "run", 5).merge(plan(), today)
        assertNull(m.days[old.toString()])
    }

    @Test fun twoFreshInstallsDoNotCreateTwoStandardProfiles() {
        val m = GoalPlan.fromGoals(legacy).merge(GoalPlan.fromGoals(legacy.copy(kcal = 2500)), today)
        assertEquals(1, m.profiles.size)
    }

    @Test fun serializationRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val p = plan().setWeekday(3, "run", 70).setDay(today, "rest", 71)
        assertEquals(p, json.decodeFromString<GoalPlan>(json.encodeToString(p)))
    }

    @Test fun theSamplePlanOfTheWebAppReadsTheSame() {
        // the same JSON as in the web test (web/public/app.js writes this wire format)
        val raw = """{"profiles":[{"id":"p-standard","name":"Standard","icon":"flame","color":"#4ADE80","kcal":2000,"carbs":250,"protein":100,"fat":70,"fiber":30,"at":0},{"id":"run","name":"Lauftag","icon":"activity","color":"#ffc857","kcal":3000,"carbs":430,"protein":130,"fat":75,"fiber":33,"at":12}],"removed":{"old":99},"default":{"id":"p-standard","at":0},"weekdays":{"2":{"id":"run","at":20}},"days":{"2026-12-15":{"id":null,"at":30}}}"""
        val p = Json { ignoreUnknownKeys = true; encodeDefaults = true }.decodeFromString<GoalPlan>(raw)
        assertEquals("run", p.profileFor(today)?.id)                   // Tuesday: weekday plan; the day entry without a profile is ignored
        assertEquals("p-standard", p.profileFor(today.plusDays(1))?.id) // Wednesday: default
        assertEquals(3000, p.goalsFor(today, legacy).kcal)
        assertEquals(99L, p.removed["old"])
    }
}
