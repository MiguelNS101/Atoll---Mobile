package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.SmartRulesConfig
import com.example.core.SyncEntityType
import com.example.core.UrlNormalizer
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.local.SmartRulesLoader
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.repository.IslandsUseCases
import com.example.data.repository.MaintenanceUseCases
import com.example.data.repository.OutboxRepository
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MaintenanceUseCasesTest {

    @Serializable
    private data class ImportExportVectorsFixture(
        val netscapeHtmlCases: List<NetscapeHtmlFixtureCase>,
        val legacyV1MigrationCases: List<LegacyV1FixtureCase>,
    )

    @Serializable
    private data class NetscapeHtmlFixtureCase(
        val id: String,
        val nowMs: Long,
        val html: String,
    )

    @Serializable
    private data class LegacyV1FixtureCase(
        val id: String,
        val nowMs: Long,
        val rawJson: JsonElement,
    )

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var rules: SmartRulesConfig
    private lateinit var outboxRepository: OutboxRepository
    private lateinit var islandsUseCases: IslandsUseCases
    private lateinit var maintenanceUseCases: MaintenanceUseCases

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = createInMemoryDb()
        rules = SmartRulesLoader.load(context)
        outboxRepository = OutboxRepository(database)
        islandsUseCases = IslandsUseCases(database, outboxRepository, rules)
        maintenanceUseCases = MaintenanceUseCases(database, rules)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun createInMemoryDb(): AtollDatabase =
        Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()

    private fun loadVectors(): ImportExportVectorsFixture {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("spec/test-vectors/import-export-vectors.json"),
        ) { "Missing spec/test-vectors/import-export-vectors.json on test classpath" }
        val text = stream.bufferedReader().use { it.readText() }
        return AtollJson.decodeFromString(ImportExportVectorsFixture.serializer(), text)
    }

    private fun buildRawBookmark(
        url: String,
        title: String,
        folderPath: String,
        tags: List<String>,
        aiCategorized: Boolean,
        nowMs: Long,
    ): Bookmark {
        val norm = UrlNormalizer.normalizeUrl(url, rules.trackingParams)
        return Bookmark(
            id = generateUuidV7(nowMs),
            url = norm.url,
            canonicalUrl = norm.canonicalUrl,
            title = title,
            domain = norm.domain,
            subdomain = norm.subdomain,
            folderPath = folderPath,
            tags = tags,
            notes = "",
            faviconUrl = null,
            isFavorite = false,
            aiCategorized = aiCategorized,
            createdAt = nowMs,
            updatedAt = nowMs,
            deletedAt = null,
        )
    }

    @Test
    fun `test 1 smart organizer incremental processes only pending preserves custom folder and enqueues only changed`() = runTest {
        val t0 = 1_735_700_000_000L
        val t1 = t0 + 5_000L

        val bmA = buildRawBookmark(
            url = "https://github.com/atoll/android-core",
            title = "Atoll Android Core",
            folderPath = "Geral",
            tags = emptyList(),
            aiCategorized = false,
            nowMs = t0,
        )
        val bmB = buildRawBookmark(
            url = "https://www.youtube.com/watch?v=abc123",
            title = "Apresentação Cliente",
            folderPath = "Trabalho/Clientes",
            tags = emptyList(),
            aiCategorized = false,
            nowMs = t0 + 1L,
        )
        val bmC = buildRawBookmark(
            url = "https://example.org/caderno",
            title = "Caderno Pessoal",
            folderPath = "Estudos",
            tags = listOf("manual"),
            aiCategorized = true,
            nowMs = t0 + 2L,
        )

        // Seed directly into bookmarks table so sync_outbox starts empty
        database.bookmarkDao().upsertAll(listOf(bmA.toEntity(), bmB.toEntity(), bmC.toEntity()))

        val report = maintenanceUseCases.runSmartOrganizer(onlyPending = true, nowMs = t1)

        assertEquals(3, report.totalActive)
        assertEquals(2, report.analyzedCount)
        assertEquals(2, report.updatedCount)
        assertEquals(1, report.skippedCount)

        val updatedA = database.bookmarkDao().getById(bmA.id)!!.toDomain()
        val updatedB = database.bookmarkDao().getById(bmB.id)!!.toDomain()
        val untouchedC = database.bookmarkDao().getById(bmC.id)!!.toDomain()

        assertEquals("Dev & Tech", updatedA.folderPath)
        assertTrue(updatedA.aiCategorized)
        assertTrue(updatedA.tags.containsAll(listOf("dev", "tech", "github")))
        assertTrue(updatedA.tags.size <= rules.limits.maxTagsPerBookmark)

        assertEquals("Trabalho/Clientes", updatedB.folderPath)
        assertTrue(updatedB.aiCategorized)
        assertTrue(updatedB.tags.containsAll(listOf("video", "midia", "youtube")))
        assertTrue(updatedB.tags.size <= rules.limits.maxTagsPerBookmark)

        assertEquals("Estudos", untouchedC.folderPath)
        assertEquals(listOf("manual"), untouchedC.tags)
        assertEquals(t0 + 2L, untouchedC.updatedAt)

        val outbox = database.syncOutboxDao().getBatch(50)
        assertEquals(2, outbox.size)
        assertEquals(setOf(bmA.id, bmB.id), outbox.map { it.entityId }.toSet())
        assertTrue(outbox.all { it.entityType == SyncEntityType.BOOKMARK.wireValue })
    }

    @Test
    fun `test 2 smart organizer full analyzes all active bookmarks without overwriting custom folders`() = runTest {
        val t0 = 1_735_701_000_000L
        val t1 = t0 + 5_000L

        val bmA = buildRawBookmark(
            url = "https://github.com/atoll/android-core",
            title = "Atoll Android Core",
            folderPath = "Geral",
            tags = emptyList(),
            aiCategorized = false,
            nowMs = t0,
        )
        val bmB = buildRawBookmark(
            url = "https://www.youtube.com/watch?v=abc123",
            title = "Apresentação Cliente",
            folderPath = "Trabalho/Clientes",
            tags = emptyList(),
            aiCategorized = false,
            nowMs = t0 + 1L,
        )
        val bmC = buildRawBookmark(
            url = "https://example.org/caderno",
            title = "Caderno Pessoal",
            folderPath = "Estudos",
            tags = listOf("manual"),
            aiCategorized = true,
            nowMs = t0 + 2L,
        )

        database.bookmarkDao().upsertAll(listOf(bmA.toEntity(), bmB.toEntity(), bmC.toEntity()))

        val report = maintenanceUseCases.runSmartOrganizer(onlyPending = false, nowMs = t1)

        assertEquals(3, report.totalActive)
        assertEquals(3, report.analyzedCount)
        assertEquals(0, report.skippedCount)

        val updatedA = database.bookmarkDao().getById(bmA.id)!!.toDomain()
        val updatedB = database.bookmarkDao().getById(bmB.id)!!.toDomain()
        val updatedC = database.bookmarkDao().getById(bmC.id)!!.toDomain()

        assertEquals("Dev & Tech", updatedA.folderPath)
        assertEquals("Trabalho/Clientes", updatedB.folderPath)
        assertEquals("Estudos", updatedC.folderPath)
        assertTrue(updatedC.tags.contains("manual"))
        assertTrue(updatedC.aiCategorized)
    }

    @Test
    fun `test 3 netscape html hierarchical import skips invalid schemes writes outbox and is idempotent`() = runTest {
        val vectors = loadVectors()
        val html01 = vectors.netscapeHtmlCases.first { it.id == "HTML-01" }
        val html04 = vectors.netscapeHtmlCases.first { it.id == "HTML-04" }

        // Combine hierarchical HTML-01 + invalid schemes from HTML-04 to validate everything cleanly
        val firstRunHierarchy = maintenanceUseCases.importNetscapeHtml(
            htmlContent = html01.html,
            nowMs = html01.nowMs,
        )
        assertEquals(2, firstRunHierarchy.addedCount)
        assertEquals(0, firstRunHierarchy.mergedCount)
        assertEquals(0, firstRunHierarchy.skippedInvalid)

        val firstRunBlockedSchemes = maintenanceUseCases.importNetscapeHtml(
            htmlContent = html04.html,
            nowMs = html04.nowMs + 1_000L,
        )
        assertEquals(1, firstRunBlockedSchemes.addedCount)
        assertEquals(0, firstRunBlockedSchemes.mergedCount)
        assertEquals(2, firstRunBlockedSchemes.skippedInvalid)

        val activeAfterFirst = database.bookmarkDao().getAllActive().map { it.toDomain() }
        assertEquals(3, activeAfterFirst.size)
        val folderByUrl = activeAfterFirst.associate { it.canonicalUrl to it.folderPath }
        assertEquals("Trabalho/Dev/Android", folderByUrl["https://developer.android.com/compose"])
        assertEquals("Pessoal/Dev/Android", folderByUrl["https://kotlinlang.org/docs/android-overview.html"])
        assertEquals("Geral", folderByUrl["https://github.com/atoll/spec"])

        val outboxAfterFirst = database.syncOutboxDao().getBatch(50)
        assertEquals(3, outboxAfterFirst.size)
        assertEquals(
            activeAfterFirst.map { it.id }.toSet(),
            outboxAfterFirst.map { it.entityId }.toSet(),
        )

        // Second import of both HTML payloads must be idempotent (addedCount == 0, constant count)
        val secondRunHierarchy = maintenanceUseCases.importNetscapeHtml(
            htmlContent = html01.html,
            nowMs = html01.nowMs + 2_000L,
        )
        assertEquals(0, secondRunHierarchy.addedCount)
        assertEquals(2, secondRunHierarchy.mergedCount)
        assertEquals(0, secondRunHierarchy.skippedInvalid)

        val secondRunBlockedSchemes = maintenanceUseCases.importNetscapeHtml(
            htmlContent = html04.html,
            nowMs = html04.nowMs + 3_000L,
        )
        assertEquals(0, secondRunBlockedSchemes.addedCount)
        assertEquals(1, secondRunBlockedSchemes.mergedCount)
        assertEquals(2, secondRunBlockedSchemes.skippedInvalid)

        val activeAfterSecond = database.bookmarkDao().getAllActive().map { it.toDomain() }
        assertEquals(3, activeAfterSecond.size)

        // Export HTML payload check
        val exportedHtml = maintenanceUseCases.exportNetscapeHtml(nowMs = html01.nowMs + 4_000L)
        assertEquals("atoll_bookmarks_${html01.nowMs + 4_000L}.html", exportedHtml.filename)
        assertEquals("text/html", exportedHtml.mimeType)
        assertEquals(3, exportedHtml.itemCount)
        assertTrue(exportedHtml.content.contains("Trabalho"))
        assertTrue(exportedHtml.content.contains("Pessoal"))
    }

    @Test
    fun `test 4 legacy nullvault v1 migration and json v2 round trip filters tombstones across clean db`() = runTest {
        val vectors = loadVectors()
        val v1Case = vectors.legacyV1MigrationCases.first { it.id == "V1-01" }
        val v1JsonString = AtollJson.encodeToString(JsonElement.serializer(), v1Case.rawJson)

        val t0 = v1Case.nowMs
        val t1 = t0 + 1_000L
        val t2 = t0 + 2_000L
        val t3 = t0 + 3_000L
        val t4 = t0 + 4_000L

        // 1. Import legacy NullVault v1 JSON
        val v1Report = maintenanceUseCases.importBackupJson(
            jsonContent = v1JsonString,
            nowMs = t0,
        )
        assertEquals(1, v1Report.sourceVersion)
        assertEquals(1, v1Report.bookmarksAdded)
        assertEquals(0, v1Report.bookmarksMerged)
        assertEquals(0, v1Report.islandsImported)
        assertEquals(0, v1Report.tabsImported)
        assertEquals(0, v1Report.skipped)

        val migratedBookmark = database.bookmarkDao().getAllActive().single().toDomain()
        assertEquals("https://docs.meusite.com.br/api/auth?a=1&z=2", migratedBookmark.canonicalUrl)
        assertEquals("meusite.com.br", migratedBookmark.domain)
        assertEquals("docs", migratedBookmark.subdomain)
        assertEquals("Trabalho/Dev/Backend", migratedBookmark.folderPath)
        assertEquals(listOf("dev", "github", "kotlin", "api"), migratedBookmark.tags)
        assertEquals("Usar token Bearer na v2", migratedBookmark.notes)
        assertTrue(migratedBookmark.isFavorite)

        // 2. Add 1 island + 2 tabs, and 1 extra bookmark that gets soft-deleted (tombstone)
        val island = islandsUseCases.createIsland(
            name = "Sprint Android",
            colorToken = "purple",
            icon = "code",
            nowMs = t1,
        )
        islandsUseCases.addTabToIsland(
            islandId = island.id,
            url = "https://developer.android.com/jetpack/compose",
            title = "Jetpack Compose",
            sourceDevice = "android-test",
            nowMs = t1 + 10L,
        )
        islandsUseCases.addTabToIsland(
            islandId = island.id,
            url = "https://kotlinlang.org/docs/coroutines-overview.html",
            title = "Coroutines",
            sourceDevice = "android-test",
            nowMs = t1 + 20L,
        )

        val tombstoneBookmark = buildRawBookmark(
            url = "https://example.com/obsoleto",
            title = "Link Obsoleto",
            folderPath = "Arquivo",
            tags = listOf("antigo"),
            aiCategorized = true,
            nowMs = t1 + 30L,
        )
        outboxRepository.upsertBookmark(tombstoneBookmark, nowMs = t1 + 30L)
        assertTrue(
            outboxRepository.softDeleteEntity(
                entityType = SyncEntityType.BOOKMARK.wireValue,
                entityId = tombstoneBookmark.id,
                nowMs = t2,
            ),
        )

        // Confirm tombstone exists in source DB (2 total rows, 1 active)
        assertEquals(2, database.bookmarkDao().getAll().size)
        assertEquals(1, database.bookmarkDao().getAllActive().size)

        // 3. Export Backup JSON v2 (must exclude deleted tombstones)
        val exported = maintenanceUseCases.exportBackupJsonV2(nowMs = t3)
        assertEquals("atoll_backup_v2_$t3.json", exported.filename)
        assertEquals("application/json", exported.mimeType)
        assertEquals(4, exported.itemCount) // 1 island + 2 tabs + 1 active bookmark
        assertFalse("Tombstone must be filtered out of JSON v2 export", exported.content.contains("obsoleto"))

        // 4. Import exported JSON v2 into a second clean in-memory Room DB
        val cleanDb = createInMemoryDb()
        try {
            val cleanMaintenance = MaintenanceUseCases(cleanDb, rules)
            val v2Report = cleanMaintenance.importBackupJson(
                jsonContent = exported.content,
                nowMs = t4,
            )

            assertEquals(2, v2Report.sourceVersion)
            assertEquals(1, v2Report.bookmarksAdded)
            assertEquals(0, v2Report.bookmarksMerged)
            assertEquals(1, v2Report.islandsImported)
            assertEquals(2, v2Report.tabsImported)
            assertEquals(0, v2Report.skipped)

            // Active entities converge 100% and tombstone is absent
            val db1Islands = database.islandDao().getAllIslands().filter { it.deletedAt == null }.map { it.toDomain() }
            val db2Islands = cleanDb.islandDao().getAllIslands().map { it.toDomain() }
            assertEquals(db1Islands, db2Islands)

            val db1Tabs = database.islandDao().getAllTabs().filter { it.deletedAt == null }.map { it.toDomain() }
            val db2Tabs = cleanDb.islandDao().getAllTabs().map { it.toDomain() }
            assertEquals(db1Tabs, db2Tabs)

            val db1Bookmarks = database.bookmarkDao().getAllActive().map { it.toDomain() }
            val db2AllBookmarks = cleanDb.bookmarkDao().getAll().map { it.toDomain() }
            assertEquals(1, db2AllBookmarks.size)
            assertEquals(db1Bookmarks, db2AllBookmarks)
            assertNotNull(cleanDb.bookmarkDao().getById(migratedBookmark.id))

            // Outbox in clean DB contains all 4 imported entities (1 bookmark + 1 island + 2 tabs)
            val cleanOutbox = cleanDb.syncOutboxDao().getBatch(50)
            assertEquals(4, cleanOutbox.size)
        } finally {
            cleanDb.close()
        }
    }
}
