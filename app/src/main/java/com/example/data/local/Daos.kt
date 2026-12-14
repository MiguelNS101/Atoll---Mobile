package com.example.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface IslandDao {
    @Query("SELECT * FROM islands WHERE deleted_at IS NULL ORDER BY is_pinned DESC, sort_order ASC, created_at ASC")
    fun observeActiveIslands(): Flow<List<IslandEntity>>

    @Query("SELECT * FROM island_tabs WHERE deleted_at IS NULL ORDER BY sort_order ASC")
    fun observeAllActiveTabs(): Flow<List<IslandTabEntity>>

    @Query("SELECT * FROM islands WHERE id = :id LIMIT 1")
    suspend fun getIslandById(id: String): IslandEntity?

    @Query("SELECT * FROM island_tabs WHERE island_id = :islandId AND deleted_at IS NULL ORDER BY sort_order ASC")
    suspend fun getActiveTabsByIsland(islandId: String): List<IslandTabEntity>

    @Query("SELECT * FROM island_tabs WHERE id = :id LIMIT 1")
    suspend fun getTabById(id: String): IslandTabEntity?

    @Query("SELECT * FROM island_tabs WHERE island_id = :islandId AND canonical_url = :canonicalUrl AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveTabByCanonicalUrl(islandId: String, canonicalUrl: String): IslandTabEntity?

    @Query("SELECT MAX(sort_order) FROM islands WHERE deleted_at IS NULL")
    suspend fun getMaxIslandSortOrder(): Int?

    @Query("SELECT MAX(sort_order) FROM island_tabs WHERE island_id = :islandId AND deleted_at IS NULL")
    suspend fun getMaxTabSortOrder(islandId: String): Int?

    @Query("SELECT * FROM islands ORDER BY sort_order ASC, created_at ASC, id ASC")
    suspend fun getAllIslands(): List<IslandEntity>

    @Query("SELECT * FROM island_tabs ORDER BY island_id ASC, sort_order ASC, created_at ASC, id ASC")
    suspend fun getAllTabs(): List<IslandTabEntity>

    @Upsert
    suspend fun upsertIsland(entity: IslandEntity)

    @Upsert
    suspend fun upsertTab(entity: IslandTabEntity)

    @Upsert
    suspend fun upsertIslands(list: List<IslandEntity>)

    @Upsert
    suspend fun upsertTabs(list: List<IslandTabEntity>)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE deleted_at IS NULL ORDER BY is_favorite DESC, created_at DESC")
    fun observeActiveBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT COUNT(*) FROM bookmarks WHERE deleted_at IS NULL")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM bookmarks WHERE deleted_at IS NULL AND (ai_categorized = 0 OR tags_json = '[]')")
    fun observePendingCategorizationCount(): Flow<Int>

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE canonical_url = :canonicalUrl AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveByCanonicalUrl(canonicalUrl: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE deleted_at IS NULL AND (folder_path = :folderPath OR folder_path LIKE :prefixPattern)")
    suspend fun getActiveByFolderPrefix(folderPath: String, prefixPattern: String): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE deleted_at IS NULL ORDER BY is_favorite DESC, created_at DESC")
    suspend fun getAllActive(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks ORDER BY created_at DESC, canonical_url ASC, id ASC")
    suspend fun getAll(): List<BookmarkEntity>

    @Upsert
    suspend fun upsert(entity: BookmarkEntity)

    @Upsert
    suspend fun upsertAll(list: List<BookmarkEntity>)
}

@Dao
interface SyncOutboxDao {
    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM sync_outbox ORDER BY updated_at ASC LIMIT :limit")
    suspend fun getBatch(limit: Int): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE entity_type = :entityType AND entity_id = :entityId LIMIT 1")
    suspend fun getEntry(entityType: String, entityId: String): SyncOutboxEntity?

    @Upsert
    suspend fun upsert(entry: SyncOutboxEntity)

    @Upsert
    suspend fun upsertAll(entries: List<SyncOutboxEntity>)

    @Query("DELETE FROM sync_outbox WHERE entity_type = :entityType AND entity_id = :entityId AND updated_at <= :pushedUpdatedAt")
    suspend fun deleteIfNotNewer(entityType: String, entityId: String, pushedUpdatedAt: Long)
}

@Dao
interface SyncStateDao {
    @Query("SELECT * FROM sync_state WHERE driver_id = :driverId LIMIT 1")
    suspend fun getState(driverId: String): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE driver_id = :driverId LIMIT 1")
    fun observeState(driverId: String): Flow<SyncStateEntity?>

    @Upsert
    suspend fun upsert(state: SyncStateEntity)
}
