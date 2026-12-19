package de.mox.foodlog.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

enum class Meal { BREAKFAST, LUNCH, DINNER, SNACK }

@Entity(tableName = "food_entry", indices = [Index("timestamp"), Index("uuid", unique = true)])
data class FoodEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val meal: Meal,
    val description: String,
    val photoPath: String? = null,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
    val syncedAt: Long? = null,
    /** Stable cross-device id used as the cloud document id. */
    val uuid: String = UUID.randomUUID().toString(),
    /** Last local or remote modification; the newer one wins when two devices disagree. */
    val updatedAt: Long = 0,
    /** True while this version has not been confirmed by the cloud yet. */
    val dirty: Boolean = true,
)

/** Remembers a deleted entry so the deletion can be uploaded and older cloud copies are not resurrected. */
@Entity(tableName = "tombstone")
data class Tombstone(
    @PrimaryKey val uuid: String,
    val deletedAt: Long,
    val dirty: Boolean = true,
)

@Entity(
    tableName = "food_item",
    foreignKeys = [
        ForeignKey(
            entity = FoodEntry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("entryId")],
)
data class FoodItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val name: String,
    val grams: Double? = null,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
)

@Entity(tableName = "food_template", indices = [Index("nameKey", unique = true)])
data class FoodTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameKey: String,
    val name: String,
    val grams: Double? = null,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
    val useCount: Int = 1,
    val lastUsed: Long,
    /** Sum of the time of day (minutes) of every use; divided by [useCount] it gives the usual time. */
    val minuteSum: Int = 0,
)

/** A saved combination of several items (e.g. a usual breakfast) that can be logged with one tap. */
@Entity(tableName = "food_dish", indices = [Index("nameKey", unique = true)])
data class FoodDish(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameKey: String,
    val name: String,
    /** JSON list of the items, see [de.mox.foodlog.data.sync.ItemPayload]. */
    val itemsJson: String,
    val kcal: Double,
    val useCount: Int = 1,
    val lastUsed: Long,
    val minuteSum: Int = 0,
)

/** A food or dish the user starred; [itemsJson] holds the editable standard portion (list of ItemPayload). */
@Entity(tableName = "food_favorite", indices = [Index("nameKey", unique = true)])
data class FoodFavorite(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameKey: String,
    val name: String,
    val itemsJson: String,
    val kcal: Double,
    /** Last edit; the newer copy wins when two devices disagree. */
    val updatedAt: Long,
)
