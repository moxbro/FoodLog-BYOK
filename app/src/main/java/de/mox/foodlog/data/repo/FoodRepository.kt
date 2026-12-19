package de.mox.foodlog.data.repo

import de.mox.foodlog.util.NameMatch
import androidx.room.withTransaction
import de.mox.foodlog.data.db.AppDatabase
import de.mox.foodlog.data.db.EntryWithItems
import de.mox.foodlog.data.db.FoodEntry
import de.mox.foodlog.data.db.FoodItem
import de.mox.foodlog.data.db.FoodDish
import de.mox.foodlog.data.db.FoodFavorite
import de.mox.foodlog.data.db.FoodTemplate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import de.mox.foodlog.data.sync.ItemPayload
import de.mox.foodlog.data.db.Meal
import de.mox.foodlog.data.db.Tombstone
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

data class DraftItem(
    val name: String,
    val grams: Double?,
    val kcal: Double,
    val carbs: Double,
    val protein: Double,
    val fat: Double,
    val fiber: Double,
)

data class EntryDraft(
    val id: Long = 0,
    val timestamp: Long,
    val meal: Meal,
    val title: String,
    val photoPath: String?,
    val items: List<DraftItem>,
)

/** Remembers which frequent foods were removed (key -> time), so syncing does not bring them back. */
class FrequentRemovals(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("frequent_removed", android.content.Context.MODE_PRIVATE)
    fun all(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
    fun mark(key: String, at: Long) { if (at > prefs.getLong(key, 0)) prefs.edit().putLong(key, at).apply() }
}

class FoodRepository(private val db: AppDatabase, private val removals: FrequentRemovals? = null) {
    private val entries = db.entries()
    private val items = db.items()
    private val templates = db.templates()
    private val dishes = db.dishes()
    private val favoriteDao = db.favorites()
    private val tombstones = db.tombstones()

    private val _localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits whenever a meal was saved or deleted on this device, so the cloud sync can upload it. */
    val localChanges: SharedFlow<Unit> = _localChanges.asSharedFlow()

    fun observeDay(date: LocalDate): Flow<List<EntryWithItems>> = observeRange(date, date)

    fun observeRange(from: LocalDate, toInclusive: LocalDate): Flow<List<EntryWithItems>> {
        val zone = ZoneId.systemDefault()
        return entries.observeWithItems(
            from.atStartOfDay(zone).toInstant().toEpochMilli(),
            toInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    suspend fun get(id: Long): EntryWithItems? = entries.getWithItems(id)

    /** Frequent single foods and saved dishes, ordered for the given time of day. */
    fun frequent(
        limit: Int,
        query: String = "",
        minuteOfDay: () -> Int = { currentMinute() },
    ): Flow<List<FrequentFood>> =
        combine(templates.observeTop(500), dishes.observeTop(200)) { t, d ->
            FrequentRanking.rank(
                t.map { FrequentFood.Single(it) } + d.mapNotNull { dish ->
                    runCatching { Json.decodeFromString<List<ItemPayload>>(dish.itemsJson) }.getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { items -> FrequentFood.Dish(dish, items.map { DraftItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) }) }
                },
                minuteOfDay(), limit, query,
            )
        }

    // ---- favorites ---------------------------------------------------------------------------------

    /** Starred foods with how often each was eaten; [query] keeps names containing it or close misspellings of it. */
    fun favorites(query: String = ""): Flow<List<FrequentFood.Favorite>> =
        combine(favoriteDao.observeAll(), templates.observeTop(500), dishes.observeTop(200)) { all, t, d ->
            val uses = HashMap<String, Int>()
            t.forEach { uses[it.nameKey] = maxOf(uses[it.nameKey] ?: 0, it.useCount) }
            d.forEach { uses[it.nameKey] = maxOf(uses[it.nameKey] ?: 0, it.useCount) }
            val q = query.trim()
            all.mapNotNull { fav -> NameMatch.penalty(fav.name, q)?.let { fav to it } }.sortedBy { it.second }.map { it.first }.mapNotNull { fav ->
                runCatching { Json.decodeFromString<List<ItemPayload>>(fav.itemsJson) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { items -> FrequentFood.Favorite(fav, items.map { DraftItem(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) }, uses[fav.nameKey] ?: 0) }
            }
        }

    /** Name keys of all favorites, to show the filled star in the frequent list. */
    fun favoriteKeys(): Flow<Set<String>> = favoriteDao.observeAll().map { all -> all.map { it.nameKey }.toSet() }

    /** Creates or edits a favorite; [oldKey] is its previous key when it was renamed. */
    suspend fun saveFavorite(name: String, items: List<DraftItem>, oldKey: String? = null, now: Long = System.currentTimeMillis()) {
        val key = templateKey(name)
        if (key.isEmpty() || items.isEmpty()) return
        db.withTransaction {
            if (oldKey != null && oldKey != key) {
                removals?.mark("f:$oldKey", now)
                favoriteDao.deleteByKey(oldKey)
            }
            val json = Json.encodeToString(items.map { ItemPayload(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) })
            val existing = favoriteDao.byKey(key)
            val fav = FoodFavorite(id = existing?.id ?: 0, nameKey = key, name = name.trim(), itemsJson = json, kcal = items.sumOf { it.kcal }, updatedAt = now)
            if (existing == null) favoriteDao.insert(fav) else favoriteDao.update(fav)
        }
        _localChanges.tryEmit(Unit)
    }

    suspend fun removeFavorite(key: String, now: Long = System.currentTimeMillis()) {
        removals?.mark("f:$key", now)
        favoriteDao.deleteByKey(key)
        _localChanges.tryEmit(Unit)
    }

    /** Drops foods eaten once and not within 30 days, and foods eaten repeatedly but not within 90 days. */
    suspend fun cleanUpFrequent(now: Long = System.currentTimeMillis()): Int {
        val day = 24L * 60 * 60 * 1000
        val onceBefore = now - 30 * day
        val repeatedBefore = now - 90 * day
        templates.staleKeys(onceBefore, repeatedBefore).forEach { removals?.mark("t:$it", now) }
        dishes.staleKeys(onceBefore, repeatedBefore).forEach { removals?.mark("d:$it", now) }
        val n = templates.deleteStale(onceBefore, repeatedBefore) + dishes.deleteStale(onceBefore, repeatedBefore)
        if (n > 0) _localChanges.tryEmit(Unit)
        return n
    }

    // ---- frequent foods in the cloud -------------------------------------------------------------

    suspend fun frequentPayload(): de.mox.foodlog.data.sync.FrequentPayload {
        val t = templates.all().sortedBy { it.nameKey }.map {
            de.mox.foodlog.data.sync.TemplatePayload(it.nameKey, it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber, it.useCount, it.lastUsed, it.minuteSum)
        }
        val d = dishes.all().sortedBy { it.nameKey }.mapNotNull { dish ->
            runCatching { Json.decodeFromString<List<ItemPayload>>(dish.itemsJson) }.getOrNull()?.let {
                de.mox.foodlog.data.sync.DishPayload(dish.nameKey, dish.name, it, dish.kcal, dish.useCount, dish.lastUsed, dish.minuteSum)
            }
        }
        return de.mox.foodlog.data.sync.FrequentPayload(
            templates = t, dishes = d, removed = (removals?.all() ?: emptyMap()).toSortedMap(),
            favorites = favoriteDao.all().sortedBy { it.nameKey }.mapNotNull { fav ->
                runCatching { Json.decodeFromString<List<ItemPayload>>(fav.itemsJson) }.getOrNull()?.let {
                    de.mox.foodlog.data.sync.FavoritePayload(fav.nameKey, fav.name, it, fav.updatedAt)
                }
            },
        )
    }

    /** Merges the cloud copy into the local lists: union, newer data wins, counts take the larger value, removals are honoured. */
    suspend fun mergeFrequent(remote: de.mox.foodlog.data.sync.FrequentPayload) = db.withTransaction {
        remote.removed.forEach { (k, ts) -> removals?.mark(k, ts) }
        val removed = removals?.all() ?: remote.removed
        for ((k, ts) in removed) {
            val key = k.substring(2)
            if (k.startsWith("t:")) templates.byKey(key)?.takeIf { it.lastUsed <= ts }?.let { templates.deleteByKey(key) }
            if (k.startsWith("d:")) dishes.byKey(key)?.takeIf { it.lastUsed <= ts }?.let { dishes.deleteByKey(key) }
            if (k.startsWith("f:")) favoriteDao.byKey(key)?.takeIf { it.updatedAt <= ts }?.let { favoriteDao.deleteByKey(key) }
        }
        for (r in remote.favorites) {
            if ((removed["f:${r.key}"] ?: -1) >= r.updatedAt) continue
            val l = favoriteDao.byKey(r.key)
            val json = Json.encodeToString(r.items)
            if (l == null) {
                favoriteDao.insert(FoodFavorite(nameKey = r.key, name = r.name, itemsJson = json, kcal = r.items.sumOf { it.kcal }, updatedAt = r.updatedAt))
            } else if (r.updatedAt > l.updatedAt) {
                favoriteDao.update(l.copy(name = r.name, itemsJson = json, kcal = r.items.sumOf { it.kcal }, updatedAt = r.updatedAt))
            }
        }
        for (r in remote.templates) {
            if ((removed["t:${r.key}"] ?: -1) >= r.lastUsed) continue
            val l = templates.byKey(r.key)
            if (l == null) {
                templates.insert(FoodTemplate(nameKey = r.key, name = r.name, grams = r.grams, kcal = r.kcal, carbs = r.carbs, protein = r.protein, fat = r.fat, fiber = r.fiber, useCount = r.useCount, lastUsed = r.lastUsed, minuteSum = r.minuteSum))
            } else {
                val useRemoteData = r.lastUsed > l.lastUsed
                val remoteHasMoreUses = r.useCount > l.useCount
                templates.update(
                    (if (useRemoteData) l.copy(name = r.name, grams = r.grams, kcal = r.kcal, carbs = r.carbs, protein = r.protein, fat = r.fat, fiber = r.fiber) else l).copy(
                        useCount = maxOf(l.useCount, r.useCount),
                        lastUsed = maxOf(l.lastUsed, r.lastUsed),
                        minuteSum = if (remoteHasMoreUses) r.minuteSum else l.minuteSum,
                    ),
                )
            }
        }
        for (r in remote.dishes) {
            if ((removed["d:${r.key}"] ?: -1) >= r.lastUsed) continue
            val l = dishes.byKey(r.key)
            val json = Json.encodeToString(r.items)
            if (l == null) {
                dishes.insert(FoodDish(nameKey = r.key, name = r.name, itemsJson = json, kcal = r.kcal, useCount = r.useCount, lastUsed = r.lastUsed, minuteSum = r.minuteSum))
            } else {
                val useRemoteData = r.lastUsed > l.lastUsed
                dishes.update(
                    (if (useRemoteData) l.copy(name = r.name, itemsJson = json, kcal = r.kcal) else l).copy(
                        useCount = maxOf(l.useCount, r.useCount),
                        lastUsed = maxOf(l.lastUsed, r.lastUsed),
                        minuteSum = if (r.useCount > l.useCount) r.minuteSum else l.minuteSum,
                    ),
                )
            }
        }
    }

    /** Remembers [items] as one dish; saving the same name again replaces the dish. */
    suspend fun saveDish(name: String, items: List<DraftItem>, minuteOfDay: Int, now: Long = System.currentTimeMillis()) {
        val key = templateKey(name)
        if (key.isEmpty() || items.isEmpty()) return
        val json = Json.encodeToString(items.map { ItemPayload(it.name, it.grams, it.kcal, it.carbs, it.protein, it.fat, it.fiber) })
        val existing = dishes.byKey(key)
        val kcal = items.sumOf { it.kcal }
        if (existing == null) {
            dishes.insert(FoodDish(nameKey = key, name = name.trim(), itemsJson = json, kcal = kcal, lastUsed = now, minuteSum = minuteOfDay))
        } else {
            dishes.update(existing.copy(name = name.trim(), itemsJson = json, kcal = kcal, lastUsed = now))
        }
        _localChanges.tryEmit(Unit)
    }

    suspend fun useDish(id: Long, minuteOfDay: Int, now: Long = System.currentTimeMillis()) {
        val d = dishes.observeTop(1000).first().firstOrNull { it.id == id } ?: return
        dishes.update(d.copy(useCount = d.useCount + 1, lastUsed = now, minuteSum = d.minuteSum + minuteOfDay))
        _localChanges.tryEmit(Unit)
    }

    suspend fun removeDish(id: Long) {
        dishes.observeTop(1000).first().firstOrNull { it.id == id }?.let { removals?.mark("d:${it.nameKey}", System.currentTimeMillis()) }
        dishes.delete(id)
        _localChanges.tryEmit(Unit)
    }

    suspend fun unsynced(): List<FoodEntry> = entries.unsynced()

    suspend fun markSynced(id: Long, at: Long?) = entries.markSynced(id, at)

    suspend fun clearSyncState() = entries.clearSyncState()

    /** Inserts or updates an entry together with its items; returns the entry id. */
    suspend fun save(draft: EntryDraft, now: Long = System.currentTimeMillis()): Long = db.withTransaction {
        val isNew = draft.id == 0L
        val existing = if (isNew) null else entries.get(draft.id)
        val entry = FoodEntry(
            id = draft.id,
            uuid = existing?.uuid ?: java.util.UUID.randomUUID().toString(),
            updatedAt = now,
            dirty = true,
            timestamp = draft.timestamp,
            meal = draft.meal,
            description = draft.title.ifBlank { draft.items.joinToString(", ") { it.name } },
            photoPath = draft.photoPath,
            kcal = draft.items.sumOf { it.kcal },
            carbs = draft.items.sumOf { it.carbs },
            protein = draft.items.sumOf { it.protein },
            fat = draft.items.sumOf { it.fat },
            fiber = draft.items.sumOf { it.fiber },
            syncedAt = null,
        )
        val id = if (isNew) entries.insert(entry) else {
            entries.update(entry)
            items.deleteForEntry(entry.id)
            entry.id
        }
        items.insertAll(
            draft.items.map {
                FoodItem(
                    entryId = id, name = it.name, grams = it.grams, kcal = it.kcal,
                    carbs = it.carbs, protein = it.protein, fat = it.fat, fiber = it.fiber,
                )
            },
        )
        val minute = java.time.Instant.ofEpochMilli(draft.timestamp).atZone(ZoneId.systemDefault()).toLocalTime().let { it.hour * 60 + it.minute }
        draft.items.forEach { rememberTemplate(it, now, minute, bump = isNew) }
        _localChanges.tryEmit(Unit)
        id
    }

    suspend fun delete(id: Long, now: Long = System.currentTimeMillis()) {
        db.withTransaction {
            entries.get(id)?.let { tombstones.upsert(Tombstone(it.uuid, now, dirty = true)) }
            entries.delete(id)
        }
        _localChanges.tryEmit(Unit)
    }

    // ---- cloud sync -------------------------------------------------------------------------

    suspend fun dirtyEntries(): List<EntryWithItems> = entries.dirtyEntries().mapNotNull { entries.getWithItems(it.id) }

    suspend fun dirtyTombstones(): List<Tombstone> = tombstones.dirty()

    suspend fun markPushed(uuid: String, updatedAt: Long) = entries.markPushed(uuid, updatedAt)

    suspend fun markTombstonePushed(uuid: String, deletedAt: Long) = tombstones.markPushed(uuid, deletedAt)

    /** Queues everything for upload again, e.g. after signing in with a different account. */
    suspend fun markAllDirty() {
        entries.markAllDirty()
        tombstones.markAllDirty()
    }

    /**
     * Applies an entry that came from the cloud. Returns the local id when something changed,
     * or null when the local copy is newer or the entry was deleted here later.
     */
    suspend fun applyRemote(uuid: String, updatedAt: Long, draft: EntryDraft): Long? = db.withTransaction {
        val existing = entries.byUuid(uuid)
        if (existing != null && existing.updatedAt >= updatedAt) return@withTransaction null
        val tomb = tombstones.get(uuid)
        if (tomb != null && tomb.deletedAt >= updatedAt) return@withTransaction null
        if (tomb != null) tombstones.remove(uuid)
        val entry = FoodEntry(
            id = existing?.id ?: 0,
            uuid = uuid,
            updatedAt = updatedAt,
            dirty = false,
            timestamp = draft.timestamp,
            meal = draft.meal,
            description = draft.title,
            photoPath = existing?.photoPath,
            kcal = draft.items.sumOf { it.kcal },
            carbs = draft.items.sumOf { it.carbs },
            protein = draft.items.sumOf { it.protein },
            fat = draft.items.sumOf { it.fat },
            fiber = draft.items.sumOf { it.fiber },
            syncedAt = null,
        )
        val id = if (existing == null) entries.insert(entry) else {
            entries.update(entry)
            items.deleteForEntry(existing.id)
            existing.id
        }
        items.insertAll(
            draft.items.map {
                FoodItem(
                    entryId = id, name = it.name, grams = it.grams, kcal = it.kcal,
                    carbs = it.carbs, protein = it.protein, fat = it.fat, fiber = it.fiber,
                )
            },
        )
        id
    }

    /** Applies a deletion from the cloud; returns the removed local id, or null if nothing was removed. */
    suspend fun applyRemoteDelete(uuid: String, deletedAt: Long): Long? = db.withTransaction {
        val existing = entries.byUuid(uuid)
        val tomb = tombstones.get(uuid)
        if (tomb == null || tomb.deletedAt < deletedAt) tombstones.upsert(Tombstone(uuid, deletedAt, dirty = false))
        if (existing == null || existing.updatedAt > deletedAt) return@withTransaction null
        entries.delete(existing.id)
        existing.id
    }

    suspend fun removeTemplate(id: Long) {
        templates.get(id)?.let { removals?.mark("t:${it.nameKey}", System.currentTimeMillis()) }
        templates.delete(id)
        _localChanges.tryEmit(Unit)
    }

    private suspend fun rememberTemplate(item: DraftItem, now: Long, minute: Int, bump: Boolean) {
        val key = templateKey(item.name)
        if (key.isEmpty()) return
        val existing = templates.byKey(key)
        if (existing == null) {
            templates.insert(
                FoodTemplate(
                    nameKey = key, name = item.name.trim(), grams = item.grams, kcal = item.kcal,
                    carbs = item.carbs, protein = item.protein, fat = item.fat, fiber = item.fiber,
                    useCount = 1, lastUsed = now, minuteSum = minute,
                ),
            )
        } else {
            templates.update(
                existing.copy(
                    grams = item.grams, kcal = item.kcal, carbs = item.carbs, protein = item.protein,
                    fat = item.fat, fiber = item.fiber, lastUsed = now,
                    useCount = if (bump) existing.useCount + 1 else existing.useCount,
                    minuteSum = if (bump) existing.minuteSum + minute else existing.minuteSum,
                ),
            )
        }
    }

    companion object {
        fun currentMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

        fun templateKey(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), " ")
    }
}
