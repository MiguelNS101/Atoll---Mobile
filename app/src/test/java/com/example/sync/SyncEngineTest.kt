package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.Bookmark
import com.example.core.ColorToken
import com.example.core.E2eeMeta
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.core.SyncEntityType
import com.example.core.SyncRecord
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.repository.OutboxRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class SyncEngineTest {

    private lateinit var context: Context
    private lateinit var dbA: AtollDatabase
    private lateinit var dbB: AtollDatabase
    private lateinit var outboxA: OutboxRepository
    private lateinit var outboxB: OutboxRepository

    private class InMemorySyncHub : SyncAdapter {
        override val driverId: SyncDriverId = SyncDriverId.LAN

        val recordsById = LinkedHashMap<String, Pair<Long, SyncRecord>>()
        private var seq = 0L
        var storedE2eeMeta: E2eeMeta? = null
        var onPushInterceptor: (suspend (List<SyncRecord>) -> Unit)? = null

        override suspend fun configure(config: Map<String, String>) = Unit

        override suspend fun testConnection(): ConnectionTestResult =
            ConnectionTestResult(ok = true, latencyMs = 1L, message = "OK")

        override suspend fun pushDeltas(records: List<SyncRecord>) {
            onPushInterceptor?.invoke(records)
            for (rec in records) {
                val existing = recordsById[rec.id]?.second
                if (existing == null || SyncEngine.shouldApplyRemote(
                        existing.updatedAt,
                        existing.deletedAt,
                        rec.updatedAt,
                        rec.deletedAt,
                    )
                ) {
                    seq++
                    recordsById[rec.id] = seq to rec
                }
            }
        }

        override suspend fun pullDeltas(sinceCursor: String?): PullResult {
            val sinceSeq = sinceCursor?.toLongOrNull() ?: 0L
            val delta = recordsById.values
                .filter { it.first > sinceSeq }
                .sortedBy { it.first }
            val nextSeq = delta.maxOfOrNull { it.first }?.toString() ?: sinceCursor
            return PullResult(
                records = delta.map { it.second },
                nextCursor = nextSeq,
                hasMore = false,
            )
        }

        override suspend fun fetchE2eeMeta(): E2eeMeta? = storedE2eeMeta

        override suspend fun saveE2eeMeta(meta: E2eeMeta) {
            storedE2eeMeta = meta
        }

        override fun exportPairingConfig(): PairingPayload = PairingPayload(
            v = 2,
            driver = PairingDriver.LAN,
            config = mapOf("baseUrl" to "http://127.0.0.1:8080"),
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbA = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()
        dbB = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()
        outboxA = OutboxRepository(dbA)
        outboxB = OutboxRepository(dbB)
    }

    @After
    fun tearDown() {
        dbA.close()
        dbB.close()
    }

    @Test
    fun `plaintext sync A to B replicates entities and preserves strict anti-loop`() = runBlocking {
        val hub = InMemorySyncHub()
        val engineA = SyncEngine(database = dbA, adapter = hub)
        val engineB = SyncEngine(database = dbB, adapter = hub)

        val t0 = 1_735_800_000_000L
        val island = Island(
            id = generateUuidV7(t0),
            name = "Pesquisa Android",
            colorToken = ColorToken.CYAN,
            icon = "layers",
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = true,
            createdAt = t0,
            updatedAt = t0,
            deletedAt = null,
        )
        val tab = IslandTab(
            id = generateUuidV7(t0 + 1),
            islandId = island.id,
            url = "https://developer.android.com/compose",
            canonicalUrl = "https://developer.android.com/compose",
            title = "Jetpack Compose",
            domain = "android.com",
            faviconUrl = null,
            sortOrder = 0,
            isPinned = false,
            sourceDevice = "device-a",
            createdAt = t0 + 1,
            updatedAt = t0 + 1,
            deletedAt = null,
        )
        val bookmark = Bookmark(
            id = generateUuidV7(t0 + 2),
            url = "https://kotlinlang.org",
            canonicalUrl = "https://kotlinlang.org/",
            title = "Kotlin Oficial",
            domain = "kotlinlang.org",
            subdomain = "@",
            folderPath = "Dev/Kotlin",
            tags = listOf("kotlin"),
            notes = "Documentação principal",
            faviconUrl = null,
            isFavorite = true,
            aiCategorized = true,
            createdAt = t0 + 2,
            updatedAt = t0 + 2,
            deletedAt = null,
        )

        outboxA.upsertIsland(island, nowMs = t0)
        outboxA.upsertIslandTab(tab, nowMs = t0 + 1)
        outboxA.upsertBookmark(bookmark, nowMs = t0 + 2)
        assertEquals(3, dbA.syncOutboxDao().observeCount().first())

        val reportA = engineA.syncOnce(nowMs = t0 + 10)
        assertEquals(3, reportA.pushedCount)
        assertEquals(0, dbA.syncOutboxDao().observeCount().first())

        val reportB = engineB.syncOnce(nowMs = t0 + 20)
        assertEquals(3, reportB.pulledCount)
        assertEquals(3, reportB.appliedCount)

        // Anti-loop: Device B MUST have 0 entries in sync_outbox after pull
        assertEquals(0, dbB.syncOutboxDao().observeCount().first())

        assertEquals("Pesquisa Android", dbB.islandDao().getIslandById(island.id)?.name)
        assertEquals("Jetpack Compose", dbB.islandDao().getTabById(tab.id)?.title)
        assertEquals("Kotlin Oficial", dbB.bookmarkDao().getById(bookmark.id)?.title)
    }

    @Test
    fun `e2ee sync encrypts all remote payloads with zero plaintext leak and decrypts on device B`() = runBlocking {
        val hub = InMemorySyncHub()
        val (meta, keyA) = CryptoVault.createE2eeMeta(
            passphrase = "senha-ultra-secreta-atoll",
            iterations = 10_000,
        )
        hub.saveE2eeMeta(meta)
        val keyB = CryptoVault.unlockE2eeMeta("senha-ultra-secreta-atoll", hub.fetchE2eeMeta()!!)

        val engineA = SyncEngine(
            database = dbA,
            adapter = hub,
            secretKeyProvider = { keyA },
            requireEncryptionProvider = { true },
        )
        val engineB = SyncEngine(
            database = dbB,
            adapter = hub,
            secretKeyProvider = { keyB },
            requireEncryptionProvider = { true },
        )

        val t0 = 1_735_800_100_000L
        val secretTitle = "Credenciais Internas Projeto TopSecret"
        val secretBookmark = Bookmark(
            id = generateUuidV7(t0),
            url = "https://vault.internal.example/docs",
            canonicalUrl = "https://vault.internal.example/docs",
            title = secretTitle,
            domain = "example",
            subdomain = "vault.internal",
            folderPath = "Privado",
            tags = listOf("privado"),
            notes = "Conteúdo confidencial nunca deve vazar em claro",
            faviconUrl = null,
            isFavorite = false,
            aiCategorized = false,
            createdAt = t0,
            updatedAt = t0,
            deletedAt = null,
        )
        outboxA.upsertBookmark(secretBookmark, nowMs = t0)

        val pushReport = engineA.syncOnce(nowMs = t0 + 10)
        assertEquals(1, pushReport.pushedCount)

        // Inspect raw records inside the remote hub: MUST be encrypted with zero plaintext leakage
        val rawRecord = hub.recordsById[secretBookmark.id]?.second
        assertNotNull(rawRecord)
        assertTrue(rawRecord!!.encrypted)
        assertFalse(rawRecord.payload.contains(secretTitle))
        assertFalse(rawRecord.payload.contains("vault.internal.example"))
        assertFalse(rawRecord.payload.contains("confidencial"))

        // Device B unlocks and pulls cleanly
        val pullReport = engineB.syncOnce(nowMs = t0 + 20)
        assertEquals(1, pullReport.appliedCount)
        assertEquals(0, dbB.syncOutboxDao().observeCount().first())

        val decryptedOnB = dbB.bookmarkDao().getById(secretBookmark.id)
        assertNotNull(decryptedOnB)
        assertEquals(secretTitle, decryptedOnB!!.title)
        assertEquals("Conteúdo confidencial nunca deve vazar em claro", decryptedOnB.notes)
    }

    @Test
    fun `offline LWW conflict and cascading island tombstone do not resurrect deleted data`() = runBlocking {
        val hub = InMemorySyncHub()
        val engineA = SyncEngine(database = dbA, adapter = hub)
        val engineB = SyncEngine(database = dbB, adapter = hub)

        val t0 = 1_735_800_200_000L
        val island = Island(
            id = generateUuidV7(t0),
            name = "Ilha Temporária",
            colorToken = ColorToken.ORANGE,
            icon = "layers",
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = false,
            createdAt = t0,
            updatedAt = t0,
            deletedAt = null,
        )
        val tab = IslandTab(
            id = generateUuidV7(t0 + 1),
            islandId = island.id,
            url = "https://example.org/tab1",
            canonicalUrl = "https://example.org/tab1",
            title = "Aba 1",
            domain = "example.org",
            faviconUrl = null,
            sortOrder = 0,
            isPinned = false,
            sourceDevice = "device-a",
            createdAt = t0 + 1,
            updatedAt = t0 + 1,
            deletedAt = null,
        )

        // Initial sync A -> B
        outboxA.upsertIsland(island, nowMs = t0)
        outboxA.upsertIslandTab(tab, nowMs = t0 + 1)
        engineA.syncOnce(nowMs = t0 + 5)
        engineB.syncOnce(nowMs = t0 + 6)
        assertNotNull(dbB.islandDao().getIslandById(island.id))
        assertNull(dbB.islandDao().getIslandById(island.id)!!.deletedAt)

        // Offline: Device B edits island at t0 + 50, while Device A deletes island+tab at t0 + 100
        outboxB.upsertIsland(island.copy(name = "Edição Antiga B"), nowMs = t0 + 50)
        outboxA.softDeleteEntity(SyncEntityType.ISLAND.wireValue, island.id, nowMs = t0 + 100)

        // A pushes tombstone first, then B syncs (pushes older edit + pulls newer tombstone)
        engineA.syncOnce(nowMs = t0 + 110)
        engineB.syncOnce(nowMs = t0 + 120)

        // Tombstone MUST win on both Hub and Device B (no resurrection!)
        val islandOnB = dbB.islandDao().getIslandById(island.id)
        val tabOnB = dbB.islandDao().getTabById(tab.id)
        assertNotNull(islandOnB?.deletedAt)
        assertNotNull(tabOnB?.deletedAt)
        assertEquals(t0 + 100, islandOnB?.deletedAt)
        assertEquals(t0 + 100, tabOnB?.deletedAt)

        // Device A syncs again — island remains deleted
        engineA.syncOnce(nowMs = t0 + 130)
        assertNotNull(dbA.islandDao().getIslandById(island.id)?.deletedAt)
    }

    @Test
    fun `outbox race safety retains concurrent local edit made while pushDeltas is in flight`() = runBlocking {
        val hub = InMemorySyncHub()
        val engineA = SyncEngine(database = dbA, adapter = hub)

        val t0 = 1_735_800_300_000L
        val bm = Bookmark(
            id = generateUuidV7(t0),
            url = "https://example.com/race",
            canonicalUrl = "https://example.com/race",
            title = "Versão 1",
            domain = "example.com",
            subdomain = "@",
            folderPath = "Geral",
            tags = emptyList(),
            notes = "",
            faviconUrl = null,
            isFavorite = false,
            aiCategorized = false,
            createdAt = t0,
            updatedAt = t0,
            deletedAt = null,
        )
        outboxA.upsertBookmark(bm, nowMs = t0)

        var simulatedRace = false
        hub.onPushInterceptor = {
            if (!simulatedRace) {
                simulatedRace = true
                // Simulate user editing the exact same bookmark while network push is in flight
                outboxA.upsertBookmark(bm.copy(title = "Versão 2 Durante Push"), nowMs = t0 + 500)
            }
        }

        // Push only the first version; race-safe deleteIfNotNewer MUST preserve the v2 outbox row
        // Note: pushPending loops if new entries appear, so let's verify via hub's final state & outbox
        val pushedCount = engineA.pushPending(nowMs = t0 + 600)
        assertTrue(pushedCount >= 1)

        // Either pushed in second iteration or retained in outbox; in both cases v2 MUST NOT be lost!
        val outboxCount = dbA.syncOutboxDao().observeCount().first()
        val remotePayload = hub.recordsById[bm.id]?.second?.payload.orEmpty()
        assertTrue(
            "Concurrent v2 edit must either remain in outbox or be pushed to hub",
            outboxCount > 0 || remotePayload.contains("Versão 2 Durante Push"),
        )

        // Also explicitly verify deleteIfNotNewer directly preserves newer timestamp
        outboxA.upsertBookmark(bm.copy(title = "Versão 3"), nowMs = t0 + 1_000)
        dbA.syncOutboxDao().deleteIfNotNewer(
            entityType = SyncEntityType.BOOKMARK.wireValue,
            entityId = bm.id,
            pushedUpdatedAt = t0 + 500,
        )
        val remaining = dbA.syncOutboxDao().getEntry(SyncEntityType.BOOKMARK.wireValue, bm.id)
        assertNotNull(remaining)
        assertEquals(t0 + 1_000, remaining!!.updatedAt)
    }
}
