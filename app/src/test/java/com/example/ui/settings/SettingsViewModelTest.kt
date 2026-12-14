package com.example.ui.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.Bookmark
import com.example.core.SmartRulesConfig
import com.example.core.UrlNormalizer
import com.example.core.generateUuidV7
import com.example.data.local.AtollDatabase
import com.example.data.local.AtollDatabaseCallback
import com.example.data.local.LocalSettingsRepository
import com.example.data.local.SmartRulesLoader
import com.example.data.local.toEntity
import com.example.data.repository.MaintenanceUseCases
import com.example.ui.theme.ThemeRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsViewModelTest {

    private lateinit var context: Context
    private lateinit var database: AtollDatabase
    private lateinit var rules: SmartRulesConfig
    private lateinit var tempDataStoreFile: File
    private lateinit var dataStoreScope: CoroutineScope
    private lateinit var localSettings: LocalSettingsRepository
    private lateinit var maintenanceUseCases: MaintenanceUseCases
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AtollDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AtollDatabaseCallback)
            .build()
        rules = SmartRulesLoader.load(context)

        tempDataStoreFile = File(
            context.filesDir,
            "atoll_settings_test_${UUID.randomUUID()}.preferences_pb",
        )
        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempDataStoreFile },
        )
        localSettings = LocalSettingsRepository(dataStore = dataStore)
        maintenanceUseCases = MaintenanceUseCases(database = database, rules = rules)
        viewModel = SettingsViewModel(
            localSettings = localSettings,
            database = database,
            maintenanceUseCases = maintenanceUseCases,
            ioDispatcher = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        dataStoreScope.cancel()
        database.close()
        tempDataStoreFile.delete()
        Dispatchers.resetMain()
    }

    private fun seedPendingBookmark(url: String, title: String, nowMs: Long): Bookmark {
        val norm = UrlNormalizer.normalizeUrl(url, rules.trackingParams)
        return Bookmark(
            id = generateUuidV7(nowMs),
            url = norm.url,
            canonicalUrl = norm.canonicalUrl,
            title = title,
            domain = norm.domain,
            subdomain = norm.subdomain,
            folderPath = "Geral",
            tags = emptyList(),
            notes = "",
            faviconUrl = null,
            isFavorite = false,
            aiCategorized = false,
            createdAt = nowMs,
            updatedAt = nowMs,
            deletedAt = null,
        )
    }

    @Test
    fun `runSmartOrganizer onlyPending updates statusMessage and zeroes pending count in db`() = runBlocking {
        val t0 = 1_735_710_000_000L
        val bm1 = seedPendingBookmark("https://github.com/atoll/android", "Atoll Android", t0)
        val bm2 = seedPendingBookmark("https://www.youtube.com/watch?v=xyz", "Compose Demo", t0 + 1L)
        database.bookmarkDao().upsertAll(listOf(bm1.toEntity(), bm2.toEntity()))

        val initialState = withTimeout(5_000L) {
            viewModel.uiState.first { it.totalBookmarksCount == 2 && it.pendingCategorizationCount == 2 }
        }
        assertEquals(2, initialState.pendingCategorizationCount)

        viewModel.runSmartOrganizer(onlyPending = true)

        val finishedState = withTimeout(5_000L) {
            viewModel.uiState.first {
                !it.isBusy &&
                    it.statusMessage?.startsWith("Organizados:") == true &&
                    it.pendingCategorizationCount == 0
            }
        }

        assertFalse(finishedState.isError)
        assertNotNull(finishedState.statusMessage)
        assertEquals("Organizados: 2 de 2 analisados • 0 inalterados", finishedState.statusMessage)
        assertEquals(0, database.bookmarkDao().observePendingCategorizationCount().first())
    }

    @Test
    fun `completeOnboarding and reopenOnboarding toggle onboardingCompleted in DataStore`() = runBlocking {
        assertFalse(localSettings.onboardingCompleted.first())

        viewModel.completeOnboarding()
        val completedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.onboardingCompleted == true }
        }
        assertEquals(true, completedState.onboardingCompleted)
        assertTrue(localSettings.onboardingCompleted.first())

        viewModel.reopenOnboarding()
        val reopenedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.onboardingCompleted == false }
        }
        assertEquals(false, reopenedState.onboardingCompleted)
        assertFalse(localSettings.onboardingCompleted.first())
    }

    @Test
    fun `selectTheme cyber_neon persists theme id in DataStore and updates uiState`() = runBlocking {
        assertEquals(ThemeRegistry.DEFAULT_THEME_ID, localSettings.selectedThemeId.first())

        viewModel.selectTheme(ThemeRegistry.THEME_CYBER_NEON)

        val updatedState = withTimeout(5_000L) {
            viewModel.uiState.first { it.selectedThemeId == ThemeRegistry.THEME_CYBER_NEON }
        }
        assertEquals(ThemeRegistry.THEME_CYBER_NEON, updatedState.selectedThemeId)
        assertEquals(ThemeRegistry.THEME_CYBER_NEON, localSettings.selectedThemeId.first())
    }
}
