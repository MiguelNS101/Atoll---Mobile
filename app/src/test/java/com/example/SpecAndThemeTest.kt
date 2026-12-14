package com.example

import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.local.LocalSettingsRepository
import com.example.ui.theme.ThemeRegistry
import com.example.ui.theme.toAtollTokens
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpecAndThemeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `spec assets and test vectors are accessible from test classpath`() {
        val loader = requireNotNull(this::class.java.classLoader)
        val requiredResources = listOf(
            "spec/smart-rules.json",
            "spec/themes/clean_light.json",
            "spec/themes/clean_dark.json",
            "spec/themes/cyber_neon.json",
            "spec/test-vectors/url-and-smart-vectors.json",
            "spec/test-vectors/import-export-vectors.json",
            "spec/test-vectors/e2ee-vectors.json",
        )
        requiredResources.forEach { path ->
            val stream = loader.getResourceAsStream(path)
            assertNotNull("Expected classpath resource $path to exist", stream)
            val content = stream!!.bufferedReader().use { it.readText() }
            assertTrue("Expected non-empty JSON at $path", content.trim().startsWith("{"))
        }
    }

    @Test
    fun `theme registry loads all 3 canonical themes and maps tokens accurately`() {
        val loader = requireNotNull(this::class.java.classLoader)
        val themes = ThemeRegistry.loadThemesFromClassLoader(loader)
        assertEquals(3, themes.size)
        assertEquals(
            listOf("clean_light", "clean_dark", "cyber_neon"),
            themes.map { it.id },
        )

        val light = ThemeRegistry.resolveTheme(themes, "clean_light").toAtollTokens()
        assertFalse(light.isDark)
        assertEquals(FontFamily.SansSerif, light.fontFamily)
        assertFalse(light.terminalChrome)
        assertEquals(8, light.islandColors.size)

        val dark = ThemeRegistry.resolveTheme(themes, "clean_dark").toAtollTokens()
        assertTrue(dark.isDark)
        assertEquals(FontFamily.SansSerif, dark.fontFamily)
        assertFalse(dark.terminalChrome)
        assertEquals(8, dark.islandColors.size)

        val cyber = ThemeRegistry.resolveTheme(themes, "cyber_neon").toAtollTokens()
        assertTrue(cyber.isDark)
        assertEquals(FontFamily.Monospace, cyber.fontFamily)
        assertTrue(cyber.terminalChrome)
        assertTrue(cyber.blinkCursor)
        assertEquals(">_ ", cyber.commandPrefix)
        assertEquals("[SYS] ", cyber.statusPrefix)
        assertEquals("\$ grep -i \"buscar...\"", cyber.searchPlaceholder)
        assertEquals(8, cyber.islandColors.size)

        // Fallback to clean_light for unknown theme ID
        val fallback = ThemeRegistry.resolveTheme(themes, "non_existent_theme")
        assertEquals("clean_light", fallback.id)
    }

    @Test
    fun `local settings repository persists theme, onboarding, and stable device id`() = runTest {
        val dataStoreFile = File(tempFolder.root, "atoll_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(testScheduler),
            produceFile = { dataStoreFile },
        )
        val repo = LocalSettingsRepository(dataStore)

        assertEquals("clean_light", repo.selectedThemeId.first())
        assertFalse(repo.onboardingCompleted.first())

        val firstDeviceId = repo.deviceId.first()
        assertTrue(firstDeviceId.startsWith("android-"))
        assertEquals(firstDeviceId, repo.deviceId.first())

        repo.setSelectedThemeId("cyber_neon")
        repo.setOnboardingCompleted(true)

        assertEquals("cyber_neon", repo.selectedThemeId.first())
        assertTrue(repo.onboardingCompleted.first())
    }
}
