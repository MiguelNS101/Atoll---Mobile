package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.IslandStatus
import com.example.core.SyncEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.local.SmartRulesLoader
import com.example.data.local.toDomain
import com.example.data.repository.AddTabStatus
import com.example.data.repository.BookmarksUseCases
import com.example.data.repository.IslandBookmarkBridgeUseCases
import com.example.data.repository.IslandsUseCases
import com.example.data.repository.OutboxRepository
import com.example.data.repository.PromoteAfterAction
import com.example.data.repository.SaveBookmarkInput
import com.example.data.repository.SaveBookmarkUseCase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IslandsAndVaultUseCasesTest {

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var outboxRepository: OutboxRepository
    private lateinit var saveBookmarkUseCase: SaveBookmarkUseCase
    private lateinit var islandsUseCases: IslandsUseCases
    private lateinit var bookmarksUseCases: BookmarksUseCases
    private lateinit var bridgeUseCases: IslandBookmarkBridgeUseCases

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
        islandsUseCases = IslandsUseCases(database, outboxRepository, rules)
        bookmarksUseCases = BookmarksUseCases(database, outboxRepository, rules)
        bridgeUseCases = IslandBookmarkBridgeUseCases(
            database = database,
            islandsUseCases = islandsUseCases,
            bookmarksUseCases = bookmarksUseCases,
            saveBookmarkUseCase = saveBookmarkUseCase,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `scenario 1 tab deduplication in same island strips utm params and updates without duplicating`() = runTest {
        val t0 = 1_735_690_000_000L
        val t1 = t0 + 1_000L
        val t2 = t0 + 2_000L

        val island = islandsUseCases.createIsland("Android Dev", colorToken = "cyan", nowMs = t0)

        val first = islandsUseCases.addTabToIsland(
            islandId = island.id,
            url = "https://developer.android.com/compose?utm_source=twitter",
            title = null,
            sourceDevice = "android-1",
            nowMs = t1,
        )
        assertEquals(AddTabStatus.CREATED, first.status)

        val second = islandsUseCases.addTabToIsland(
            islandId = island.id,
            url = "https://developer.android.com/compose/",
            title = "Jetpack Compose Official",
            isPinned = true,
            sourceDevice = "android-1",
            nowMs = t2,
        )
        assertEquals(AddTabStatus.UPDATED, second.status)
        assertEquals(first.tab.id, second.tab.id)
        assertEquals("Jetpack Compose Official", second.tab.title)
        assertTrue(second.tab.isPinned)

        val activeTabs = database.islandDao().getActiveTabsByIsland(island.id)
        assertEquals(1, activeTabs.size)

        val outboxEntry = database.syncOutboxDao().getEntry(SyncEntityType.ISLAND_TAB.wireValue, first.tab.id)
        assertNotNull(outboxEntry)
        assertEquals(t2, outboxEntry!!.updatedAt)
    }

    @Test
    fun `scenario 2 reordering 3 tabs updates sortOrder 0 1 2 and sync_outbox`() = runTest {
        val t0 = 1_735_690_100_000L
        val reorderTs = t0 + 5_000L

        val island = islandsUseCases.createIsland("Leitura", nowMs = t0)
        val tabA = islandsUseCases.addTabToIsland(island.id, "https://example.com/a", "A", sourceDevice = "dev", nowMs = t0 + 1).tab
        val tabB = islandsUseCases.addTabToIsland(island.id, "https://example.com/b", "B", sourceDevice = "dev", nowMs = t0 + 2).tab
        val tabC = islandsUseCases.addTabToIsland(island.id, "https://example.com/c", "C", sourceDevice = "dev", nowMs = t0 + 3).tab

        islandsUseCases.reorderIslandTabs(
            islandId = island.id,
            orderedTabIds = listOf(tabC.id, tabA.id, tabB.id),
            nowMs = reorderTs,
        )

        val reordered = database.islandDao().getActiveTabsByIsland(island.id)
        assertEquals(listOf(tabC.id, tabA.id, tabB.id), reordered.map { it.id })
        assertEquals(listOf(0, 1, 2), reordered.map { it.sortOrder })

        for (tabId in listOf(tabC.id, tabA.id, tabB.id)) {
            val outbox = database.syncOutboxDao().getEntry(SyncEntityType.ISLAND_TAB.wireValue, tabId)
            assertEquals(reorderTs, outbox?.updatedAt)
        }
    }

    @Test
    fun `scenario 3 inline bookmark editing updates title folderPath notes isFavorite and outbox`() = runTest {
        val t0 = 1_735_690_200_000L
        val tEdit = t0 + 10_000L

        val created = saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://kotlinlang.org/docs/home.html", title = "Kotlin"),
            nowMs = t0,
        ).bookmark

        val updated = bookmarksUseCases.updateBookmark(
            bookmarkId = created.id,
            title = "Kotlin Docs Oficial",
            folderPath = "  /Trabalho//Dev/Kotlin/ ",
            notes = "Revisar coroutines",
            isFavorite = true,
            nowMs = tEdit,
        )
        assertNotNull(updated)
        assertEquals("Kotlin Docs Oficial", updated!!.title)
        assertEquals("Trabalho/Dev/Kotlin", updated.folderPath)
        assertEquals("Revisar coroutines", updated.notes)
        assertTrue(updated.isFavorite)

        val outbox = database.syncOutboxDao().getEntry(SyncEntityType.BOOKMARK.wireValue, created.id)
        assertEquals(tEdit, outbox?.updatedAt)
    }

    @Test
    fun `scenario 4 batchMove batchAddTags cap 8 and batchDelete write tombstones and outbox`() = runTest {
        val t0 = 1_735_690_300_000L
        val b1 = saveBookmarkUseCase(
            SaveBookmarkInput(
                url = "https://example.com/1",
                title = "Item 1",
                extraTags = listOf("t1", "t2", "t3", "t4", "t5", "t6"),
            ),
            nowMs = t0,
        ).bookmark
        val b2 = saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://example.com/2", title = "Item 2"),
            nowMs = t0 + 1,
        ).bookmark

        val moved = bookmarksUseCases.batchMoveBookmarks(
            bookmarkIds = listOf(b1.id, b2.id),
            targetFolderPath = "Projetos/Atoll",
            nowMs = t0 + 100,
        )
        assertEquals(2, moved)
        assertEquals("Projetos/Atoll", database.bookmarkDao().getById(b1.id)?.folderPath)
        assertEquals("Projetos/Atoll", database.bookmarkDao().getById(b2.id)?.folderPath)

        val tagged = bookmarksUseCases.batchAddTagsToBookmarks(
            bookmarkIds = listOf(b1.id, b2.id),
            extraTags = listOf("extra1", "extra2", "extra3", "extra4"),
            nowMs = t0 + 200,
        )
        assertEquals(2, tagged)
        val b1AfterTags = database.bookmarkDao().getById(b1.id)!!.toDomain()
        val b2AfterTags = database.bookmarkDao().getById(b2.id)!!.toDomain()
        assertTrue("Expected max 8 tags on b1, got ${b1AfterTags.tags.size}", b1AfterTags.tags.size <= 8)
        assertTrue("extra1" in b2AfterTags.tags)

        val deleteTs = t0 + 300
        val deletedCount = bookmarksUseCases.batchDeleteBookmarks(
            bookmarkIds = listOf(b1.id, b2.id),
            nowMs = deleteTs,
        )
        assertEquals(2, deletedCount)
        assertEquals(0, database.bookmarkDao().getAllActive().size)
        assertEquals(deleteTs, database.bookmarkDao().getById(b1.id)?.deletedAt)
        assertEquals(deleteTs, database.bookmarkDao().getById(b2.id)?.deletedAt)
        assertEquals(deleteTs, database.syncOutboxDao().getEntry(SyncEntityType.BOOKMARK.wireValue, b1.id)?.updatedAt)
        assertEquals(deleteTs, database.syncOutboxDao().getEntry(SyncEntityType.BOOKMARK.wireValue, b2.id)?.updatedAt)
    }

    @Test
    fun `scenario 5 promoteIslandToFolder merges existing bookmark creates new ones and parks island`() = runTest {
        val t0 = 1_735_690_400_000L
        val promoteTs = t0 + 5_000L

        val existing = saveBookmarkUseCase(
            SaveBookmarkInput(
                url = "https://github.com/atoll/core",
                title = "Atoll Core",
                folderPath = "Trabalho/Core",
                extraTags = listOf("prioridade"),
            ),
            nowMs = t0,
        ).bookmark

        val island = islandsUseCases.createIsland("Sprint 2", colorToken = "green", nowMs = t0 + 1)
        islandsUseCases.addTabToIsland(island.id, "https://github.com/atoll/core?utm_source=tab", "Atoll Core", sourceDevice = "dev", nowMs = t0 + 2)
        islandsUseCases.addTabToIsland(island.id, "https://developer.android.com/compose", "Compose", sourceDevice = "dev", nowMs = t0 + 3)
        islandsUseCases.addTabToIsland(island.id, "https://docs.rs/axum", "Axum", sourceDevice = "dev", nowMs = t0 + 4)

        val result = bridgeUseCases.promoteIslandToFolder(
            islandId = island.id,
            afterAction = PromoteAfterAction.PARK,
            nowMs = promoteTs,
        )

        assertEquals("Ilhas/Sprint 2", result.folderPath)
        assertEquals(2, result.createdCount)
        assertEquals(1, result.mergedCount)

        val mergedExisting = database.bookmarkDao().getById(existing.id)!!.toDomain()
        assertEquals("Trabalho/Core", mergedExisting.folderPath)
        assertTrue("prioridade" in mergedExisting.tags)
        assertTrue("dev" in mergedExisting.tags)

        val parkedIsland = database.islandDao().getIslandById(island.id)!!.toDomain()
        assertEquals(IslandStatus.PARKED, parkedIsland.status)
    }

    @Test
    fun `scenario 6 openFolderAsIsland collects subfolders recursively without duplicates`() = runTest {
        val t0 = 1_735_690_500_000L

        saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://developer.android.com/compose", title = "Compose", folderPath = "Trabalho/Dev"),
            nowMs = t0,
        )
        saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://developer.android.com/room", title = "Room", folderPath = "Trabalho/Dev/Android"),
            nowMs = t0 + 1,
        )
        saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://docs.rs/axum", title = "Axum", folderPath = "Trabalho/Dev/Backend"),
            nowMs = t0 + 2,
        )
        saveBookmarkUseCase(
            SaveBookmarkInput(url = "https://example.com/other", title = "Other", folderPath = "Pessoal/Dev"),
            nowMs = t0 + 3,
        )

        val opened = bridgeUseCases.openFolderAsIsland(
            folderPath = "Trabalho/Dev",
            includeSubfolders = true,
            colorToken = "purple",
            sourceDevice = "android-1",
            nowMs = t0 + 100,
        )

        assertEquals("Dev", opened.island.name)
        assertEquals(3, opened.tabCount)

        val tabs = database.islandDao().getActiveTabsByIsland(opened.island.id)
        assertEquals(3, tabs.size)
        assertEquals(3, tabs.map { it.canonicalUrl }.toSet().size)
    }
}
