package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Bookmark
import com.example.core.Island
import com.example.core.IslandTab
import com.example.core.SyncEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class OutboxEntityRef(
    val entityType: SyncEntityType,
    val entityId: String,
)

/**
 * Transactional local repository enforcing the architectural invariant that every
 * user-initiated mutation writes both the entity table and `sync_outbox` atomically.
 */
class OutboxRepository(
    private val database: AtollDatabase,
    private val onMutation: (() -> Unit)? = null,
    private val onEntitiesMutated: ((List<OutboxEntityRef>) -> Unit)? = null,
) {
    private val islandDao = database.islandDao()
    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()

    fun notifyMutatedEntities(refs: List<OutboxEntityRef>) {
        if (refs.isEmpty()) return
        onMutation?.invoke()
        onEntitiesMutated?.invoke(refs)
    }

    fun observeActiveIslands(): Flow<List<Island>> =
        islandDao.observeActiveIslands().map { list -> list.map { it.toDomain() } }

    fun observeActiveIslandCount(): Flow<Int> =
        islandDao.observeActiveIslands().map { it.size }

    fun observeAllActiveTabs(): Flow<List<IslandTab>> =
        islandDao.observeAllActiveTabs().map { list -> list.map { it.toDomain() } }

    fun observeActiveBookmarks(): Flow<List<Bookmark>> =
        bookmarkDao.observeActiveBookmarks().map { list -> list.map { it.toDomain() } }

    fun observeActiveBookmarkCount(): Flow<Int> =
        bookmarkDao.observeActiveCount()

    fun observePendingCategorizationCount(): Flow<Int> =
        bookmarkDao.observePendingCategorizationCount()

    fun observeOutboxCount(): Flow<Int> =
        syncOutboxDao.observeCount()

    suspend fun findActiveBookmarkByCanonicalUrl(canonicalUrl: String): Bookmark? =
        bookmarkDao.findActiveByCanonicalUrl(canonicalUrl)?.toDomain()

    suspend fun upsertIsland(
        island: Island,
        nowMs: Long = System.currentTimeMillis(),
    ): Island = database.withTransaction {
        val updated = island.copy(updatedAt = nowMs)
        islandDao.upsertIsland(updated.toEntity())
        syncOutboxDao.upsert(
            SyncOutboxEntity(
                entityType = SyncEntityType.ISLAND.wireValue,
                entityId = updated.id,
                updatedAt = nowMs,
            ),
        )
        updated
    }.also { saved ->
        notifyMutatedEntities(listOf(OutboxEntityRef(SyncEntityType.ISLAND, saved.id)))
    }

    suspend fun upsertIslandTab(
        tab: IslandTab,
        nowMs: Long = System.currentTimeMillis(),
    ): IslandTab = database.withTransaction {
        val updated = tab.copy(updatedAt = nowMs)
        islandDao.upsertTab(updated.toEntity())
        syncOutboxDao.upsert(
            SyncOutboxEntity(
                entityType = SyncEntityType.ISLAND_TAB.wireValue,
                entityId = updated.id,
                updatedAt = nowMs,
            ),
        )
        updated
    }.also { saved ->
        notifyMutatedEntities(listOf(OutboxEntityRef(SyncEntityType.ISLAND_TAB, saved.id)))
    }

    suspend fun upsertBookmark(
        bookmark: Bookmark,
        nowMs: Long = System.currentTimeMillis(),
    ): Bookmark = database.withTransaction {
        val updated = bookmark.copy(updatedAt = nowMs)
        bookmarkDao.upsert(updated.toEntity())
        syncOutboxDao.upsert(
            SyncOutboxEntity(
                entityType = SyncEntityType.BOOKMARK.wireValue,
                entityId = updated.id,
                updatedAt = nowMs,
            ),
        )
        updated
    }.also { saved ->
        notifyMutatedEntities(listOf(OutboxEntityRef(SyncEntityType.BOOKMARK, saved.id)))
    }

    suspend fun softDeleteEntity(
        entityType: String,
        entityId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val mutatedRefs = mutableListOf<OutboxEntityRef>()
        val deleted = database.withTransaction {
            when (entityType) {
                SyncEntityType.ISLAND.wireValue -> {
                    val existing = islandDao.getIslandById(entityId) ?: return@withTransaction false
                    if (existing.deletedAt != null) return@withTransaction false

                    islandDao.upsertIsland(
                        existing.copy(
                            updatedAt = nowMs,
                            deletedAt = nowMs,
                        ),
                    )
                    val outboxEntries = mutableListOf(
                        SyncOutboxEntity(
                            entityType = SyncEntityType.ISLAND.wireValue,
                            entityId = existing.id,
                            updatedAt = nowMs,
                        ),
                    )
                    mutatedRefs += OutboxEntityRef(SyncEntityType.ISLAND, existing.id)

                    val activeTabs = islandDao.getActiveTabsByIsland(entityId)
                    if (activeTabs.isNotEmpty()) {
                        val deletedTabs = activeTabs.map { tab ->
                            outboxEntries += SyncOutboxEntity(
                                entityType = SyncEntityType.ISLAND_TAB.wireValue,
                                entityId = tab.id,
                                updatedAt = nowMs,
                            )
                            mutatedRefs += OutboxEntityRef(SyncEntityType.ISLAND_TAB, tab.id)
                            tab.copy(
                                updatedAt = nowMs,
                                deletedAt = nowMs,
                            )
                        }
                        islandDao.upsertTabs(deletedTabs)
                    }

                    syncOutboxDao.upsertAll(outboxEntries)
                    true
                }

                SyncEntityType.ISLAND_TAB.wireValue -> {
                    val existing = islandDao.getTabById(entityId) ?: return@withTransaction false
                    if (existing.deletedAt != null) return@withTransaction false

                    islandDao.upsertTab(
                        existing.copy(
                            updatedAt = nowMs,
                            deletedAt = nowMs,
                        ),
                    )
                    syncOutboxDao.upsert(
                        SyncOutboxEntity(
                            entityType = SyncEntityType.ISLAND_TAB.wireValue,
                            entityId = existing.id,
                            updatedAt = nowMs,
                        ),
                    )
                    mutatedRefs += OutboxEntityRef(SyncEntityType.ISLAND_TAB, existing.id)
                    true
                }

                SyncEntityType.BOOKMARK.wireValue -> {
                    val existing = bookmarkDao.getById(entityId) ?: return@withTransaction false
                    if (existing.deletedAt != null) return@withTransaction false

                    bookmarkDao.upsert(
                        existing.copy(
                            updatedAt = nowMs,
                            deletedAt = nowMs,
                        ),
                    )
                    syncOutboxDao.upsert(
                        SyncOutboxEntity(
                            entityType = SyncEntityType.BOOKMARK.wireValue,
                            entityId = existing.id,
                            updatedAt = nowMs,
                        ),
                    )
                    mutatedRefs += OutboxEntityRef(SyncEntityType.BOOKMARK, existing.id)
                    true
                }

                else -> false
            }
        }
        if (deleted && mutatedRefs.isNotEmpty()) {
            notifyMutatedEntities(mutatedRefs)
        }
        return deleted
    }
}
