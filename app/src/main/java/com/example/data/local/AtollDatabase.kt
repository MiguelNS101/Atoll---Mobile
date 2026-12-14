package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

fun createPartialUniqueIndexes(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE UNIQUE INDEX IF NOT EXISTS idx_bookmarks_canonical
        ON bookmarks(canonical_url)
        WHERE deleted_at IS NULL
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE UNIQUE INDEX IF NOT EXISTS idx_island_tabs_unique
        ON island_tabs(island_id, canonical_url)
        WHERE deleted_at IS NULL
        """.trimIndent(),
    )
}

object AtollDatabaseCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        createPartialUniqueIndexes(db)
    }
}

@Database(
    entities = [
        IslandEntity::class,
        IslandTabEntity::class,
        BookmarkEntity::class,
        SyncOutboxEntity::class,
        SyncStateEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AtollDatabase : RoomDatabase() {
    abstract fun islandDao(): IslandDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        private const val DATABASE_NAME = "atoll_v2.db"

        fun create(context: Context): AtollDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AtollDatabase::class.java,
                DATABASE_NAME,
            )
                .addCallback(AtollDatabaseCallback)
                .build()
    }
}
