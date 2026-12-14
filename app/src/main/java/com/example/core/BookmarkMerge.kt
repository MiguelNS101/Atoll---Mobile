package com.example.core

private const val DEFAULT_FOLDER = "Geral"
private const val DEFAULT_MAX_TAGS = 8

fun mergeBookmarkDuplicate(
    existing: Bookmark,
    incoming: Bookmark,
    nowMs: Long,
    existingTitleWasInferred: Boolean = false,
    incomingTitleWasInferred: Boolean = false,
    maxTags: Int = DEFAULT_MAX_TAGS,
): Bookmark {
    // Tags: deterministic union preserving order, normalized, deduplicated, capped at maxTags (8)
    val mergedTags = LinkedHashSet<String>()
    for (tag in existing.tags + incoming.tags) {
        if (mergedTags.size >= maxTags) break
        val normalized = SmartCategorizer.normalizeTag(tag)
        if (normalized.isNotEmpty()) {
            mergedTags.add(normalized)
        }
    }

    // Folder: preserve existing custom folder (!= "" and != "Geral"); else adopt incoming (fallback "Geral")
    val existingFolder = existing.folderPath.trim()
    val incomingFolder = incoming.folderPath.trim()
    val mergedFolder = when {
        existingFolder.isNotEmpty() && existingFolder != DEFAULT_FOLDER -> existingFolder
        incomingFolder.isNotEmpty() -> incomingFolder
        else -> DEFAULT_FOLDER
    }

    // Title: replace only if existing is blank OR incoming is explicit while existing was inferred
    val mergedTitle = when {
        existing.title.trim().isEmpty() -> incoming.title
        !incomingTitleWasInferred && existingTitleWasInferred -> incoming.title.ifBlank { existing.title }
        else -> existing.title
    }

    // Notes: preserve existing; append incoming on new line only if non-empty and not already contained
    val existingNotes = existing.notes.trim()
    val incomingNotes = incoming.notes.trim()
    val mergedNotes = when {
        incomingNotes.isEmpty() -> existing.notes
        existingNotes.isEmpty() -> incoming.notes
        existingNotes.contains(incomingNotes) -> existing.notes
        else -> "$existingNotes\n$incomingNotes"
    }

    return existing.copy(
        title = mergedTitle,
        folderPath = mergedFolder,
        tags = mergedTags.toList(),
        notes = mergedNotes,
        faviconUrl = existing.faviconUrl ?: incoming.faviconUrl,
        isFavorite = existing.isFavorite || incoming.isFavorite,
        aiCategorized = existing.aiCategorized || incoming.aiCategorized,
        updatedAt = nowMs,
        deletedAt = null,
    )
}
