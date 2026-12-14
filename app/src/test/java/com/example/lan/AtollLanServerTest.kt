package com.example.lan

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.local.LocalSettingsRepository
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.ThemeRegistry
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
class AtollLanServerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var dataStoreFile: File
    private lateinit var localSettings: LocalSettingsRepository
    private lateinit var fileStorage: FileTransferStorage
    private lateinit var syncBridge: LanSyncBridge
    private lateinit var themes: List<AtollThemePack>

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()

        dataStoreFile = File(tempFolder.root, "atoll_lan_test_${UUID.randomUUID()}.preferences_pb")
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { dataStoreFile },
        )
        localSettings = LocalSettingsRepository(dataStore = dataStore)
        fileStorage = FileTransferStorage(File(tempFolder.root, "transfers"))
        syncBridge = LanSyncBridge(database = database, localSettings = localSettings)
        themes = ThemeRegistry.loadThemesFromClassLoader(this::class.java.classLoader!!)
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        database.close()
    }

    private fun buildDeps(
        pinRef: AtomicReference<String> = AtomicReference(""),
        themeRef: AtomicReference<AtollThemePack> = AtomicReference(
            ThemeRegistry.resolveTheme(themes, ThemeRegistry.THEME_CLEAN_LIGHT),
        ),
    ): LanServerDependencies {
        return LanServerDependencies(
            deviceName = "Pixel Test",
            deviceIdProvider = { "android-test-device" },
            pinProvider = { pinRef.get() },
            themeProvider = { themeRef.get() },
            indexHtmlProvider = { "<!doctype html><html><body>Atoll SPA</body></html>" },
            fileStorage = fileStorage,
            syncBridge = syncBridge,
        )
    }

    @Test
    fun `public routes return metadata html and dynamic theme css`() = testApplication {
        val themeRef = AtomicReference(
            ThemeRegistry.resolveTheme(themes, ThemeRegistry.THEME_CLEAN_LIGHT),
        )
        application {
            configureAtollLanServer(buildDeps(themeRef = themeRef))
        }

        val indexResp = client.get("/")
        assertEquals(HttpStatusCode.OK, indexResp.status)
        assertTrue(indexResp.bodyAsText().contains("Atoll SPA"))

        val metaResp = client.get("/api/v2/meta")
        assertEquals(HttpStatusCode.OK, metaResp.status)
        val meta = AtollJson.decodeFromString(LanMetaResponse.serializer(), metaResp.bodyAsText())
        assertEquals("Atoll", meta.app)
        assertEquals(2, meta.version)
        assertEquals(2, meta.schemaVersion)
        assertEquals("Pixel Test", meta.deviceName)
        assertEquals("android-test-device", meta.deviceId)
        assertFalse(meta.pinRequired)
        assertEquals(ThemeRegistry.THEME_CLEAN_LIGHT, meta.activeThemeId)

        val cssLightResp = client.get("/api/v2/theme.css")
        assertEquals(HttpStatusCode.OK, cssLightResp.status)
        assertTrue(
            cssLightResp.headers[HttpHeaders.ContentType].orEmpty().startsWith("text/css"),
        )
        val cssLight = cssLightResp.bodyAsText()
        assertTrue(cssLight.contains("--atoll-bg: #F8FAFC;"))
        assertTrue(cssLight.contains("--atoll-primary: #2563EB;"))
        assertTrue(cssLight.contains("--atoll-font-ui:"))

        // Switch theme reactively without restarting Ktor
        val cyberNeon = ThemeRegistry.resolveTheme(themes, ThemeRegistry.THEME_CYBER_NEON)
        themeRef.set(cyberNeon)
        val cssNeonResp = client.get("/api/v2/theme.css")
        assertEquals(HttpStatusCode.OK, cssNeonResp.status)
        val cssNeon = cssNeonResp.bodyAsText()
        assertTrue(cssNeon.contains("--atoll-bg: ${cyberNeon.colors.background};"))
        assertTrue(cssNeon.contains("--atoll-primary: ${cyberNeon.colors.primary};"))
        assertTrue(cssNeon.contains("--atoll-bg: #050B08;"))
        assertTrue(cssNeon.contains("--atoll-primary: #00FF9C;"))
    }

    @Test
    fun `reactive PIN protects endpoints and updates live without server restart`() = testApplication {
        val pinRef = AtomicReference("1234")
        application {
            configureAtollLanServer(buildDeps(pinRef = pinRef))
        }

        // Public meta reflects pinRequired = true
        val metaResp = client.get("/api/v2/meta")
        val meta = AtollJson.decodeFromString(LanMetaResponse.serializer(), metaResp.bodyAsText())
        assertTrue(meta.pinRequired)

        // Missing PIN -> 401
        val noPinResp = client.get("/api/v2/files")
        assertEquals(HttpStatusCode.Unauthorized, noPinResp.status)
        assertTrue(noPinResp.bodyAsText().contains("PIN"))

        // Wrong PIN -> 401
        val wrongPinResp = client.get("/api/v2/files") {
            header("x-auth-pin", "9999")
        }
        assertEquals(HttpStatusCode.Unauthorized, wrongPinResp.status)

        // Correct PIN -> 200
        val okPinResp = client.get("/api/v2/files") {
            header("x-auth-pin", "1234")
        }
        assertEquals(HttpStatusCode.OK, okPinResp.status)

        // Verify auth endpoint
        val verifyOk = client.post("/api/v2/auth/verify") {
            contentType(ContentType.Application.Json)
            setBody("""{"pin":"1234"}""")
        }
        assertEquals(HttpStatusCode.OK, verifyOk.status)

        val verifyFail = client.post("/api/v2/auth/verify") {
            contentType(ContentType.Application.Json)
            setBody("""{"pin":"0000"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, verifyFail.status)

        // Live PIN change without restarting the server
        pinRef.set("5678")

        val oldPinAfterChange = client.get("/api/v2/files") {
            header("x-auth-pin", "1234")
        }
        assertEquals(HttpStatusCode.Unauthorized, oldPinAfterChange.status)

        val newPinAfterChange = client.get("/api/v2/files") {
            header("x-auth-pin", "5678")
        }
        assertEquals(HttpStatusCode.OK, newPinAfterChange.status)
    }

    @Test
    fun `file hub upload list download path traversal blocking and delete`() = testApplication {
        application {
            configureAtollLanServer(buildDeps())
        }

        val fileBytes = "Relatório Atoll LAN v2 — dados íntegros 12345".toByteArray(StandardCharsets.UTF_8)

        // Upload with URL-encoded filename
        val uploadResp = client.post("/api/v2/upload") {
            header("x-file-name", "relatorio%20final.txt")
            setBody(fileBytes)
        }
        assertEquals(HttpStatusCode.Created, uploadResp.status)
        val uploadedMeta = AtollJson.decodeFromString(
            TransferFileMeta.serializer(),
            uploadResp.bodyAsText(),
        )
        assertEquals("relatorio final.txt", uploadedMeta.name)
        assertEquals(fileBytes.size.toLong(), uploadedMeta.size)

        // List files
        val listResp = client.get("/api/v2/files")
        assertEquals(HttpStatusCode.OK, listResp.status)
        val files = AtollJson.decodeFromString(
            ListSerializer(TransferFileMeta.serializer()),
            listResp.bodyAsText(),
        )
        assertEquals(1, files.size)
        assertEquals("relatorio final.txt", files.first().name)

        // Download and verify exact bytes
        val downloadResp = client.get("/api/v2/download?file=relatorio%20final.txt")
        assertEquals(HttpStatusCode.OK, downloadResp.status)
        assertTrue(
            downloadResp.headers[HttpHeaders.ContentDisposition].orEmpty().contains("attachment"),
        )
        assertArrayEquals(fileBytes, downloadResp.bodyAsBytes())

        // Path traversal attempt must be rejected with 400 or 404
        val traversalResp = client.get("/api/v2/download?file=../../etc/passwd")
        assertTrue(
            "Expected 400 or 404 for traversal, got ${traversalResp.status}",
            traversalResp.status == HttpStatusCode.BadRequest ||
                traversalResp.status == HttpStatusCode.NotFound,
        )

        // Delete file
        val deleteResp = client.delete("/api/v2/files?file=relatorio%20final.txt")
        assertEquals(HttpStatusCode.OK, deleteResp.status)

        val listAfterDelete = client.get("/api/v2/files")
        assertEquals(HttpStatusCode.OK, listAfterDelete.status)
        val remaining = AtollJson.decodeFromString(
            ListSerializer(TransferFileMeta.serializer()),
            listAfterDelete.bodyAsText(),
        )
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun `sync push and pull enforce LWW anti-loop and 423 locked on encrypted payloads`() = testApplication {
        application {
            configureAtollLanServer(buildDeps())
        }

        val island = Island(
            id = "isl-lan-1",
            name = "Trabalho PC",
            colorToken = ColorToken.BLUE,
            icon = "layers",
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = false,
            createdAt = 1_500L,
            updatedAt = 2_000L,
            deletedAt = null,
        )
        val bookmarkNew = Bookmark(
            id = "bm-lan-1",
            url = "https://kotlinlang.org/docs/home.html",
            canonicalUrl = "https://kotlinlang.org/docs/home.html",
            title = "Kotlin Docs (Novo)",
            domain = "kotlinlang.org",
            subdomain = "@",
            folderPath = "Dev",
            tags = listOf("kotlin", "docs"),
            notes = "",
            faviconUrl = null,
            isFavorite = true,
            aiCategorized = true,
            createdAt = 1_500L,
            updatedAt = 2_000L,
            deletedAt = null,
        )

        val pushRequest = LanSyncPushRequest(
            records = listOf(
                SyncRecord(
                    id = island.id,
                    entityType = SyncRecordEntityType.ISLAND,
                    updatedAt = island.updatedAt,
                    deletedAt = null,
                    encrypted = false,
                    payload = AtollJson.encodeToString(Island.serializer(), island),
                ),
                SyncRecord(
                    id = bookmarkNew.id,
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = bookmarkNew.updatedAt,
                    deletedAt = null,
                    encrypted = false,
                    payload = AtollJson.encodeToString(Bookmark.serializer(), bookmarkNew),
                ),
            ),
        )

        val pushResp = client.post("/api/v2/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(AtollJson.encodeToString(LanSyncPushRequest.serializer(), pushRequest))
        }
        assertEquals(HttpStatusCode.OK, pushResp.status)
        val pushBody = AtollJson.decodeFromString(
            LanSyncPushResponse.serializer(),
            pushResp.bodyAsText(),
        )
        assertTrue(pushBody.ok)
        assertEquals(2, pushBody.accepted)

        // Verify Room persisted both AND sync_outbox stayed at 0 (anti-loop)
        assertNotNull(database.islandDao().getIslandById(island.id))
        val savedBookmark = database.bookmarkDao().getById(bookmarkNew.id)
        assertNotNull(savedBookmark)
        assertEquals("Kotlin Docs (Novo)", savedBookmark!!.title)
        assertEquals(0, database.syncOutboxDao().observeCount().first())

        // Push an OLDER version of the same bookmark -> LWW must NOT overwrite
        val bookmarkOlder = bookmarkNew.copy(
            title = "Título Antigo Obsoleto",
            updatedAt = 1_000L,
        )
        val stalePush = LanSyncPushRequest(
            records = listOf(
                SyncRecord(
                    id = bookmarkOlder.id,
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = bookmarkOlder.updatedAt,
                    deletedAt = null,
                    encrypted = false,
                    payload = AtollJson.encodeToString(Bookmark.serializer(), bookmarkOlder),
                ),
            ),
        )
        val staleResp = client.post("/api/v2/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(AtollJson.encodeToString(LanSyncPushRequest.serializer(), stalePush))
        }
        assertEquals(HttpStatusCode.OK, staleResp.status)
        val staleBody = AtollJson.decodeFromString(
            LanSyncPushResponse.serializer(),
            staleResp.bodyAsText(),
        )
        assertEquals(0, staleBody.accepted)
        assertEquals(
            "Kotlin Docs (Novo)",
            database.bookmarkDao().getById(bookmarkNew.id)!!.title,
        )
        assertEquals(0, database.syncOutboxDao().observeCount().first())

        // Pull records since=0 returns both pushed records
        val pullResp = client.get("/api/v2/sync/pull?since=0")
        assertEquals(HttpStatusCode.OK, pullResp.status)
        val pullBody = AtollJson.decodeFromString(
            LanPullResponse.serializer(),
            pullResp.bodyAsText(),
        )
        assertEquals(2, pullBody.records.size)
        assertEquals("2000", pullBody.nextCursor)
        assertFalse(pullBody.hasMore)

        // Encrypted record when vault is locked -> 423 Locked
        val encryptedPush = LanSyncPushRequest(
            records = listOf(
                SyncRecord(
                    id = "bm-enc-1",
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = 3_000L,
                    deletedAt = null,
                    encrypted = true,
                    payload = """{"v":1,"iv":"abc","ct":"def"}""",
                ),
            ),
        )
        val lockedResp = client.post("/api/v2/sync/push") {
            contentType(ContentType.Application.Json)
            setBody(AtollJson.encodeToString(LanSyncPushRequest.serializer(), encryptedPush))
        }
        assertEquals(HttpStatusCode.Locked, lockedResp.status)
    }
}
