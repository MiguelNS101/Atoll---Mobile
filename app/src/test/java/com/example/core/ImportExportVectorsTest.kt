package com.example.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportExportVectorsTest {

    @Serializable
    private data class ImportExportVectorsFile(
        val netscapeHtmlCases: List<NetscapeHtmlCase>,
        val legacyV1MigrationCases: List<LegacyV1Case>,
        val roundTripDataset: RoundTripDataset,
    )

    @Serializable
    private data class NetscapeHtmlCase(
        val id: String,
        val description: String,
        val nowMs: Long,
        val html: String,
        val expected: NetscapeExpected,
    )

    @Serializable
    private data class NetscapeExpected(
        val skipped: Int,
        val bookmarks: List<ExpectedHtmlBookmark>,
    )

    @Serializable
    private data class ExpectedHtmlBookmark(
        val canonicalUrl: String,
        val title: String,
        val folderPath: String,
        val domain: String,
        val subdomain: String,
        val createdAt: Long,
    )

    @Serializable
    private data class LegacyV1Case(
        val id: String,
        val description: String,
        val nowMs: Long,
        val rawJson: JsonElement,
        val expected: LegacyV1Expected? = null,
        val expectedAfterMerge: LegacyV1MergedExpected? = null,
    )

    @Serializable
    private data class LegacyV1Expected(
        val sourceVersion: Int,
        val skipped: Int,
        val islandsCount: Int,
        val islandTabsCount: Int,
        val bookmarks: List<ExpectedV1Bookmark>,
    )

    @Serializable
    private data class ExpectedV1Bookmark(
        val canonicalUrl: String,
        val title: String,
        val domain: String,
        val subdomain: String,
        val folderPath: String,
        val tags: List<String>,
        val notes: String,
        val isFavorite: Boolean,
        val aiCategorized: Boolean,
        val createdAt: Long,
        val updatedAt: Long,
        val deletedAt: Long?,
    )

    @Serializable
    private data class LegacyV1MergedExpected(
        val count: Int,
        val addedCount: Int,
        val updatedCount: Int,
        val bookmark: ExpectedMergedBookmark,
    )

    @Serializable
    private data class ExpectedMergedBookmark(
        val canonicalUrl: String,
        val title: String,
        val domain: String,
        val subdomain: String,
        val folderPath: String,
        val tags: List<String>,
        val notes: String,
        val isFavorite: Boolean,
        val deletedAt: Long?,
    )

    @Serializable
    private data class RoundTripDataset(
        val exportedAt: Long,
        val islands: List<Island>,
        val islandTabs: List<IslandTab>,
        val bookmarks: List<Bookmark>,
    )

    private fun loadResourceText(path: String): String {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream(path)) {
            "Missing test classpath resource: $path"
        }
        return stream.bufferedReader().use { it.readText() }
    }

    private fun loadRules(): SmartRulesConfig =
        AtollJson.decodeFromString(
            SmartRulesConfig.serializer(),
            loadResourceText("spec/smart-rules.json"),
        )

    private fun loadVectors(): ImportExportVectorsFile =
        AtollJson.decodeFromString(
            ImportExportVectorsFile.serializer(),
            loadResourceText("spec/test-vectors/import-export-vectors.json"),
        )

    @Test
    fun `all Netscape HTML golden vectors pass including hierarchy preservation and skipped counts`() {
        val rules = loadRules()
        val vectors = loadVectors()
        assertTrue(vectors.netscapeHtmlCases.isNotEmpty())

        for (case in vectors.netscapeHtmlCases) {
            val result = NetscapeHtml.parseNetscapeHtml(
                html = case.html,
                rules = rules,
                nowMs = case.nowMs,
            )
            assertEquals("${case.id} skipped", case.expected.skipped, result.skipped)
            assertEquals("${case.id} bookmark count", case.expected.bookmarks.size, result.bookmarks.size)

            case.expected.bookmarks.forEachIndexed { idx, expected ->
                val actual = result.bookmarks[idx]
                assertTrue("${case.id}[$idx] valid UUIDv7", isValidUuidV7(actual.id))
                assertEquals("${case.id}[$idx] canonicalUrl", expected.canonicalUrl, actual.canonicalUrl)
                assertEquals("${case.id}[$idx] title", expected.title, actual.title)
                assertEquals("${case.id}[$idx] folderPath", expected.folderPath, actual.folderPath)
                assertEquals("${case.id}[$idx] domain", expected.domain, actual.domain)
                assertEquals("${case.id}[$idx] subdomain", expected.subdomain, actual.subdomain)
                assertEquals("${case.id}[$idx] createdAt", expected.createdAt, actual.createdAt)
            }
        }
    }

    @Test
    fun `all legacy NullVault v1 JSON migration vectors pass`() {
        val rules = loadRules()
        val vectors = loadVectors()
        assertTrue(vectors.legacyV1MigrationCases.isNotEmpty())

        for (case in vectors.legacyV1MigrationCases) {
            val rawString = AtollJson.encodeToString(JsonElement.serializer(), case.rawJson)
            val parsed = BackupJson.parseBackupJson(
                jsonContent = rawString,
                rules = rules,
                nowMs = case.nowMs,
            )

            case.expected?.let { exp ->
                assertEquals("${case.id} sourceVersion", exp.sourceVersion, parsed.sourceVersion)
                assertEquals("${case.id} skipped", exp.skipped, parsed.skipped)
                assertEquals("${case.id} islandsCount", exp.islandsCount, parsed.islands.size)
                assertEquals("${case.id} islandTabsCount", exp.islandTabsCount, parsed.islandTabs.size)
                assertEquals("${case.id} bookmarksCount", exp.bookmarks.size, parsed.bookmarks.size)

                exp.bookmarks.forEachIndexed { idx, expectedBm ->
                    val actual = parsed.bookmarks[idx]
                    assertTrue("${case.id}[$idx] valid UUIDv7", isValidUuidV7(actual.id))
                    assertEquals("${case.id}[$idx] canonicalUrl", expectedBm.canonicalUrl, actual.canonicalUrl)
                    assertEquals("${case.id}[$idx] title", expectedBm.title, actual.title)
                    assertEquals("${case.id}[$idx] domain", expectedBm.domain, actual.domain)
                    assertEquals("${case.id}[$idx] subdomain", expectedBm.subdomain, actual.subdomain)
                    assertEquals("${case.id}[$idx] folderPath", expectedBm.folderPath, actual.folderPath)
                    assertEquals("${case.id}[$idx] tags", expectedBm.tags, actual.tags)
                    assertEquals("${case.id}[$idx] notes", expectedBm.notes, actual.notes)
                    assertEquals("${case.id}[$idx] isFavorite", expectedBm.isFavorite, actual.isFavorite)
                    assertEquals("${case.id}[$idx] aiCategorized", expectedBm.aiCategorized, actual.aiCategorized)
                    assertEquals("${case.id}[$idx] createdAt", expectedBm.createdAt, actual.createdAt)
                    assertEquals("${case.id}[$idx] updatedAt", expectedBm.updatedAt, actual.updatedAt)
                    assertEquals("${case.id}[$idx] deletedAt", expectedBm.deletedAt, actual.deletedAt)
                }
            }

            case.expectedAfterMerge?.let { expMerge ->
                val merged = BackupJson.mergeImportedBookmarks(
                    existing = emptyList(),
                    incoming = parsed.bookmarks,
                    nowMs = case.nowMs,
                )
                assertEquals("${case.id} count", expMerge.count, merged.mergedList.size)
                assertEquals("${case.id} addedCount", expMerge.addedCount, merged.addedCount)
                assertEquals("${case.id} mergedCount", expMerge.updatedCount, merged.mergedCount)

                val actual = merged.mergedList.single()
                val expectedBm = expMerge.bookmark
                assertEquals("${case.id} canonicalUrl", expectedBm.canonicalUrl, actual.canonicalUrl)
                assertEquals("${case.id} title", expectedBm.title, actual.title)
                assertEquals("${case.id} domain", expectedBm.domain, actual.domain)
                assertEquals("${case.id} subdomain", expectedBm.subdomain, actual.subdomain)
                assertEquals("${case.id} folderPath", expectedBm.folderPath, actual.folderPath)
                assertEquals("${case.id} tags", expectedBm.tags, actual.tags)
                assertEquals("${case.id} notes", expectedBm.notes, actual.notes)
                assertEquals("${case.id} isFavorite", expectedBm.isFavorite, actual.isFavorite)
                assertEquals("${case.id} deletedAt", expectedBm.deletedAt, actual.deletedAt)
            }
        }
    }

    @Test
    fun `mergeImportedBookmarks is idempotent across repeated imports`() {
        val dataset = loadVectors().roundTripDataset
        val activeIncoming = dataset.bookmarks.filter { it.deletedAt == null }
        val tombstone = dataset.bookmarks.first { it.deletedAt != null }

        val firstPass = BackupJson.mergeImportedBookmarks(
            existing = listOf(tombstone),
            incoming = activeIncoming,
            nowMs = dataset.exportedAt,
        )
        assertEquals(activeIncoming.size, firstPass.addedCount)
        assertEquals(0, firstPass.mergedCount)
        assertTrue(firstPass.mergedList.any { it.id == tombstone.id && it.deletedAt == tombstone.deletedAt })

        val secondPass = BackupJson.mergeImportedBookmarks(
            existing = firstPass.mergedList,
            incoming = activeIncoming,
            nowMs = dataset.exportedAt + 1_000L,
        )
        assertEquals(0, secondPass.addedCount)
        assertEquals(activeIncoming.size, secondPass.mergedCount)
        assertEquals(firstPass.mergedList.size, secondPass.mergedList.size)
    }

    @Test
    fun `Netscape HTML round-trip export-parse-export is byte-for-byte identical`() {
        val rules = loadRules()
        val dataset = loadVectors().roundTripDataset

        val exported1 = NetscapeHtml.exportNetscapeHtml(dataset.bookmarks)
        assertFalse("Tombstone bookmark must not appear in HTML export", exported1.contains("deleted-item"))

        val parsed = NetscapeHtml.parseNetscapeHtml(
            html = exported1,
            rules = rules,
            nowMs = dataset.exportedAt,
        )
        assertEquals(0, parsed.skipped)
        assertEquals(dataset.bookmarks.count { it.deletedAt == null }, parsed.bookmarks.size)

        val exported2 = NetscapeHtml.exportNetscapeHtml(parsed.bookmarks)
        assertEquals(exported1, exported2)
    }

    @Test
    fun `BackupExportV2 JSON round-trip excludes deleted tombstones by default and preserves active data`() {
        val rules = loadRules()
        val dataset = loadVectors().roundTripDataset

        val exported = BackupJson.exportBackupV2(
            islands = dataset.islands,
            islandTabs = dataset.islandTabs,
            bookmarks = dataset.bookmarks,
            exportedAt = dataset.exportedAt,
            includeDeleted = false,
        )
        assertEquals(2, exported.schemaVersion)
        assertEquals(dataset.islands.size, exported.islands.size)
        assertEquals(dataset.islandTabs.size, exported.islandTabs.size)
        assertEquals(dataset.bookmarks.count { it.deletedAt == null }, exported.bookmarks.size)

        val serialized = AtollJson.encodeToString(BackupExportV2.serializer(), exported)
        val reimported = BackupJson.parseBackupJson(
            jsonContent = serialized,
            rules = rules,
            nowMs = dataset.exportedAt + 500L,
        )
        assertEquals(2, reimported.sourceVersion)
        assertEquals(0, reimported.skipped)
        assertEquals(exported.islands, reimported.islands)
        assertEquals(exported.islandTabs, reimported.islandTabs)
        assertEquals(exported.bookmarks.map { it.canonicalUrl }, reimported.bookmarks.map { it.canonicalUrl })
    }
}
