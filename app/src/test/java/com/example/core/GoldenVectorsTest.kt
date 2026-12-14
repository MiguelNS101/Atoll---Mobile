package com.example.core

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoldenVectorsTest {

    @Serializable
    private data class VectorFile(
        val metadata: VectorMetadata,
        val urlNormalization: List<UrlVector>,
        val smartCategorizer: List<SmartVector>,
        val bookmarkMerge: List<MergeVector>,
    )

    @Serializable
    private data class VectorMetadata(
        val schemaVersion: Int,
        val totalVectors: Int,
    )

    @Serializable
    private data class UrlVector(
        val id: String,
        val description: String,
        val input: UrlInput,
        val expected: UrlExpected,
    )

    @Serializable
    private data class UrlInput(
        val rawUrl: String? = null,
        val rawText: String? = null,
    )

    @Serializable
    private data class UrlExpected(
        val extractedUrl: String? = null,
        val residualText: String? = null,
        val canonicalUrl: String,
        val domain: String,
        val subdomain: String,
        val pathSegments: List<String>,
        val inferredTitle: String? = null,
    )

    @Serializable
    private data class SmartVector(
        val id: String,
        val description: String,
        val input: SmartInput,
        val expected: SmartExpected,
    )

    @Serializable
    private data class SmartInput(
        val rawUrl: String,
        val title: String,
        val currentFolderPath: String? = null,
        val existingTags: List<String> = emptyList(),
    )

    @Serializable
    private data class SmartExpected(
        val folderPath: String,
        val matchedCategoryId: String?,
        val tags: List<String>,
    )

    @Serializable
    private data class MergeVector(
        val id: String,
        val description: String,
        val input: MergeInput,
        val expected: MergeExpected,
    )

    @Serializable
    private data class MergeInput(
        val nowMs: Long,
        val existing: MergeExistingInput,
        val incoming: MergeIncomingInput,
    )

    @Serializable
    private data class MergeExistingInput(
        val id: String,
        val url: String,
        val canonicalUrl: String,
        val title: String,
        val domain: String,
        val subdomain: String,
        val folderPath: String,
        val tags: List<String>,
        val notes: String,
        val faviconUrl: String? = null,
        val isFavorite: Boolean,
        val aiCategorized: Boolean,
        val createdAt: Long,
        val updatedAt: Long,
        val deletedAt: Long? = null,
        val titleWasInferred: Boolean = false,
    )

    @Serializable
    private data class MergeIncomingInput(
        val url: String,
        val canonicalUrl: String,
        val title: String,
        val domain: String,
        val subdomain: String,
        val folderPath: String,
        val tags: List<String>,
        val notes: String,
        val faviconUrl: String? = null,
        val isFavorite: Boolean,
        val aiCategorized: Boolean,
        val titleWasInferred: Boolean = false,
    )

    @Serializable
    private data class MergeExpected(
        val id: String,
        val createdAt: Long,
        val updatedAt: Long,
        val deletedAt: Long?,
        val folderPath: String,
        val title: String,
        val notes: String,
        val isFavorite: Boolean,
        val tags: List<String>,
    )

    private fun loadResourceText(path: String): String {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream(path)) {
            "Missing test classpath resource: $path"
        }
        return stream.bufferedReader().use { it.readText() }
    }

    @Test
    fun `all 30 golden vectors for URL normalization, smart categorizer, and bookmark merge pass 100 percent`() {
        val rules = AtollJson.decodeFromString(
            SmartRulesConfig.serializer(),
            loadResourceText("spec/smart-rules.json"),
        )
        val vectors = AtollJson.decodeFromString(
            VectorFile.serializer(),
            loadResourceText("spec/test-vectors/url-and-smart-vectors.json"),
        )

        var executedCount = 0

        // 1. URL Normalization vectors
        for (case in vectors.urlNormalization) {
            val rawUrlToNormalize = if (case.input.rawText != null) {
                val extracted = UrlNormalizer.extractUrlFromText(case.input.rawText)
                assertNotNull("${case.id}: expected extracted URL", extracted)
                assertEquals("${case.id} extractedUrl", case.expected.extractedUrl, extracted!!.url)
                assertEquals("${case.id} residualText", case.expected.residualText, extracted.residualText)
                extracted.url
            } else {
                requireNotNull(case.input.rawUrl) { "${case.id}: missing rawUrl" }
            }

            val normalized = UrlNormalizer.normalizeUrl(rawUrlToNormalize, rules.trackingParams)
            assertEquals("${case.id} canonicalUrl", case.expected.canonicalUrl, normalized.canonicalUrl)
            assertEquals("${case.id} domain", case.expected.domain, normalized.domain)
            assertEquals("${case.id} subdomain", case.expected.subdomain, normalized.subdomain)
            assertEquals("${case.id} pathSegments", case.expected.pathSegments, normalized.pathSegments)

            if (case.expected.inferredTitle != null) {
                assertEquals(
                    "${case.id} inferredTitle",
                    case.expected.inferredTitle,
                    UrlNormalizer.inferTitleFromUrl(normalized),
                )
            }
            executedCount += 1
        }

        // 2. Smart Categorizer vectors
        for (case in vectors.smartCategorizer) {
            val normalized = UrlNormalizer.normalizeUrl(case.input.rawUrl, rules.trackingParams)
            val result = SmartCategorizer.categorizeBookmark(
                normalizedUrl = normalized,
                title = case.input.title,
                rules = rules,
                currentFolderPath = case.input.currentFolderPath,
                existingTags = case.input.existingTags,
            )
            assertEquals("${case.id} folderPath", case.expected.folderPath, result.folderPath)
            assertEquals("${case.id} matchedCategoryId", case.expected.matchedCategoryId, result.matchedCategoryId)
            assertEquals("${case.id} tags", case.expected.tags, result.tags)
            executedCount += 1
        }

        // 3. Bookmark Merge vectors
        for (case in vectors.bookmarkMerge) {
            val ex = case.input.existing
            val inc = case.input.incoming
            val existingBookmark = Bookmark(
                id = ex.id,
                url = ex.url,
                canonicalUrl = ex.canonicalUrl,
                title = ex.title,
                domain = ex.domain,
                subdomain = ex.subdomain,
                folderPath = ex.folderPath,
                tags = ex.tags,
                notes = ex.notes,
                faviconUrl = ex.faviconUrl,
                isFavorite = ex.isFavorite,
                aiCategorized = ex.aiCategorized,
                createdAt = ex.createdAt,
                updatedAt = ex.updatedAt,
                deletedAt = ex.deletedAt,
            )
            val incomingBookmark = Bookmark(
                id = generateUuidV7(case.input.nowMs),
                url = inc.url,
                canonicalUrl = inc.canonicalUrl,
                title = inc.title,
                domain = inc.domain,
                subdomain = inc.subdomain,
                folderPath = inc.folderPath,
                tags = inc.tags,
                notes = inc.notes,
                faviconUrl = inc.faviconUrl,
                isFavorite = inc.isFavorite,
                aiCategorized = inc.aiCategorized,
                createdAt = case.input.nowMs,
                updatedAt = case.input.nowMs,
                deletedAt = null,
            )

            val merged = mergeBookmarkDuplicate(
                existing = existingBookmark,
                incoming = incomingBookmark,
                nowMs = case.input.nowMs,
                existingTitleWasInferred = ex.titleWasInferred,
                incomingTitleWasInferred = inc.titleWasInferred,
            )

            assertEquals("${case.id} id", case.expected.id, merged.id)
            assertEquals("${case.id} createdAt", case.expected.createdAt, merged.createdAt)
            assertEquals("${case.id} updatedAt", case.expected.updatedAt, merged.updatedAt)
            assertEquals("${case.id} deletedAt", case.expected.deletedAt, merged.deletedAt)
            assertEquals("${case.id} folderPath", case.expected.folderPath, merged.folderPath)
            assertEquals("${case.id} title", case.expected.title, merged.title)
            assertEquals("${case.id} notes", case.expected.notes, merged.notes)
            assertEquals("${case.id} isFavorite", case.expected.isFavorite, merged.isFavorite)
            assertEquals("${case.id} tags", case.expected.tags, merged.tags)
            executedCount += 1
        }

        assertTrue("Expected at least 30 executed golden vectors, got $executedCount", executedCount >= 30)
        assertEquals(vectors.metadata.totalVectors, executedCount)
    }
}
