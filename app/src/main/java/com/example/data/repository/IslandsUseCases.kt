package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.core.SmartRulesConfig
import com.example.core.SyncEntityType
import com.example.core.UrlNormalizer
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.toDomain

enum class AddTabStatus {
    CREATED,
    UPDATED,
}

data class AddTabResult(
    val tab: IslandTab,
    val status: AddTabStatus,
)

class IslandsUseCases(
    private val database: AtollDatabase,
    private val outboxRepository: OutboxRepository,
    private val rules: SmartRulesConfig,
) {
    private val islandDao = database.islandDao()
    private val syncOutboxDao = database.syncOutboxDao()

    suspend fun createIsland(
        name: String,
        colorToken: String = ColorToken.BLUE.wireValue,
        icon: String = "layers",
        status: String = IslandStatus.ACTIVE.wireValue,
        nowMs: Long = System.currentTimeMillis(),
    ): Island {
        val trimmedName = name.trim()
        require(trimmedName.length in 1..80) {
            "Island name must be between 1 and 80 characters"
        }
        val resolvedColor = ColorToken.entries.firstOrNull { it.wireValue == colorToken }
            ?: ColorToken.BLUE
        val resolvedStatus = IslandStatus.entries.firstOrNull { it.wireValue == status }
            ?: IslandStatus.ACTIVE
        val nextSortOrder = (islandDao.getMaxIslandSortOrder() ?: -1) + 1

        val island = Island(
            id = generateUuidV7(nowMs),
            name = trimmedName,
            colorToken = resolvedColor,
            icon = icon.trim().ifEmpty { "layers" },
            status = resolvedStatus,
            sortOrder = nextSortOrder,
            isPinned = false,
            createdAt = nowMs,
            updatedAt = nowMs,
            deletedAt = null,
        )
        return outboxRepository.upsertIsland(island, nowMs = nowMs)
    }

    suspend fun updateIsland(
        islandId: String,
        name: String? = null,
        colorToken: String? = null,
        icon: String? = null,
        status: String? = null,
        isPinned: Boolean? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Island? {
        val existing = islandDao.getIslandById(islandId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null

        val resolvedName = if (name != null) {
            val trimmed = name.trim()
            require(trimmed.length in 1..80) {
                "Island name must be between 1 and 80 characters"
            }
            trimmed
        } else {
            existing.name
        }

        val resolvedColor = if (colorToken != null) {
            ColorToken.entries.firstOrNull { it.wireValue == colorToken } ?: existing.colorToken
        } else {
            existing.colorToken
        }

        val resolvedStatus = if (status != null) {
            IslandStatus.entries.firstOrNull { it.wireValue == status } ?: existing.status
        } else {
            existing.status
        }

        val updated = existing.copy(
            name = resolvedName,
            colorToken = resolvedColor,
            icon = icon?.trim()?.ifEmpty { existing.icon } ?: existing.icon,
            status = resolvedStatus,
            isPinned = isPinned ?: existing.isPinned,
            updatedAt = nowMs,
        )
        return outboxRepository.upsertIsland(updated, nowMs = nowMs)
    }

    suspend fun toggleIslandPin(
        islandId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Island? {
        val existing = islandDao.getIslandById(islandId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null
        return updateIsland(
            islandId = islandId,
            isPinned = !existing.isPinned,
            nowMs = nowMs,
        )
    }

    suspend fun toggleIslandStatus(
        islandId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Island? {
        val existing = islandDao.getIslandById(islandId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null
        val nextStatus = if (existing.status == IslandStatus.ACTIVE) {
            IslandStatus.PARKED
        } else {
            IslandStatus.ACTIVE
        }
        return updateIsland(
            islandId = islandId,
            status = nextStatus.wireValue,
            nowMs = nowMs,
        )
    }

    suspend fun deleteIsland(
        islandId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = outboxRepository.softDeleteEntity(
        entityType = SyncEntityType.ISLAND.wireValue,
        entityId = islandId,
        nowMs = nowMs,
    )

    suspend fun addTabToIsland(
        islandId: String,
        url: String,
        title: String? = null,
        faviconUrl: String? = null,
        isPinned: Boolean = false,
        sourceDevice: String,
        nowMs: Long = System.currentTimeMillis(),
    ): AddTabResult {
        val normalized = UrlNormalizer.normalizeUrl(url, rules.trackingParams)
        val explicitTitle = title?.trim()?.takeIf { it.isNotEmpty() }

        val existing = islandDao
            .findActiveTabByCanonicalUrl(islandId, normalized.canonicalUrl)
            ?.toDomain()

        if (existing != null) {
            val updated = existing.copy(
                url = normalized.url,
                title = explicitTitle ?: existing.title,
                faviconUrl = faviconUrl ?: existing.faviconUrl,
                isPinned = if (isPinned) true else existing.isPinned,
                sourceDevice = sourceDevice.ifBlank { existing.sourceDevice },
                updatedAt = nowMs,
            )
            val saved = outboxRepository.upsertIslandTab(updated, nowMs = nowMs)
            return AddTabResult(tab = saved, status = AddTabStatus.UPDATED)
        }

        val resolvedTitle = explicitTitle ?: UrlNormalizer.inferTitleFromUrl(normalized)
        val nextSortOrder = (islandDao.getMaxTabSortOrder(islandId) ?: -1) + 1
        val created = IslandTab(
            id = generateUuidV7(nowMs),
            islandId = islandId,
            url = normalized.url,
            canonicalUrl = normalized.canonicalUrl,
            title = resolvedTitle,
            domain = normalized.domain,
            faviconUrl = faviconUrl,
            sortOrder = nextSortOrder,
            isPinned = isPinned,
            sourceDevice = sourceDevice.ifBlank { "android" },
            createdAt = nowMs,
            updatedAt = nowMs,
            deletedAt = null,
        )
        val saved = outboxRepository.upsertIslandTab(created, nowMs = nowMs)
        return AddTabResult(tab = saved, status = AddTabStatus.CREATED)
    }

    /**
     * Updates an existing active IslandTab in-place when the user navigates inside the
     * internal WebView browser, skipping writes if canonical URL, raw URL, and title
     * have not changed.
     */
    suspend fun updateTabNavigation(
        tabId: String,
        url: String,
        title: String? = null,
        sourceDevice: String,
        nowMs: Long = System.currentTimeMillis(),
    ): IslandTab? {
        val trimmedUrl = url.trim()
        if (!trimmedUrl.startsWith("http://", ignoreCase = true) &&
            !trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val existing = islandDao.getTabById(tabId)?.toDomain() ?: return null
        if (existing.deletedAt != null) return null

        val normalized = runCatching {
            UrlNormalizer.normalizeUrl(trimmedUrl, rules.trackingParams)
        }.getOrNull() ?: return null

        val explicitTitle = title
            ?.trim()
            ?.takeIf { candidate ->
                candidate.isNotEmpty() &&
                    !candidate.equals("about:blank", ignoreCase = true) &&
                    !candidate.startsWith("http://", ignoreCase = true) &&
                    !candidate.startsWith("https://", ignoreCase = true)
            }
            ?.take(140)

        val urlChanged = existing.canonicalUrl != normalized.canonicalUrl
        val resolvedTitle = when {
            explicitTitle != null -> explicitTitle
            urlChanged -> UrlNormalizer.inferTitleFromUrl(normalized)
            else -> existing.title
        }

        if (!urlChanged && existing.url == normalized.url && existing.title == resolvedTitle) {
            return existing
        }

        val updated = existing.copy(
            url = normalized.url,
            canonicalUrl = normalized.canonicalUrl,
            domain = normalized.domain,
            title = resolvedTitle,
            sourceDevice = sourceDevice.ifBlank { existing.sourceDevice },
            updatedAt = nowMs,
        )
        return outboxRepository.upsertIslandTab(updated, nowMs = nowMs)
    }

    suspend fun removeTabFromIsland(
        tabId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = outboxRepository.softDeleteEntity(
        entityType = SyncEntityType.ISLAND_TAB.wireValue,
        entityId = tabId,
        nowMs = nowMs,
    )

    suspend fun reorderIslandTabs(
        islandId: String,
        orderedTabIds: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val mutatedRefs = mutableListOf<OutboxEntityRef>()
        database.withTransaction {
            val activeTabs = islandDao.getActiveTabsByIsland(islandId)
            if (activeTabs.isEmpty()) return@withTransaction

            val tabsById = activeTabs.associateBy { it.id }
            val orderedUniqueIds = LinkedHashSet<String>()
            for (id in orderedTabIds) {
                if (id in tabsById) orderedUniqueIds.add(id)
            }
            for (tab in activeTabs) {
                orderedUniqueIds.add(tab.id)
            }

            val changedTabs = mutableListOf<com.example.data.local.IslandTabEntity>()
            val outboxEntries = mutableListOf<SyncOutboxEntity>()

            orderedUniqueIds.forEachIndexed { newIndex, tabId ->
                val current = tabsById.getValue(tabId)
                if (current.sortOrder != newIndex) {
                    changedTabs += current.copy(
                        sortOrder = newIndex,
                        updatedAt = nowMs,
                    )
                    outboxEntries += SyncOutboxEntity(
                        entityType = SyncEntityType.ISLAND_TAB.wireValue,
                        entityId = current.id,
                        updatedAt = nowMs,
                    )
                    mutatedRefs += OutboxEntityRef(SyncEntityType.ISLAND_TAB, current.id)
                }
            }

            if (changedTabs.isNotEmpty()) {
                islandDao.upsertTabs(changedTabs)
                syncOutboxDao.upsertAll(outboxEntries)
            }
        }
        if (mutatedRefs.isNotEmpty()) {
            outboxRepository.notifyMutatedEntities(mutatedRefs)
        }
    }
}
