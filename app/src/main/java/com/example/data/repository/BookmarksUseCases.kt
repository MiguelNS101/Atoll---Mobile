package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Bookmark
import com.example.core.SmartCategorizer
import com.example.core.SmartRulesConfig
import com.example.core.SyncEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.toDomain
import com.example.data.local.toEntity

class BookmarksUseCases(
    private val database: AtollDatabase,
    private val outboxRepository: OutboxRepository,
    private val rules: SmartRulesConfig,
) {
    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()

    fun sanitizeFolderPath(raw: String?): String {
        val segments = raw.orEmpty()
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (segments.isEmpty()) rules.defaultFolder else segments.joinToString("/")
    }

    fun normalizeAndCapTags(rawTags: List<String>): List<String> {
        val result = LinkedHashSet<String>()
        for (raw in rawTags) {
            if (result.size >= rules.limits.maxTagsPerBookmark) break
            val normalized = SmartCategorizer.normalizeTag(raw)
            if (normalized.isNotEmpty()) {
                result.add(normalized)
            }
        }
        return result.toList()
    }

    suspend fun updateBookmark(
        bookmarkId: String,
        title: String? = null,
        folderPath: String? = null,
        tags: List<String>? = null,
        notes: String? = null,
        isFavorite: Boolean? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Bookmark? {
        val existing = bookmarkDao.getById(bookmarkId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null

        val updated = existing.copy(
            title = title?.trim()?.ifEmpty { existing.title } ?: existing.title,
            folderPath = if (folderPath != null) sanitizeFolderPath(folderPath) else existing.folderPath,
            tags = if (tags != null) normalizeAndCapTags(tags) else existing.tags,
            notes = notes ?: existing.notes,
            isFavorite = isFavorite ?: existing.isFavorite,
            updatedAt = nowMs,
        )
        return outboxRepository.upsertBookmark(updated, nowMs = nowMs)
    }

    suspend fun toggleFavorite(
        bookmarkId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Bookmark? {
        val existing = bookmarkDao.getById(bookmarkId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null
        return updateBookmark(
            bookmarkId = bookmarkId,
            isFavorite = !existing.isFavorite,
            nowMs = nowMs,
        )
    }

    suspend fun deleteBookmark(
        bookmarkId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = outboxRepository.softDeleteEntity(
        entityType = SyncEntityType.BOOKMARK.wireValue,
        entityId = bookmarkId,
        nowMs = nowMs,
    )

    suspend fun batchDeleteBookmarks(
        bookmarkIds: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val uniqueIds = bookmarkIds.distinct()
        if (uniqueIds.isEmpty()) return 0

        return database.withTransaction {
            val active = bookmarkDao.getByIds(uniqueIds).filter { it.deletedAt == null }
            if (active.isEmpty()) return@withTransaction 0

            val tombstones = active.map { entity ->
                entity.copy(
                    updatedAt = nowMs,
                    deletedAt = nowMs,
                )
            }
            val outboxEntries = active.map { entity ->
                SyncOutboxEntity(
                    entityType = SyncEntityType.BOOKMARK.wireValue,
                    entityId = entity.id,
                    updatedAt = nowMs,
                )
            }
            bookmarkDao.upsertAll(tombstones)
            syncOutboxDao.upsertAll(outboxEntries)
            tombstones.size
        }
    }

    suspend fun batchMoveBookmarks(
        bookmarkIds: List<String>,
        targetFolderPath: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val uniqueIds = bookmarkIds.distinct()
        if (uniqueIds.isEmpty()) return 0
        val sanitizedFolder = sanitizeFolderPath(targetFolderPath)

        return database.withTransaction {
            val active = bookmarkDao.getByIds(uniqueIds).filter { it.deletedAt == null }
            if (active.isEmpty()) return@withTransaction 0

            val moved = active.map { entity ->
                entity.copy(
                    folderPath = sanitizedFolder,
                    updatedAt = nowMs,
                )
            }
            val outboxEntries = active.map { entity ->
                SyncOutboxEntity(
                    entityType = SyncEntityType.BOOKMARK.wireValue,
                    entityId = entity.id,
                    updatedAt = nowMs,
                )
            }
            bookmarkDao.upsertAll(moved)
            syncOutboxDao.upsertAll(outboxEntries)
            moved.size
        }
    }

    suspend fun batchAddTagsToBookmarks(
        bookmarkIds: List<String>,
        extraTags: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val uniqueIds = bookmarkIds.distinct()
        val cleanedExtra = normalizeAndCapTags(extraTags)
        if (uniqueIds.isEmpty() || cleanedExtra.isEmpty()) return 0

        return database.withTransaction {
            val active = bookmarkDao.getByIds(uniqueIds).filter { it.deletedAt == null }
            if (active.isEmpty()) return@withTransaction 0

            val updatedEntities = active.map { entity ->
                val domain = entity.toDomain()
                val mergedTags = normalizeAndCapTags(domain.tags + cleanedExtra)
                domain.copy(
                    tags = mergedTags,
                    updatedAt = nowMs,
                ).toEntity()
            }
            val outboxEntries = active.map { entity ->
                SyncOutboxEntity(
                    entityType = SyncEntityType.BOOKMARK.wireValue,
                    entityId = entity.id,
                    updatedAt = nowMs,
                )
            }
            bookmarkDao.upsertAll(updatedEntities)
            syncOutboxDao.upsertAll(outboxEntries)
            updatedEntities.size
        }
    }
}
