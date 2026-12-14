package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.core.SyncEntityType
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.local.SmartRulesLoader
import com.example.data.repository.OutboxRepository
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkStatus
import com.example.data.repository.SaveBookmarkUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtollDatabaseTest {

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var outboxRepository: OutboxRepository
    private lateinit var saveBookmarkUseCase: SaveBookmarkUseCase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()
        val rules = SmartRulesLoader.load(context)
        outboxRepository = OutboxRepository(database)
        saveBookmarkUseCase = SaveBookmarkUseCase(outboxRepository, rules)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `test 1 creation categorizes automatically and writes single sync_outbox entry`() = runTest {
        val nowMs = 1_735_689_600_000L
        val result = saveBookmarkUseCase(
            input = SaveBookmarkInput(
                url = "https://github.com/org/repo?utm_source=android",
            ),
            nowMs = nowMs,
        )

        assertEquals(SaveBookmarkStatus.CREATED, result.status)
        assertEquals("https://github.com/org/repo", result.bookmark.canonicalUrl)
        assertEquals("github.com", result.bookmark.domain)
        assertEquals("@", result.bookmark.subdomain)
        assertEquals("Dev & Tech", result.bookmark.folderPath)
        assertTrue(result.bookmark.tags.contains("dev"))
        assertTrue(result.bookmark.tags.contains("github"))

        val stored = database.bookmarkDao().getById(result.bookmark.id)
        assertNotNull(stored)
        assertEquals("https://github.com/org/repo", stored!!.canonicalUrl)

        val outboxBatch = database.syncOutboxDao().getBatch(10)
        assertEquals(1, outboxBatch.size)
        assertEquals(SyncEntityType.BOOKMARK.wireValue, outboxBatch.single().entityType)
        assertEquals(result.bookmark.id, outboxBatch.single().entityId)
        assertEquals(nowMs, outboxBatch.single().updatedAt)
    }

    @Test
    fun `test 2 deduplication with com_br PSL merges tags and keeps single active record`() = runTest {
        val t1 = 1_735_689_610_000L
        val t2 = 1_735_689_620_000L

        val first = saveBookmarkUseCase(
            input = SaveBookmarkInput(
                url = "https://docs.meusite.com.br/guia/",
                extraTags = listOf("estudo"),
            ),
            nowMs = t1,
        )
        assertEquals(SaveBookmarkStatus.CREATED, first.status)

        val second = saveBookmarkUseCase(
            input = SaveBookmarkInput(
                url = "https://docs.meusite.com.br/guia?fbclid=123",
                extraTags = listOf("kotlin"),
            ),
            nowMs = t2,
        )
        assertEquals(SaveBookmarkStatus.MERGED, second.status)
        assertEquals(first.bookmark.id, second.bookmark.id)
        assertEquals("meusite.com.br", second.bookmark.domain)
        assertEquals("docs", second.bookmark.subdomain)
        assertTrue("Expected tag 'estudo' in ${second.bookmark.tags}", "estudo" in second.bookmark.tags)
        assertTrue("Expected tag 'kotlin' in ${second.bookmark.tags}", "kotlin" in second.bookmark.tags)

        val activeBookmarks = database.bookmarkDao().getAllActive()
        assertEquals(1, activeBookmarks.size)
        assertEquals("https://docs.meusite.com.br/guia", activeBookmarks.single().canonicalUrl)

        val outboxBatch = database.syncOutboxDao().getBatch(10)
        assertEquals(1, outboxBatch.size)
        assertEquals(t2, outboxBatch.single().updatedAt)
    }

    @Test
    fun `test 3 partial unique index allows recreating same URL after soft delete`() = runTest {
        val t0 = 1_735_689_600_000L
        val now1 = 1_735_689_650_000L
        val now2 = 1_735_689_700_000L

        val first = saveBookmarkUseCase(
            input = SaveBookmarkInput(
                url = "https://kotlinlang.org/docs/coroutines-overview.html",
                title = "Coroutines",
            ),
            nowMs = t0,
        )
        assertEquals(SaveBookmarkStatus.CREATED, first.status)

        val deleted = outboxRepository.softDeleteEntity(
            entityType = SyncEntityType.BOOKMARK.wireValue,
            entityId = first.bookmark.id,
            nowMs = now1,
        )
        assertTrue(deleted)

        val recreated = saveBookmarkUseCase(
            input = SaveBookmarkInput(
                url = "https://kotlinlang.org/docs/coroutines-overview.html",
                title = "Coroutines Recreated",
            ),
            nowMs = now2,
        )
        assertEquals(SaveBookmarkStatus.CREATED, recreated.status)
        assertNotEquals(first.bookmark.id, recreated.bookmark.id)

        val allRecords = database.bookmarkDao().getAll()
        assertEquals(2, allRecords.size)

        val oldEntity = database.bookmarkDao().getById(first.bookmark.id)
        val newEntity = database.bookmarkDao().getById(recreated.bookmark.id)
        assertNotNull(oldEntity)
        assertNotNull(newEntity)
        assertEquals(now1, oldEntity!!.deletedAt)
        assertNull(newEntity!!.deletedAt)

        val activeOnly = database.bookmarkDao().getAllActive()
        assertEquals(1, activeOnly.size)
        assertEquals(recreated.bookmark.id, activeOnly.single().id)
    }

    @Test
    fun `test 4 island soft delete cascades tombstone to child tabs and writes 3 outbox entries`() = runTest {
        val createdAt = 1_735_689_600_000L
        val deleteAt = 1_735_689_900_000L

        val island = Island(
            id = generateUuidV7(createdAt),
            name = "Pesquisa Android",
            colorToken = ColorToken.CYAN,
            icon = "layers",
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = true,
            createdAt = createdAt,
            updatedAt = createdAt,
            deletedAt = null,
        )
        outboxRepository.upsertIsland(island, nowMs = createdAt)

        val tab1 = IslandTab(
            id = generateUuidV7(createdAt + 1),
            islandId = island.id,
            url = "https://developer.android.com/jetpack/compose",
            canonicalUrl = "https://developer.android.com/jetpack/compose",
            title = "Jetpack Compose",
            domain = "android.com",
            faviconUrl = null,
            sortOrder = 0,
            isPinned = false,
            sourceDevice = "android-test",
            createdAt = createdAt + 1,
            updatedAt = createdAt + 1,
            deletedAt = null,
        )
        val tab2 = IslandTab(
            id = generateUuidV7(createdAt + 2),
            islandId = island.id,
            url = "https://developer.android.com/training/data-storage/room",
            canonicalUrl = "https://developer.android.com/training/data-storage/room",
            title = "Room Persistence",
            domain = "android.com",
            faviconUrl = null,
            sortOrder = 1,
            isPinned = false,
            sourceDevice = "android-test",
            createdAt = createdAt + 2,
            updatedAt = createdAt + 2,
            deletedAt = null,
        )
        outboxRepository.upsertIslandTab(tab1, nowMs = createdAt + 1)
        outboxRepository.upsertIslandTab(tab2, nowMs = createdAt + 2)

        val deleted = outboxRepository.softDeleteEntity(
            entityType = SyncEntityType.ISLAND.wireValue,
            entityId = island.id,
            nowMs = deleteAt,
        )
        assertTrue(deleted)

        val storedIsland = database.islandDao().getIslandById(island.id)
        val storedTab1 = database.islandDao().getTabById(tab1.id)
        val storedTab2 = database.islandDao().getTabById(tab2.id)

        assertEquals(deleteAt, storedIsland?.deletedAt)
        assertEquals(deleteAt, storedIsland?.updatedAt)
        assertEquals(deleteAt, storedTab1?.deletedAt)
        assertEquals(deleteAt, storedTab1?.updatedAt)
        assertEquals(deleteAt, storedTab2?.deletedAt)
        assertEquals(deleteAt, storedTab2?.updatedAt)

        val outboxEntries = database.syncOutboxDao().getBatch(10)
        assertEquals(3, outboxEntries.size)
        val expectedKeys = setOf(
            SyncEntityType.ISLAND.wireValue to island.id,
            SyncEntityType.ISLAND_TAB.wireValue to tab1.id,
            SyncEntityType.ISLAND_TAB.wireValue to tab2.id,
        )
        assertEquals(expectedKeys, outboxEntries.map { it.entityType to it.entityId }.toSet())
        assertTrue(outboxEntries.all { it.updatedAt == deleteAt })
    }
}
