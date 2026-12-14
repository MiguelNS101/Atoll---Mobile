package com.example.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.Bookmark
import com.example.core.E2eeMeta
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.core.SyncRecord
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.repository.OutboxRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var outboxRepository: OutboxRepository
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var configStorage: SyncConfigStorage
    private lateinit var fakeAdapter: RecordingSyncAdapter
    private lateinit var syncManager: SyncManager

    private class RecordingSyncAdapter : SyncAdapter {
        override val driverId: SyncDriverId = SyncDriverId.SUPABASE
        val pushedRecords = mutableListOf<SyncRecord>()
        var remoteMeta: E2eeMeta? = null
        var lastConfig: Map<String, String> = emptyMap()

        override suspend fun configure(config: Map<String, String>) {
            lastConfig = config
        }

        override suspend fun testConnection(): ConnectionTestResult =
            ConnectionTestResult(ok = true, latencyMs = 5L, message = "OK")

        override suspend fun pushDeltas(records: List<SyncRecord>) {
            pushedRecords.addAll(records)
        }

        override suspend fun pullDeltas(sinceCursor: String?): PullResult =
            PullResult(records = emptyList(), nextCursor = sinceCursor, hasMore = false)

        override suspend fun fetchE2eeMeta(): E2eeMeta? = remoteMeta

        override suspend fun saveE2eeMeta(meta: E2eeMeta) {
            remoteMeta = meta
        }

        override fun exportPairingConfig(): PairingPayload = PairingPayload(
            v = 2,
            driver = PairingDriver.SUPABASE,
            config = mapOf(
                "url" to (lastConfig["url"] ?: "https://demo.supabase.co"),
                "anonKey" to (lastConfig["anonKey"] ?: "anon-key"),
            ),
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()
        outboxRepository = OutboxRepository(database)
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(tempFolder.root, "sync_manager_test_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { dsFile },
        )
        configStorage = SyncConfigStorage(dataStore)
        fakeAdapter = RecordingSyncAdapter()
        val factory = SyncAdapterFactory(
            customAdapterProvider = { driver ->
                if (driver == SyncDriverId.SUPABASE) fakeAdapter else null
            },
        )
        syncManager = SyncManager(
            database = database,
            configStorage = configStorage,
            adapterFactory = factory,
            ioDispatcher = Dispatchers.IO,
            enableAutoSync = false,
        )
    }

    @After
    fun tearDown() {
        syncManager.shutdown()
        dataStoreScope.cancel()
        database.close()
    }

    @Test
    fun `locked E2EE blocks plaintext push and unlock sends encrypted without persisting passphrase`() = runBlocking {
        val secretPassphrase = "MinhaSenhaMestraSuperSecreta2026!"

        syncManager.saveDriverConfig(
            driver = SyncDriverId.SUPABASE,
            config = mapOf(
                "url" to "https://vault.supabase.co",
                "anonKey" to "sb_anon_public",
                "email" to "user@example.com",
                "password" to "user-account-pass",
            ),
        ).getOrThrow()

        // Enable E2EE (fast 10k iterations for test speed) and then lock the session
        syncManager.setupE2ee(secretPassphrase, iterations = 10_000).getOrThrow()
        assertNotNull(fakeAdapter.remoteMeta)
        syncManager.lockE2ee()
        assertEquals(SyncStatus.LOCKED, syncManager.state.value.status)

        // Add local bookmark while locked
        val now = 1_735_900_000_000L
        val bm = Bookmark(
            id = generateUuidV7(now),
            url = "https://secret.example.com/plan",
            canonicalUrl = "https://secret.example.com/plan",
            title = "Plano Confidencial",
            domain = "example.com",
            subdomain = "secret",
            folderPath = "Privado",
            tags = listOf("privado"),
            notes = "Jamais enviar sem criptografia",
            faviconUrl = null,
            isFavorite = false,
            aiCategorized = false,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
        outboxRepository.upsertBookmark(bm, nowMs = now)

        // Attempt sync while locked -> MUST fail and push ZERO records
        val lockedResult = syncManager.syncNow(now + 10)
        assertTrue(lockedResult.isFailure)
        assertEquals(SyncStatus.LOCKED, syncManager.state.value.status)
        assertEquals(0, fakeAdapter.pushedRecords.size)

        // Unlock with correct passphrase -> sync succeeds with encrypted = true
        syncManager.unlockE2ee(secretPassphrase).getOrThrow()
        assertTrue(syncManager.state.value.e2eeUnlocked)

        val unlockedResult = syncManager.syncNow(now + 20)
        assertTrue(unlockedResult.isSuccess)
        assertEquals(1, fakeAdapter.pushedRecords.size)
        val pushed = fakeAdapter.pushedRecords.first()
        assertTrue(pushed.encrypted)
        assertFalse(pushed.payload.contains("Plano Confidencial"))

        // STRICT SECURITY CHECK: Master passphrase string MUST NOT exist in persisted JSON
        val rawDiskJson = configStorage.readRawStoredJson().orEmpty()
        assertTrue(rawDiskJson.isNotBlank())
        assertFalse(
            "Master E2EE passphrase must NEVER be written to disk!",
            rawDiskJson.contains(secretPassphrase),
        )
    }

    @Test
    fun `applyPairingUri imports public driver config while preserving existing local secrets`() = runBlocking {
        // Pre-seed local Supabase secret credentials
        syncManager.saveDriverConfig(
            driver = SyncDriverId.SUPABASE,
            config = mapOf(
                "url" to "https://old.supabase.co",
                "anonKey" to "old_anon_key",
                "email" to "meu@email.com",
                "password" to "minha-senha-local",
            ),
        ).getOrThrow()

        // Import public pairing URI from PC extension with updated URL and anonKey
        val pcUri = PairingUriCodec.encodePairingUri(
            PairingPayload(
                v = 2,
                driver = PairingDriver.SUPABASE,
                config = mapOf(
                    "url" to "https://novo.supabase.co",
                    "anonKey" to "novo_anon_key",
                ),
            ),
        )

        val applied = syncManager.applyPairingUri(pcUri).getOrThrow()
        assertEquals(PairingDriver.SUPABASE, applied.driver)

        val mergedConfig = syncManager.getConfigForDriver(SyncDriverId.SUPABASE)
        assertEquals("https://novo.supabase.co", mergedConfig["url"])
        assertEquals("novo_anon_key", mergedConfig["anonKey"])
        // Existing local secrets preserved!
        assertEquals("meu@email.com", mergedConfig["email"])
        assertEquals("minha-senha-local", mergedConfig["password"])
    }
}
