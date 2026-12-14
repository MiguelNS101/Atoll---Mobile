package com.example.ui.theme

import android.content.Context
import kotlinx.serialization.json.Json

/**
 * Loads the canonical Atoll theme packs dynamically from `assets/spec/themes/`.
 * Guarantees a safe fallback to `clean_light` if an asset cannot be parsed or an unknown ID is requested.
 */
object ThemeRegistry {
    const val DEFAULT_THEME_ID = "clean_light"
    const val THEME_CLEAN_LIGHT = "clean_light"
    const val THEME_CLEAN_DARK = "clean_dark"
    const val THEME_CYBER_NEON = "cyber_neon"

    private val orderedThemeIds = listOf(
        THEME_CLEAN_LIGHT,
        THEME_CLEAN_DARK,
        THEME_CYBER_NEON,
    )

    private const val THEMES_ASSET_DIR = "spec/themes"

    private val json = Json {
        ignoreUnknownKeys = false
        explicitNulls = true
    }

    internal val fallbackCleanLightPack: AtollThemePack = AtollThemePack(
        schemaVersion = 1,
        id = THEME_CLEAN_LIGHT,
        displayName = "Clean Light",
        shortCode = "LIGHT",
        mode = "light",
        colors = ThemeColorsSpec(
            background = "#F8FAFC",
            surface = "#FFFFFF",
            surfaceElevated = "#F1F5F9",
            primary = "#2563EB",
            onPrimary = "#FFFFFF",
            secondary = "#4F46E5",
            tertiary = "#0D9488",
            error = "#DC2626",
            textPrimary = "#0F172A",
            textMuted = "#64748B",
            border = "#E2E8F0",
            borderFocus = "#2563EB",
        ),
        islandPalette = IslandPaletteSpec(
            blue = "#2563EB",
            purple = "#7C3AED",
            green = "#16A34A",
            orange = "#EA580C",
            red = "#DC2626",
            cyan = "#0891B2",
            pink = "#DB2777",
            yellow = "#CA8A04",
        ),
        typography = ThemeTypographySpec(
            family = "sans",
            fontStackWeb = "Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif",
            fontKeyAndroid = "system_sans",
            baseSizePx = 14,
            headingWeight = 600,
            uppercaseLabels = false,
        ),
        shape = ThemeShapeSpec(
            cardRadiusDp = 14,
            buttonRadiusDp = 10,
            chipRadiusDp = 999,
            inputRadiusDp = 10,
            widgetOuterRadiusPx = 20,
            widgetInnerRadiusPx = 12,
        ),
        surface = ThemeSurfaceSpec(
            style = "elevated",
            borderWidthDp = 1.0,
            elevationDp = 2.0,
        ),
        density = ThemeDensitySpec(
            preset = "comfortable",
            cardPaddingDp = 14,
            listGapDp = 10,
            itemMinHeightDp = 44,
        ),
        chrome = ThemeChromeSpec(
            terminalChrome = false,
            commandPrefix = "",
            statusPrefix = "",
            searchPlaceholder = "Buscar ilhas, abas e favoritos...",
            blinkCursor = false,
        ),
    )

    @Volatile
    private var cachedPacks: List<AtollThemePack>? = null

    fun parseThemeJson(rawJson: String): AtollThemePack =
        json.decodeFromString(AtollThemePack.serializer(), rawJson)

    fun loadThemes(context: Context): List<AtollThemePack> {
        cachedPacks?.let { return it }
        val loaded = orderedThemeIds.mapNotNull { id ->
            runCatching {
                context.assets.open("$THEMES_ASSET_DIR/$id.json").bufferedReader().use { reader ->
                    parseThemeJson(reader.readText())
                }
            }.getOrNull()
        }
        val resolved = if (loaded.isEmpty()) listOf(fallbackCleanLightPack) else loaded
        cachedPacks = resolved
        return resolved
    }

    /**
     * JVM-friendly loader reading the exact same JSON files from test classpath resources
     * (`sourceSets["test"].resources.srcDir("src/main/assets")`).
     */
    fun loadThemesFromClassLoader(classLoader: ClassLoader): List<AtollThemePack> {
        val loaded = orderedThemeIds.mapNotNull { id ->
            runCatching {
                classLoader.getResourceAsStream("$THEMES_ASSET_DIR/$id.json")
                    ?.bufferedReader()
                    ?.use { reader -> parseThemeJson(reader.readText()) }
            }.getOrNull()
        }
        return if (loaded.isEmpty()) listOf(fallbackCleanLightPack) else loaded
    }

    fun resolveTheme(themes: List<AtollThemePack>, themeId: String?): AtollThemePack {
        if (themes.isEmpty()) return fallbackCleanLightPack
        return themes.firstOrNull { it.id == themeId }
            ?: themes.firstOrNull { it.id == DEFAULT_THEME_ID }
            ?: themes.first()
    }

    fun nextThemeId(themes: List<AtollThemePack>, currentId: String): String {
        if (themes.isEmpty()) return DEFAULT_THEME_ID
        val idx = themes.indexOfFirst { it.id == currentId }
        val nextIdx = if (idx < 0) 0 else (idx + 1) % themes.size
        return themes[nextIdx].id
    }
}
