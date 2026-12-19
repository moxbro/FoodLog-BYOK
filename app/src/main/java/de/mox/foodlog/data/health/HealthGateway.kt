package de.mox.foodlog.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import de.mox.foodlog.data.db.FoodEntry
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.settings.Nutrient
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

enum class HealthStatus { AVAILABLE, NEEDS_UPDATE, UNAVAILABLE }

/** Where the shown "burned" number comes from: Health Connect's day totals and the apps that wrote them. */
data class BurnBreakdown(
    val total: Double?,
    val active: Double?,
    /** Package name of the writing app -> kcal of its total-energy records on that day. */
    val sources: List<Pair<String, Double>>,
    val untilNow: Boolean,
)

/**
 * Resting energy derived from the day totals (total minus active) and the day's expected end total.
 * For today the resting rate so far is extended to midnight; for past days the day is already complete.
 */
data class BurnProjection(val basalSoFar: Double, val basalPerDay: Double, val dayTotal: Double, val untilNow: Boolean)

fun projectBurn(b: BurnBreakdown, now: LocalTime = LocalTime.now()): BurnProjection? {
    val total = b.total?.takeIf { it > 0 } ?: return null
    val active = b.active ?: return null
    val basalSoFar = (total - active).coerceAtLeast(0.0)
    if (!b.untilNow) return BurnProjection(basalSoFar, basalSoFar, total, untilNow = false)
    val minutes = now.toSecondOfDay() / 60.0
    // In the first hour the rate is too noisy to extend to the whole day.
    if (minutes < 60 || basalSoFar <= 0) return null
    val perMinute = basalSoFar / minutes
    return BurnProjection(basalSoFar, perMinute * 1440, total + perMinute * (1440 - minutes), untilNow = true)
}

/** Thin wrapper around Health Connect: nutrition records out, burned energy in. */
class HealthGateway(private val context: Context) {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    val writePermissions: Set<String> =
        setOf(HealthPermission.getWritePermission(NutritionRecord::class))

    val burnPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
    )

    val allPermissions: Set<String> = writePermissions + burnPermissions

    fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NEEDS_UPDATE
        else -> HealthStatus.UNAVAILABLE
    }

    suspend fun grantedPermissions(): Set<String> =
        if (status() == HealthStatus.AVAILABLE) client.permissionController.getGrantedPermissions() else emptySet()

    /** Writes (or replaces, via the client record id) the entry as a nutrition record. */
    suspend fun upsert(entry: FoodEntry, hidden: Set<Nutrient> = emptySet()) {
        val start = Instant.ofEpochMilli(entry.timestamp)
        val end = start.plusSeconds(60)
        val zone = ZoneId.systemDefault().rules
        val record = NutritionRecord(
            startTime = start,
            startZoneOffset = zone.getOffset(start),
            endTime = end,
            endZoneOffset = zone.getOffset(end),
            energy = Energy.kilocalories(entry.kcal),
            protein = Mass.grams(entry.protein).takeIf { Nutrient.PROTEIN !in hidden },
            totalCarbohydrate = Mass.grams(entry.carbs).takeIf { Nutrient.CARBS !in hidden },
            totalFat = Mass.grams(entry.fat).takeIf { Nutrient.FAT !in hidden },
            dietaryFiber = Mass.grams(entry.fiber).takeIf { Nutrient.FIBER !in hidden },
            name = entry.description,
            mealType = entry.meal.toHealthMealType(),
            metadata = Metadata.manualEntry(
                clientRecordId = clientRecordId(entry.id),
                clientRecordVersion = System.currentTimeMillis(),
            ),
        )
        client.insertRecords(listOf(record))
    }

    suspend fun delete(entryId: Long) {
        client.deleteRecords(
            NutritionRecord::class,
            recordIdsList = emptyList(),
            clientRecordIdsList = listOf(clientRecordId(entryId)),
        )
    }

    private fun dayRange(date: LocalDate): Pair<TimeRangeFilter, Boolean> {
        val start = LocalDateTime.of(date, java.time.LocalTime.MIN)
        val endOfDay = LocalDateTime.of(date.plusDays(1), java.time.LocalTime.MIN)
        val now = LocalDateTime.now()
        // For today only count up to now, so records that run into the rest of the day cannot add energy that has not been burned yet.
        val untilNow = now.isBefore(endOfDay)
        return TimeRangeFilter.between(start, if (untilNow) now else endOfDay) to untilNow
    }

    /** Energy burned on [date] (total preferred, active as fallback); null if unavailable. */
    suspend fun burnedKcal(date: LocalDate): Double? {
        val b = burnBreakdown(date, withSources = false)
        return (b.total?.takeIf { it > 0 } ?: b.active?.takeIf { it > 0 })
    }

    /** Day totals as Health Connect aggregates them (de-duplicated across apps) plus a per-app sum for transparency. */
    suspend fun burnBreakdown(date: LocalDate, withSources: Boolean = true): BurnBreakdown {
        val (range, untilNow) = dayRange(date)
        val result = client.aggregate(
            AggregateRequest(
                metrics = setOf(
                    TotalCaloriesBurnedRecord.ENERGY_TOTAL,
                    ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                ),
                timeRangeFilter = range,
            ),
        )
        val sources = if (!withSources) emptyList() else runCatching {
            val sums = linkedMapOf<String, Double>()
            var token: String? = null
            do {
                val page = client.readRecords(
                    ReadRecordsRequest(TotalCaloriesBurnedRecord::class, range, pageSize = 500, pageToken = token),
                )
                page.records.forEach {
                    sums.merge(it.metadata.dataOrigin.packageName, it.energy.inKilocalories, Double::plus)
                }
                token = page.pageToken
            } while (token != null)
            sums.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }.getOrDefault(emptyList())
        return BurnBreakdown(
            total = result[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
            active = result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
            sources = sources,
            untilNow = untilNow,
        )
    }

    /** Debug helper: writes a day total of burned energy so the secondary ring can be tested. */
    suspend fun insertTestBurn(kcal: Double = 2350.0) {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now().atStartOfDay(zone).toInstant()
        val end = Instant.now()
        client.insertRecords(
            listOf(
                TotalCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = zone.rules.getOffset(start),
                    endTime = end,
                    endZoneOffset = zone.rules.getOffset(end),
                    energy = Energy.kilocalories(kcal),
                    metadata = Metadata.manualEntry(),
                ),
                ActiveCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = zone.rules.getOffset(start),
                    endTime = end,
                    endZoneOffset = zone.rules.getOffset(end),
                    energy = Energy.kilocalories(kcal * 0.2),
                    metadata = Metadata.manualEntry(),
                ),
            ),
        )
    }

    companion object {
        fun clientRecordId(entryId: Long) = "foodlog-$entryId"

        private fun Meal.toHealthMealType(): Int = when (this) {
            Meal.BREAKFAST -> MealType.MEAL_TYPE_BREAKFAST
            Meal.LUNCH -> MealType.MEAL_TYPE_LUNCH
            Meal.DINNER -> MealType.MEAL_TYPE_DINNER
            Meal.SNACK -> MealType.MEAL_TYPE_SNACK
        }
    }
}
