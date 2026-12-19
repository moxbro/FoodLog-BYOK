package de.mox.foodlog.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FoodEntry::class, FoodItem::class, FoodTemplate::class, FoodDish::class, Tombstone::class, FoodFavorite::class],
    version = 5,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun entries(): FoodEntryDao
    abstract fun items(): FoodItemDao
    abstract fun templates(): FoodTemplateDao
    abstract fun dishes(): FoodDishDao
    abstract fun tombstones(): TombstoneDao
    abstract fun favorites(): FoodFavoriteDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "foodlog.db")
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}

/** v3 adds cross-device sync ids; existing meals keep all their data and are queued for the first upload. */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE food_entry ADD COLUMN uuid TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE food_entry ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE food_entry ADD COLUMN dirty INTEGER NOT NULL DEFAULT 1")
        db.execSQL("UPDATE food_entry SET uuid = lower(hex(randomblob(16))), updatedAt = timestamp")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_food_entry_uuid ON food_entry (uuid)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS tombstone (uuid TEXT NOT NULL, deletedAt INTEGER NOT NULL, " +
                "dirty INTEGER NOT NULL, PRIMARY KEY(uuid))",
        )
    }
}

/** v4 adds the usual time of day to frequent foods and saved dishes. All existing data is kept. */
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE food_template ADD COLUMN minuteSum INTEGER NOT NULL DEFAULT 0")
        // Best guess for existing rows: every use happened at the time of the last use (local time).
        db.execSQL(
            "UPDATE food_template SET minuteSum = useCount * (" +
                "CAST(strftime('%H', lastUsed / 1000, 'unixepoch', 'localtime') AS INTEGER) * 60 + " +
                "CAST(strftime('%M', lastUsed / 1000, 'unixepoch', 'localtime') AS INTEGER))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS food_dish (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "nameKey TEXT NOT NULL, name TEXT NOT NULL, itemsJson TEXT NOT NULL, kcal REAL NOT NULL, " +
                "useCount INTEGER NOT NULL, lastUsed INTEGER NOT NULL, minuteSum INTEGER NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_food_dish_nameKey ON food_dish (nameKey)")
    }
}

/** v5 adds starred favorites; nothing existing is touched. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS food_favorite (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "nameKey TEXT NOT NULL, name TEXT NOT NULL, itemsJson TEXT NOT NULL, kcal REAL NOT NULL, " +
                "updatedAt INTEGER NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_food_favorite_nameKey ON food_favorite (nameKey)")
    }
}
