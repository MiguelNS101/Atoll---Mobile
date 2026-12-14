package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.AtollJson
import com.example.core.BackupExportV2
import com.example.core.BackupJson
import com.example.core.Bookmark
import com.example.core.Island
import com.example.core.IslandTab
import com.example.core.NetscapeHtml
import com.example.core.SmartCategorizer
import com.example.core.SmartRulesConfig
import com.example.core.SyncEntityType
import com.example.core.UrlNormalizer
import com.example.data.local.AtollDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.IslandEntity
import com.example.data.local.IslandTabEntity
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.toDomain
import com.example.data.local.toEntity

data class SmartOrganizerReport(
    val totalActive: Int,
    val analyzedCount: Int,
    val updatedCount: Int,
    val skippedCount: Int,
)

data class HtmlImportReport(
    val addedCount: Int,
    val mergedCount: Int,
    val skippedInvalid: Int,
)

data class JsonImportReport(
    val sourceVersion: Int,
    val bookmarksAdded: Int,
    val bookmarksMerged: Int,
    val islandsImported: Int,
    val tabsImported: Int,
    val skipped: Int,
)

data class ExportFilePayload(
    val filename: String,
    val mimeType: String,
    val content: String,
    val itemCount: Int,
)

/**
 * Offline-first maintenance workflows: Smart Organizer batch categorization,
 * Netscape HTML import/export, and JSON v2 / legacy NullVault v1 import/export.
 *
 * Every mutation executes inside a single Room transaction and writes matching
 * entries into `sync_outbox`.
 */
class MaintenanceUseCases(
    private val database: AtollDatabase,
    private val rules: SmartRulesConfig,
) {
    private val islandDao = database.islandDao()
    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()

    suspend fun runSmartOrganizer(
        onlyPending: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): SmartOrganizerReport = database.withTransaction {
        val activeBookmarks = bookmarkDao.getAllActive().map { it.toDomain() }
        val totalActive = activeBookmarks.size
        val targets = if (onlyPending) {
            activeBookmarks.filter { !it.aiCategorized || it.tags.isEmpty() }
        } else {
            activeBookmarks
        }
        val analyzedCount = targets.size
        val skippedCount = totalActive - analyzedCount

        val bookmarksToPersist = mutableListOf<BookmarkEntity>()
        val outboxEntries = mutableListOf<SyncOutboxEntity>()

        for (bookmark in targets) {
            val normalized = runCatching {
                UrlNormalizer.normalizeUrl(bookmark.url, rules.trackingParams)
            }.getOrNull() ?: continue

            val categorization = SmartCategorizer.categorizeBookmark(
                normalizedUrl = normalized,
                title = bookmark.title,
                rules = rules,
                currentFolderPath = bookmark.folderPath,
                existingTags = bookmark.tags,
            )

            val hasMaterialChange =
                !bookmark.aiCategorized ||
                    bookmark.folderPath != categorization.folderPath ||
                    bookmark.tags != categorization.tags ||
                    bookmark.url != normalized.url ||
                    bookmark.canonicalUrl != normalized.canonicalUrl ||
                    bookmark.domain != normalized.domain ||
                    bookmark.subdomain != normalized.subdomain

            if (hasMaterialChange) {
                val updated = bookmark.copy(
                    url = normalized.url,
                    canonicalUrl = normalized.canonicalUrl,
                    domain = normalized.domain,
                    subdomain = normalized.subdomain,
                    folderPath = categorization.folderPath,
                    tags = categorization.tags,
                    aiCategorized = true,
                    updatedAt = nowMs,
                )
                bookmarksToPersist += updated.toEntity()
                outboxEntries += SyncOutboxEntity(
                    entityType = SyncEntityType.BOOKMARK.wireValue,
                    entityId = updated.id,
                    updatedAt = nowMs,
                )
            }
        }

        if (bookmarksToPersist.isNotEmpty()) {
            bookmarkDao.upsertAll(bookmarksToPersist)
            syncOutboxDao.upsertAll(outboxEntries)
        }

        SmartOrganizerReport(
            totalActive = totalActive,
            analyzedCount = analyzedCount,
            updatedCount = bookmarksToPersist.size,
            skippedCount = skippedCount,
        )
    }

    suspend fun importNetscapeHtml(
        htmlContent: String,
        nowMs: Long = System.currentTimeMillis(),
    ): HtmlImportReport {
        val parsed = NetscapeHtml.parseNetscapeHtml(
            html = htmlContent,
            rules = rules,
            nowMs = nowMs,
        )

        return database.withTransaction {
            val existingActive = bookmarkDao.getAllActive().map { it.toDomain() }
            val existingById = existingActive.associateBy { it.id }

            val mergeResult = BackupJson.mergeImportedBookmarks(
                existing = existingActive,
                incoming = parsed.bookmarks,
                nowMs = nowMs,
            )

            val changedBookmarks = mergeResult.mergedList.filter { bookmark ->
                bookmark.deletedAt == null && existingById[bookmark.id] != bookmark
            }

            if (changedBookmarks.isNotEmpty()) {
                bookmarkDao.upsertAll(changedBookmarks.map { it.toEntity() })
                syncOutboxDao.upsertAll(
                    changedBookmarks.map { bookmark ->
                        SyncOutboxEntity(
                            entityType = SyncEntityType.BOOKMARK.wireValue,
                            entityId = bookmark.id,
                            updatedAt = bookmark.updatedAt,
                        )
                    },
                )
            }

            HtmlImportReport(
                addedCount = mergeResult.addedCount,
                mergedCount = mergeResult.mergedCount,
                skippedInvalid = parsed.skipped,
            )
        }
    }

    suspend fun importBackupJson(
        jsonContent: String,
        nowMs: Long = System.currentTimeMillis(),
    ): JsonImportReport {
        val parsed = BackupJson.parseBackupJson(
            jsonContent = jsonContent,
            rules = rules,
            nowMs = nowMs,
        )

        return database.withTransaction {
            val outboxEntries = mutableListOf<SyncOutboxEntity>()
            var extraSkipped = 0

            // 1. Merge bookmarks with zero duplicates by canonical_url
            val existingActiveBookmarks = bookmarkDao.getAllActive().map { it.toDomain() }
            val existingBookmarksById = existingActiveBookmarks.associateBy { it.id }
            val bookmarkMerge = BackupJson.mergeImportedBookmarks(
                existing = existingActiveBookmarks,
                incoming = parsed.bookmarks,
                nowMs = nowMs,
            )
            val changedBookmarks = bookmarkMerge.mergedList.filter { bookmark ->
                bookmark.deletedAt == null && existingBookmarksById[bookmark.id] != bookmark
            }
            if (changedBookmarks.isNotEmpty()) {
                bookmarkDao.upsertAll(changedBookmarks.map { it.toEntity() })
                changedBookmarks.forEach { bookmark ->
                    outboxEntries += SyncOutboxEntity(
                        entityType = SyncEntityType.BOOKMARK.wireValue,
                        entityId = bookmark.id,
                        updatedAt = bookmark.updatedAt,
                    )
                }
            }

            // 2. Upsert islands (if id already exists, keep the version with newer updatedAt)
            val currentIslandsById = islandDao.getAllIslands()
                .map { it.toDomain() }
                .associateByTo(LinkedHashMap()) { it.id }
            val islandsToUpsert = LinkedHashMap<String, Island>()

            for (incomingIsland in parsed.islands) {
                val existing = currentIslandsById[incomingIsland.id]
                if (existing == null || incomingIsland.updatedAt > existing.updatedAt) {
                    currentIslandsById[incomingIsland.id] = incomingIsland
                    islandsToUpsert[incomingIsland.id] = incomingIsland
                }
            }

            if (islandsToUpsert.isNotEmpty()) {
                islandDao.upsertIslands(islandsToUpsert.values.map { it.toEntity() })
                islandsToUpsert.values.forEach { island ->
                    outboxEntries += SyncOutboxEntity(
                        entityType = SyncEntityType.ISLAND.wireValue,
                        entityId = island.id,
                        updatedAt = island.updatedAt,
                    )
                }
            }

            // 3. Upsert islandTabs: ignore orphan tabs (missing parent island) and
            //    deduplicate active tabs by (islandId, canonicalUrl)
            val existingTabsById = islandDao.getAllTabs()
                .map { it.toDomain() }
                .associateByTo(LinkedHashMap()) { it.id }
            val activeTabsByKey = LinkedHashMap<Pair<String, String>, IslandTab>()
            for (tab in existingTabsById.values) {
                if (tab.deletedAt == null) {
                    activeTabsByKey[tab.islandId to tab.canonicalUrl] = tab
                }
            }

            val tabsToUpsert = LinkedHashMap<String, IslandTab>()

            for (incomingTab in parsed.islandTabs) {
                val parentIsland = currentIslandsById[incomingTab.islandId]
                if (parentIsland == null || (incomingTab.deletedAt == null && parentIsland.deletedAt != null)) {
                    extraSkipped += 1
                    continue
                }

                val normalized = runCatching {
                    UrlNormalizer.normalizeUrl(incomingTab.url, rules.trackingParams)
                }.getOrNull()
                if (normalized == null) {
                    extraSkipped += 1
                    continue
                }

                val candidate = incomingTab.copy(
                    url = normalized.url,
                    canonicalUrl = normalized.canonicalUrl,
                    domain = normalized.domain,
                )

                if (candidate.deletedAt == null) {
                    val key = candidate.islandId to candidate.canonicalUrl
                    val existingSameCanonical = activeTabsByKey[key]
                    if (existingSameCanonical != null) {
                        if (candidate.updatedAt > existingSameCanonical.updatedAt) {
                            val mergedTab = existingSameCanonical.copy(
                                url = candidate.url,
                                canonicalUrl = candidate.canonicalUrl,
                                title = candidate.title.ifBlank { existingSameCanonical.title },
                                domain = candidate.domain,
                                faviconUrl = candidate.faviconUrl ?: existingSameCanonical.faviconUrl,
                                sortOrder = candidate.sortOrder,
                                isPinned = existingSameCanonical.isPinned || candidate.isPinned,
                                sourceDevice = candidate.sourceDevice,
                                updatedAt = candidate.updatedAt,
                                deletedAt = null,
                            )
                            existingTabsById[mergedTab.id] = mergedTab
                            activeTabsByKey[key] = mergedTab
                            tabsToUpsert[mergedTab.id] = mergedTab
                        }
                    } else {
                        val existingById = existingTabsById[candidate.id]
                        if (existingById == null || candidate.updatedAt > existingById.updatedAt) {
                            existingTabsById[candidate.id] = candidate
                            activeTabsByKey[key] = candidate
                            tabsToUpsert[candidate.id] = candidate
                        }
                    }
                } else {
                    val existingById = existingTabsById[candidate.id]
                    if (existingById == null || candidate.updatedAt > existingById.updatedAt) {
                        existingTabsById[candidate.id] = candidate
                        if (existingById != null && existingById.deletedAt == null) {
                            activeTabsByKey.remove(existingById.islandId to existingById.canonicalUrl)
                        }
                        tabsToUpsert[candidate.id] = candidate
                    }
                }
            }

            if (tabsToUpsert.isNotEmpty()) {
                islandDao.upsertTabs(tabsToUpsert.values.map { it.toEntity() })
                tabsToUpsert.values.forEach { tab ->
                    outboxEntries += SyncOutboxEntity(
                        entityType = SyncEntityType.ISLAND_TAB.wireValue,
                        entityId = tab.id,
                        updatedAt = tab.updatedAt,
                    )
                }
            }

            if (outboxEntries.isNotEmpty()) {
                syncOutboxDao.upsertAll(outboxEntries)
            }

            JsonImportReport(
                sourceVersion = parsed.sourceVersion,
                bookmarksAdded = bookmarkMerge.addedCount,
                bookmarksMerged = bookmarkMerge.mergedCount,
                islandsImported = islandsToUpsert.size,
                tabsImported = tabsToUpsert.size,
                skipped = parsed.skipped + extraSkipped,
            )
        }
    }

    suspend fun exportNetscapeHtml(
        nowMs: Long = System.currentTimeMillis(),
    ): ExportFilePayload {
        val activeBookmarks = bookmarkDao.getAllActive().map { it.toDomain() }
        val html = NetscapeHtml.exportNetscapeHtml(
            bookmarks = activeBookmarks,
            defaultFolder = rules.defaultFolder,
        )
        return ExportFilePayload(
            filename = "atoll_bookmarks_$nowMs.html",
            mimeType = "text/html",
            content = html,
            itemCount = activeBookmarks.size,
        )
    }

    suspend fun exportBackupJsonV2(
        nowMs: Long = System.currentTimeMillis(),
    ): ExportFilePayload {
        val islands = islandDao.getAllIslands().map { it.toDomain() }
        val tabs = islandDao.getAllTabs().map { it.toDomain() }
        val bookmarks = bookmarkDao.getAll().map { it.toDomain() }

        val backup = BackupJson.exportBackupV2(
            islands = islands,
            islandTabs = tabs,
            bookmarks = bookmarks,
            exportedAt = nowMs,
            includeDeleted = false,
        )
        val json = AtollJson.encodeToString(BackupExportV2.serializer(), backup)
        val itemCount = backup.islands.size + backup.islandTabs.size + backup.bookmarks.size

        return ExportFilePayload(
            filename = "atoll_backup_v2_$nowMs.json",
            mimeType = "application/json",
            content = json,
            itemCount = itemCount,
        )
    }
}
