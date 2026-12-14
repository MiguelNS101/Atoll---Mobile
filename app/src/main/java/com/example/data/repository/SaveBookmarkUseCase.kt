package com.example.data.repository

import com.example.core.Bookmark
import com.example.core.SmartCategorizer
import com.example.core.SmartRulesConfig
import com.example.core.UrlNormalizer
import com.example.core.generateUuidV7
import com.example.core.mergeBookmarkDuplicate

data class SaveBookmarkInput(
    val url: String,
    val title: String? = null,
    val folderPath: String? = null,
    val extraTags: List<String> = emptyList(),
    val notes: String = "",
    val faviconUrl: String? = null,
    val isFavorite: Boolean = false,
)

enum class SaveBookmarkStatus {
    CREATED,
    MERGED,
}

data class SaveBookmarkResult(
    val bookmark: Bookmark,
    val status: SaveBookmarkStatus,
)

class SaveBookmarkUseCase(
    private val outboxRepository: OutboxRepository,
    private val rules: SmartRulesConfig,
) {
    suspend operator fun invoke(
        input: SaveBookmarkInput,
        nowMs: Long = System.currentTimeMillis(),
    ): SaveBookmarkResult {
        val normalized = UrlNormalizer.normalizeUrl(input.url, rules.trackingParams)
        val trimmedTitle = input.title?.trim().orEmpty()
        val titleWasInferred = trimmedTitle.isEmpty()
        val resolvedTitle = if (titleWasInferred) {
            UrlNormalizer.inferTitleFromUrl(normalized)
        } else {
            trimmedTitle
        }

        val existing = outboxRepository.findActiveBookmarkByCanonicalUrl(normalized.canonicalUrl)

        if (existing != null) {
            val categorized = SmartCategorizer.categorizeBookmark(
                normalizedUrl = normalized,
                title = resolvedTitle,
                rules = rules,
                currentFolderPath = input.folderPath,
                existingTags = input.extraTags,
            )
            val incoming = Bookmark(
                id = existing.id,
                url = normalized.url,
                canonicalUrl = normalized.canonicalUrl,
                title = resolvedTitle,
                domain = normalized.domain,
                subdomain = normalized.subdomain,
                folderPath = categorized.folderPath,
                tags = categorized.tags,
                notes = input.notes,
                faviconUrl = input.faviconUrl,
                isFavorite = input.isFavorite,
                aiCategorized = categorized.matchedCategoryId != null || categorized.tags.isNotEmpty(),
                createdAt = nowMs,
                updatedAt = nowMs,
                deletedAt = null,
            )
            val existingTitleWasInferred = existing.title.trim() == UrlNormalizer.inferTitleFromUrl(normalized)
            val merged = mergeBookmarkDuplicate(
                existing = existing,
                incoming = incoming,
                nowMs = nowMs,
                existingTitleWasInferred = existingTitleWasInferred,
                incomingTitleWasInferred = titleWasInferred,
                maxTags = rules.limits.maxTagsPerBookmark,
            )
            val saved = outboxRepository.upsertBookmark(merged, nowMs = nowMs)
            return SaveBookmarkResult(
                bookmark = saved,
                status = SaveBookmarkStatus.MERGED,
            )
        }

        val categorized = SmartCategorizer.categorizeBookmark(
            normalizedUrl = normalized,
            title = resolvedTitle,
            rules = rules,
            currentFolderPath = input.folderPath,
            existingTags = input.extraTags,
        )
        val created = Bookmark(
            id = generateUuidV7(nowMs),
            url = normalized.url,
            canonicalUrl = normalized.canonicalUrl,
            title = resolvedTitle,
            domain = normalized.domain,
            subdomain = normalized.subdomain,
            folderPath = categorized.folderPath,
            tags = categorized.tags,
            notes = input.notes,
            faviconUrl = input.faviconUrl,
            isFavorite = input.isFavorite,
            aiCategorized = categorized.matchedCategoryId != null || categorized.tags.isNotEmpty(),
            createdAt = nowMs,
            updatedAt = nowMs,
            deletedAt = null,
        )
        val saved = outboxRepository.upsertBookmark(created, nowMs = nowMs)
        return SaveBookmarkResult(
            bookmark = saved,
            status = SaveBookmarkStatus.CREATED,
        )
    }
}
