package de.mox.foodlog.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class EntryWithItems(
    @Embedded val entry: FoodEntry,
    @Relation(parentColumn = "id", entityColumn = "entryId") val items: List<FoodItem>,
)

@Dao
interface FoodEntryDao {
    @Insert
    suspend fun insert(entry: FoodEntry): Long

    @Update
    suspend fun update(entry: FoodEntry)

    @Query("DELETE FROM food_entry WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM food_entry WHERE id = :id")
    suspend fun get(id: Long): FoodEntry?

    @Transaction
    @Query("SELECT * FROM food_entry WHERE id = :id")
    suspend fun getWithItems(id: Long): EntryWithItems?

    @Transaction
    @Query("SELECT * FROM food_entry WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp")
    fun observeWithItems(from: Long, to: Long): Flow<List<EntryWithItems>>

    @Query("SELECT * FROM food_entry WHERE syncedAt IS NULL ORDER BY timestamp")
    suspend fun unsynced(): List<FoodEntry>

    @Query("UPDATE food_entry SET syncedAt = :at WHERE id = :id")
    suspend fun markSynced(id: Long, at: Long?)

    @Query("UPDATE food_entry SET syncedAt = NULL")
    suspend fun clearSyncState()

    @Query("SELECT * FROM food_entry WHERE uuid = :uuid")
    suspend fun byUuid(uuid: String): FoodEntry?

    @Query("SELECT * FROM food_entry WHERE dirty = 1")
    suspend fun dirtyEntries(): List<FoodEntry>

    @Query("UPDATE food_entry SET dirty = 0 WHERE uuid = :uuid AND updatedAt = :updatedAt")
    suspend fun markPushed(uuid: String, updatedAt: Long)

    @Query("UPDATE food_entry SET dirty = 1")
    suspend fun markAllDirty()
}

@Dao
interface TombstoneDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsert(tombstone: Tombstone)

    @Query("SELECT * FROM tombstone WHERE uuid = :uuid")
    suspend fun get(uuid: String): Tombstone?

    @Query("SELECT * FROM tombstone WHERE dirty = 1")
    suspend fun dirty(): List<Tombstone>

    @Query("UPDATE tombstone SET dirty = 0 WHERE uuid = :uuid AND deletedAt = :deletedAt")
    suspend fun markPushed(uuid: String, deletedAt: Long)

    @Query("DELETE FROM tombstone WHERE uuid = :uuid")
    suspend fun remove(uuid: String)

    @Query("UPDATE tombstone SET dirty = 1")
    suspend fun markAllDirty()
}

@Dao
interface FoodItemDao {
    @Insert
    suspend fun insertAll(items: List<FoodItem>)

    @Query("DELETE FROM food_item WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: Long)
}

@Dao
interface FoodTemplateDao {
    @Insert
    suspend fun insert(template: FoodTemplate): Long

    @Update
    suspend fun update(template: FoodTemplate)

    @Query("SELECT * FROM food_template WHERE nameKey = :key")
    suspend fun byKey(key: String): FoodTemplate?

    @Query("SELECT * FROM food_template ORDER BY useCount DESC, lastUsed DESC LIMIT :limit")
    fun observeTop(limit: Int): Flow<List<FoodTemplate>>

    @Query("SELECT * FROM food_template")
    suspend fun all(): List<FoodTemplate>

    @Query("DELETE FROM food_template WHERE nameKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("SELECT nameKey FROM food_template WHERE (useCount <= 1 AND lastUsed < :onceBefore) OR (useCount > 1 AND lastUsed < :repeatedBefore)")
    suspend fun staleKeys(onceBefore: Long, repeatedBefore: Long): List<String>

    @Query("SELECT * FROM food_template WHERE id = :id")
    suspend fun get(id: Long): FoodTemplate?

    @Query("DELETE FROM food_template WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM food_template WHERE (useCount <= 1 AND lastUsed < :onceBefore) OR (useCount > 1 AND lastUsed < :repeatedBefore)")
    suspend fun deleteStale(onceBefore: Long, repeatedBefore: Long): Int
}

@Dao
interface FoodDishDao {
    @Insert
    suspend fun insert(dish: FoodDish): Long

    @Update
    suspend fun update(dish: FoodDish)

    @Query("SELECT * FROM food_dish WHERE nameKey = :key")
    suspend fun byKey(key: String): FoodDish?

    @Query("SELECT * FROM food_dish ORDER BY useCount DESC, lastUsed DESC LIMIT :limit")
    fun observeTop(limit: Int): Flow<List<FoodDish>>

    @Query("DELETE FROM food_dish WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM food_dish")
    suspend fun all(): List<FoodDish>

    @Query("DELETE FROM food_dish WHERE nameKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("SELECT nameKey FROM food_dish WHERE (useCount <= 1 AND lastUsed < :onceBefore) OR (useCount > 1 AND lastUsed < :repeatedBefore)")
    suspend fun staleKeys(onceBefore: Long, repeatedBefore: Long): List<String>

    @Query("DELETE FROM food_dish WHERE (useCount <= 1 AND lastUsed < :onceBefore) OR (useCount > 1 AND lastUsed < :repeatedBefore)")
    suspend fun deleteStale(onceBefore: Long, repeatedBefore: Long): Int
}

@Dao
interface FoodFavoriteDao {
    @Insert
    suspend fun insert(favorite: FoodFavorite): Long

    @Update
    suspend fun update(favorite: FoodFavorite)

    @Query("SELECT * FROM food_favorite ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FoodFavorite>>

    @Query("SELECT * FROM food_favorite")
    suspend fun all(): List<FoodFavorite>

    @Query("SELECT * FROM food_favorite WHERE nameKey = :key")
    suspend fun byKey(key: String): FoodFavorite?

    @Query("DELETE FROM food_favorite WHERE nameKey = :key")
    suspend fun deleteByKey(key: String)
}
