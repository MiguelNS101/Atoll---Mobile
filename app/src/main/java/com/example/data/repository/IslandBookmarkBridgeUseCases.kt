package com.example.data.repository

import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.data.local.AtollDatabase
import com.example.data.local.toDomain

enum class PromoteAfterAction {
    KEEP,
    PARK,
    DELETE,
}

data class PromoteIslandResult(
    val folderPath: String,
    val createdCount: Int,
    val mergedCount: Int,
)

data class OpenFolderAsIslandResult(
    val island: Island,
    val tabCount: Int,
)

class IslandBookmarkBridgeUseCases(
    private val database: AtollDatabase,
    private val islandsUseCases: IslandsUseCases,
    private val bookmarksUseCases: BookmarksUseCases,
    private val saveBookmarkUseCase: SaveBookmarkUseCase,
) {
    private val islandDao = database.islandDao()
    private val bookmarkDao = database.bookmarkDao()

    suspend fun promoteIslandToFolder(
        islandId: String,
        folderPath: String? = null,
        afterAction: PromoteAfterAction = PromoteAfterAction.KEEP,
        nowMs: Long = System.currentTimeMillis(),
    ): PromoteIslandResult {
        val island = islandDao.getIslandById(islandId)?.toDomain()
            ?: throw IllegalArgumentException("Island not found: $islandId")
        require(island.deletedAt == null) { "Cannot promote deleted island: $islandId" }

        val defaultFolder = "Ilhas/" + island.name.replace("/", "-").trim()
        val resolvedFolder = if (folderPath.isNullOrBlank()) {
            bookmarksUseCases.sanitizeFolderPath(defaultFolder)
        } else {
            bookmarksUseCases.sanitizeFolderPath(folderPath)
        }

        val tabs = islandDao.getActiveTabsByIsland(islandId)
            .sortedBy { it.sortOrder }
            .map { it.toDomain() }

        var createdCount = 0
        var mergedCount = 0

        for (tab in tabs) {
            val saved = saveBookmarkUseCase(
                input = SaveBookmarkInput(
                    url = tab.url,
                    title = tab.title,
                    folderPath = resolvedFolder,
                    faviconUrl = tab.faviconUrl,
                ),
                nowMs = nowMs,
            )
            when (saved.status) {
                SaveBookmarkStatus.CREATED -> createdCount += 1
                SaveBookmarkStatus.MERGED -> mergedCount += 1
            }
        }

        when (afterAction) {
            PromoteAfterAction.KEEP -> Unit
            PromoteAfterAction.PARK -> {
                islandsUseCases.updateIsland(
                    islandId = islandId,
                    status = IslandStatus.PARKED.wireValue,
                    nowMs = nowMs,
                )
            }
            PromoteAfterAction.DELETE -> {
                islandsUseCases.deleteIsland(
                    islandId = islandId,
                    nowMs = nowMs,
                )
            }
        }

        return PromoteIslandResult(
            folderPath = resolvedFolder,
            createdCount = createdCount,
            mergedCount = mergedCount,
        )
    }

    suspend fun openFolderAsIsland(
        folderPath: String,
        includeSubfolders: Boolean = true,
        colorToken: String = ColorToken.BLUE.wireValue,
        sourceDevice: String,
        nowMs: Long = System.currentTimeMillis(),
    ): OpenFolderAsIslandResult {
        val sanitizedFolder = bookmarksUseCases.sanitizeFolderPath(folderPath)
        val bookmarks = if (includeSubfolders) {
            bookmarkDao.getActiveByFolderPrefix(
                folderPath = sanitizedFolder,
                prefixPattern = "$sanitizedFolder/%",
            )
        } else {
            bookmarkDao.getAllActive().filter { it.folderPath == sanitizedFolder }
        }.map { it.toDomain() }

        val islandName = sanitizedFolder
            .split('/')
            .lastOrNull { it.isNotBlank() }
            ?.take(80)
            ?: "Geral"

        val island = islandsUseCases.createIsland(
            name = islandName,
            colorToken = colorToken,
            nowMs = nowMs,
        )

        var createdTabs = 0
        for (bookmark in bookmarks) {
            val result = islandsUseCases.addTabToIsland(
                islandId = island.id,
                url = bookmark.url,
                title = bookmark.title,
                faviconUrl = bookmark.faviconUrl,
                sourceDevice = sourceDevice,
                nowMs = nowMs,
            )
            if (result.status == AddTabStatus.CREATED) {
                createdTabs += 1
            }
        }

        return OpenFolderAsIslandResult(
            island = island,
            tabCount = createdTabs,
        )
    }
}
