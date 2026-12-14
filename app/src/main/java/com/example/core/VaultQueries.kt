package com.example.core

import java.text.Normalizer
import java.util.Locale

data class FolderTreeNode(
    val name: String,
    val fullPath: String,
    val directCount: Int,
    val totalCount: Int,
    val children: List<FolderTreeNode>,
)

data class FacetCount(
    val key: String,
    val count: Int,
)

data class IslandTabSearchHit(
    val tab: IslandTab,
    val islandName: String,
    val islandColorToken: ColorToken,
)

data class GlobalSearchResult(
    val islands: List<Island>,
    val islandTabs: List<IslandTabSearchHit>,
    val bookmarks: List<Bookmark>,
)

object VaultQueries {
    private val combiningDiacriticsRegex = Regex("""\p{Mn}+""")
    private val whitespaceRegex = Regex("""\s+""")

    private class MutableFolderNode(
        val name: String,
        val fullPath: String,
    ) {
        var directCount: Int = 0
        val children = LinkedHashMap<String, MutableFolderNode>()

        fun toImmutable(): FolderTreeNode {
            val sortedChildren = children.values
                .map { it.toImmutable() }
                .sortedWith(compareBy<FolderTreeNode>({ it.name.lowercase(Locale.ROOT) }, { it.name }))
            val total = directCount + sortedChildren.sumOf { it.totalCount }
            return FolderTreeNode(
                name = name,
                fullPath = fullPath,
                directCount = directCount,
                totalCount = total,
                children = sortedChildren,
            )
        }
    }

    fun buildFolderTree(
        bookmarks: List<Bookmark>,
        defaultFolder: String = "Geral",
    ): List<FolderTreeNode> {
        val roots = LinkedHashMap<String, MutableFolderNode>()

        for (bookmark in bookmarks) {
            if (bookmark.deletedAt != null) continue
            val segments = bookmark.folderPath
                .split('/')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf(defaultFolder) }

            var currentMap = roots
            var currentPath = ""
            var currentNode: MutableFolderNode? = null

            for (segment in segments) {
                currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
                val node = currentMap.getOrPut(segment) {
                    MutableFolderNode(name = segment, fullPath = currentPath)
                }
                currentNode = node
                currentMap = node.children
            }

            if (currentNode != null) {
                currentNode.directCount += 1
            }
        }

        return roots.values
            .map { it.toImmutable() }
            .sortedWith(compareBy<FolderTreeNode>({ it.name.lowercase(Locale.ROOT) }, { it.name }))
    }

    fun aggregateDomains(bookmarks: List<Bookmark>): List<FacetCount> {
        val counts = HashMap<String, Int>()
        for (bookmark in bookmarks) {
            if (bookmark.deletedAt != null) continue
            val domain = bookmark.domain.trim().lowercase(Locale.ROOT)
            if (domain.isNotEmpty()) {
                counts[domain] = (counts[domain] ?: 0) + 1
            }
        }
        return counts.entries
            .map { (key, count) -> FacetCount(key = key, count = count) }
            .sortedWith(compareByDescending<FacetCount> { it.count }.thenBy { it.key })
    }

    fun aggregateTags(bookmarks: List<Bookmark>): List<FacetCount> {
        val counts = HashMap<String, Int>()
        for (bookmark in bookmarks) {
            if (bookmark.deletedAt != null) continue
            for (tag in bookmark.tags.distinct()) {
                val normalized = tag.trim()
                if (normalized.isNotEmpty()) {
                    counts[normalized] = (counts[normalized] ?: 0) + 1
                }
            }
        }
        return counts.entries
            .map { (key, count) -> FacetCount(key = key, count = count) }
            .sortedWith(compareByDescending<FacetCount> { it.count }.thenBy { it.key })
    }

    fun searchAllEntities(
        query: String,
        islands: List<Island>,
        islandTabs: List<IslandTab>,
        bookmarks: List<Bookmark>,
    ): GlobalSearchResult {
        val normalizedQuery = normalizeForSearch(query)
        if (normalizedQuery.isEmpty()) {
            return GlobalSearchResult(
                islands = emptyList(),
                islandTabs = emptyList(),
                bookmarks = emptyList(),
            )
        }
        val terms = normalizedQuery.split(whitespaceRegex).filter { it.isNotEmpty() }

        val activeIslands = islands.filter { it.deletedAt == null }
        val islandById = activeIslands.associateBy { it.id }

        val matchedIslands = activeIslands.filter { island ->
            matchesTerms(normalizeForSearch(island.name), terms)
        }

        val matchedTabs = islandTabs.mapNotNull { tab ->
            if (tab.deletedAt != null) return@mapNotNull null
            val parentIsland = islandById[tab.islandId] ?: return@mapNotNull null
            val haystack = normalizeForSearch(
                "${tab.title} ${tab.url} ${tab.domain} ${parentIsland.name}",
            )
            if (matchesTerms(haystack, terms)) {
                IslandTabSearchHit(
                    tab = tab,
                    islandName = parentIsland.name,
                    islandColorToken = parentIsland.colorToken,
                )
            } else {
                null
            }
        }

        val matchedBookmarks = bookmarks.filter { bm ->
            if (bm.deletedAt != null) return@filter false
            val haystack = normalizeForSearch(
                buildString {
                    append(bm.title).append(' ')
                    append(bm.url).append(' ')
                    append(bm.domain).append(' ')
                    append(bm.folderPath).append(' ')
                    append(bm.tags.joinToString(" ")).append(' ')
                    append(bm.notes)
                },
            )
            matchesTerms(haystack, terms)
        }

        return GlobalSearchResult(
            islands = matchedIslands,
            islandTabs = matchedTabs,
            bookmarks = matchedBookmarks,
        )
    }

    internal fun normalizeForSearch(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return combiningDiacriticsRegex
            .replace(decomposed, "")
            .lowercase(Locale.ROOT)
            .trim()
    }

    private fun matchesTerms(haystack: String, terms: List<String>): Boolean =
        terms.all { term -> haystack.contains(term) }
}
