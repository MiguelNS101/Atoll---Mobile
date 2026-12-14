package com.example.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class BackupImportResult(
    val sourceVersion: Int,
    val islands: List<Island>,
    val islandTabs: List<IslandTab>,
    val bookmarks: List<Bookmark>,
    val skipped: Int,
)

data class BookmarkMergeBatchResult(
    val mergedList: List<Bookmark>,
    val addedCount: Int,
    val mergedCount: Int,
)

object BackupJson {
    fun exportBackupV2(
        islands: List<Island>,
        islandTabs: List<IslandTab>,
        bookmarks: List<Bookmark>,
        exportedAt: Long,
        includeDeleted: Boolean = false,
    ): BackupExportV2 {
        val filteredIslands = if (includeDeleted) {
            islands
        } else {
            islands.filter { it.deletedAt == null }
        }.sortedWith(
            compareBy<Island>({ it.sortOrder }, { it.createdAt }, { it.id }),
        )

        val validIslandIds = filteredIslands.map { it.id }.toSet()

        val filteredTabs = if (includeDeleted) {
            islandTabs
        } else {
            islandTabs.filter { it.deletedAt == null && it.islandId in validIslandIds }
        }.sortedWith(
            compareBy<IslandTab>({ it.islandId }, { it.sortOrder }, { it.createdAt }, { it.id }),
        )

        val filteredBookmarks = if (includeDeleted) {
            bookmarks
        } else {
            bookmarks.filter { it.deletedAt == null }
        }.sortedWith(
            compareByDescending<Bookmark> { it.createdAt }
                .thenBy { it.canonicalUrl }
                .thenBy { it.id },
        )

        return BackupExportV2(
            schemaVersion = 2,
            exportedAt = exportedAt,
            islands = filteredIslands,
            islandTabs = filteredTabs,
            bookmarks = filteredBookmarks,
        )
    }

    fun parseBackupJson(
        jsonContent: String,
        rules: SmartRulesConfig,
        nowMs: Long,
    ): BackupImportResult {
        val root = AtollJson.parseToJsonElement(jsonContent).jsonObject
        val schemaVersion = root["schemaVersion"]?.jsonPrimitive?.intOrNull
        val legacyVersion = root["version"]?.jsonPrimitive?.intOrNull

        return when {
            schemaVersion == 2 -> parseV2(root, rules)
            legacyVersion == 1 -> parseLegacyV1(root, rules, nowMs)
            else -> throw IllegalArgumentException(
                "Unsupported backup JSON version (schemaVersion=$schemaVersion, version=$legacyVersion)",
            )
        }
    }

    fun mergeImportedBookmarks(
        existing: List<Bookmark>,
        incoming: List<Bookmark>,
        nowMs: Long,
    ): BookmarkMergeBatchResult {
        // 1. Preserve tombstones untouched
        val tombstones = existing.filter { it.deletedAt != null }

        // 2. Deduplicate incoming batch internally by canonicalUrl first
        val dedupedIncoming = LinkedHashMap<String, Bookmark>()
        for (item in incoming) {
            if (item.deletedAt != null) continue
            val prev = dedupedIncoming[item.canonicalUrl]
            dedupedIncoming[item.canonicalUrl] = if (prev == null) {
                item
            } else {
                mergeBookmarkDuplicate(existing = prev, incoming = item, nowMs = nowMs)
            }
        }

        // 3. Merge deduplicated incoming records against active local records
        val activeByCanonical = LinkedHashMap<String, Bookmark>()
        for (item in existing) {
            if (item.deletedAt == null) {
                activeByCanonical[item.canonicalUrl] = item
            }
        }

        var addedCount = 0
        var mergedCount = 0

        for ((canonicalUrl, incomingBookmark) in dedupedIncoming) {
            val local = activeByCanonical[canonicalUrl]
            if (local != null) {
                activeByCanonical[canonicalUrl] = mergeBookmarkDuplicate(
                    existing = local,
                    incoming = incomingBookmark,
                    nowMs = nowMs,
                )
                mergedCount += 1
            } else {
                activeByCanonical[canonicalUrl] = incomingBookmark
                addedCount += 1
            }
        }

        return BookmarkMergeBatchResult(
            mergedList = activeByCanonical.values.toList() + tombstones,
            addedCount = addedCount,
            mergedCount = mergedCount,
        )
    }

    private fun parseV2(root: JsonObject, rules: SmartRulesConfig): BackupImportResult {
        val decoded = AtollJson.decodeFromJsonElement(BackupExportV2.serializer(), root)
        var skipped = 0
        val sanitizedBookmarks = mutableListOf<Bookmark>()

        for (bm in decoded.bookmarks) {
            val normalized = runCatching {
                UrlNormalizer.normalizeUrl(bm.url, rules.trackingParams)
            }.getOrNull()
            if (normalized == null) {
                skipped += 1
                continue
            }
            val cleanedTags = sanitizeTags(bm.tags, rules.limits.maxTagsPerBookmark)
            sanitizedBookmarks += bm.copy(
                id = if (isValidUuidV7(bm.id)) bm.id else generateUuidV7(bm.createdAt),
                url = normalized.url,
                canonicalUrl = normalized.canonicalUrl,
                domain = normalized.domain,
                subdomain = normalized.subdomain,
                folderPath = sanitizeFolderPath(bm.folderPath, rules.defaultFolder),
                tags = cleanedTags,
            )
        }

        return BackupImportResult(
            sourceVersion = 2,
            islands = decoded.islands,
            islandTabs = decoded.islandTabs,
            bookmarks = sanitizedBookmarks,
            skipped = skipped,
        )
    }

    private fun parseLegacyV1(
        root: JsonObject,
        rules: SmartRulesConfig,
        nowMs: Long,
    ): BackupImportResult {
        val rawBookmarks = root["bookmarks"]?.jsonArray ?: JsonArray(emptyList())
        val migrated = mutableListOf<Bookmark>()
        var skipped = 0

        for (element in rawBookmarks) {
            val obj = runCatching { element.jsonObject }.getOrNull()
            if (obj == null) {
                skipped += 1
                continue
            }

            val rawUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val normalized = runCatching {
                UrlNormalizer.normalizeUrl(rawUrl, rules.trackingParams)
            }.getOrNull()

            if (normalized == null) {
                skipped += 1
                continue
            }

            val createdAt = obj["createdAt"]?.jsonPrimitive?.longOrNull
                ?.takeIf { it >= 0L }
                ?: nowMs
            val updatedAt = obj["updatedAt"]?.jsonPrimitive?.longOrNull
                ?.takeIf { it >= 0L }
                ?: createdAt

            val rawId = obj["id"]?.jsonPrimitive?.contentOrNull
            val id = if (rawId != null && isValidUuidV7(rawId)) rawId else generateUuidV7(createdAt)

            val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val title = rawTitle.ifEmpty { UrlNormalizer.inferTitleFromUrl(normalized) }

            val folderPath = sanitizeFolderPath(
                obj["folderPath"]?.jsonPrimitive?.contentOrNull,
                rules.defaultFolder,
            )

            val rawTagsList = when (val tagsEl = obj["tags"]) {
                is JsonPrimitive -> tagsEl.contentOrNull
                    .orEmpty()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                is JsonArray -> tagsEl.mapNotNull { it.jsonPrimitive.contentOrNull }
                else -> emptyList()
            }
            val tags = sanitizeTags(rawTagsList, rules.limits.maxTagsPerBookmark)

            val notes = obj["notes"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val faviconUrl = obj["faviconUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val isFavorite = obj["isFavorite"]?.jsonPrimitive?.booleanOrNull ?: false
            val aiCategorized = obj["aiCategorized"]?.jsonPrimitive?.booleanOrNull ?: tags.isNotEmpty()

            migrated += Bookmark(
                id = id,
                url = normalized.url,
                canonicalUrl = normalized.canonicalUrl,
                title = title,
                domain = normalized.domain,
                subdomain = normalized.subdomain,
                folderPath = folderPath,
                tags = tags,
                notes = notes,
                faviconUrl = faviconUrl,
                isFavorite = isFavorite,
                aiCategorized = aiCategorized,
                createdAt = createdAt,
                updatedAt = updatedAt,
                deletedAt = null,
            )
        }

        return BackupImportResult(
            sourceVersion = 1,
            islands = emptyList(),
            islandTabs = emptyList(),
            bookmarks = migrated,
            skipped = skipped,
        )
    }

    private fun sanitizeFolderPath(raw: String?, defaultFolder: String): String {
        val segments = raw.orEmpty()
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (segments.isEmpty()) defaultFolder else segments.joinToString("/")
    }

    private fun sanitizeTags(rawTags: List<String>, maxTags: Int): List<String> {
        val result = LinkedHashSet<String>()
        for (raw in rawTags) {
            if (result.size >= maxTags) break
            val normalized = SmartCategorizer.normalizeTag(raw)
            if (normalized.isNotEmpty()) {
                result.add(normalized)
            }
        }
        return result.toList()
    }
}
