package com.example.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable

@Serializable
data class AtollThemePack(
    val schemaVersion: Int,
    val id: String,
    val displayName: String,
    val shortCode: String,
    val mode: String,
    val colors: ThemeColorsSpec,
    val islandPalette: IslandPaletteSpec,
    val typography: ThemeTypographySpec,
    val shape: ThemeShapeSpec,
    val surface: ThemeSurfaceSpec,
    val density: ThemeDensitySpec,
    val chrome: ThemeChromeSpec,
)

@Serializable
data class ThemeColorsSpec(
    val background: String,
    val surface: String,
    val surfaceElevated: String,
    val primary: String,
    val onPrimary: String,
    val secondary: String,
    val tertiary: String,
    val error: String,
    val textPrimary: String,
    val textMuted: String,
    val border: String,
    val borderFocus: String,
)

@Serializable
data class IslandPaletteSpec(
    val blue: String,
    val purple: String,
    val green: String,
    val orange: String,
    val red: String,
    val cyan: String,
    val pink: String,
    val yellow: String,
) {
    fun toOrderedMap(): Map<String, Color> = linkedMapOf(
        "blue" to parseHexColor(blue),
        "purple" to parseHexColor(purple),
        "green" to parseHexColor(green),
        "orange" to parseHexColor(orange),
        "red" to parseHexColor(red),
        "cyan" to parseHexColor(cyan),
        "pink" to parseHexColor(pink),
        "yellow" to parseHexColor(yellow),
    )
}

@Serializable
data class ThemeTypographySpec(
    val family: String,
    val fontStackWeb: String,
    val fontKeyAndroid: String,
    val baseSizePx: Int,
    val headingWeight: Int,
    val uppercaseLabels: Boolean,
)

@Serializable
data class ThemeShapeSpec(
    val cardRadiusDp: Int,
    val buttonRadiusDp: Int,
    val chipRadiusDp: Int,
    val inputRadiusDp: Int,
    val widgetOuterRadiusPx: Int,
    val widgetInnerRadiusPx: Int,
)

@Serializable
data class ThemeSurfaceSpec(
    val style: String,
    val borderWidthDp: Double,
    val elevationDp: Double,
)

@Serializable
data class ThemeDensitySpec(
    val preset: String,
    val cardPaddingDp: Int,
    val listGapDp: Int,
    val itemMinHeightDp: Int,
)

@Serializable
data class ThemeChromeSpec(
    val terminalChrome: Boolean,
    val commandPrefix: String,
    val statusPrefix: String,
    val searchPlaceholder: String,
    val blinkCursor: Boolean,
)

@Immutable
data class AtollTokens(
    val id: String,
    val displayName: String,
    val shortCode: String,
    val isDark: Boolean,
    // Colors
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val tertiary: Color,
    val error: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val border: Color,
    val borderFocus: Color,
    val islandColors: Map<String, Color>,
    // Typography
    val fontFamily: FontFamily,
    val baseSizeSp: TextUnit,
    val headingWeight: FontWeight,
    val uppercaseLabels: Boolean,
    // Geometry & Surface
    val cardShape: Shape,
    val buttonShape: Shape,
    val chipShape: Shape,
    val inputShape: Shape,
    val surfaceStyle: String,
    val borderWidth: Dp,
    val elevation: Dp,
    // Density
    val densityPreset: String,
    val cardPadding: Dp,
    val listGap: Dp,
    val itemMinHeight: Dp,
    // Terminal Chrome
    val terminalChrome: Boolean,
    val commandPrefix: String,
    val statusPrefix: String,
    val searchPlaceholder: String,
    val blinkCursor: Boolean,
) {
    fun formatLabel(raw: String): String =
        if (uppercaseLabels) raw.uppercase() else raw

    fun islandColor(token: String): Color =
        islandColors[token] ?: primary
}

internal fun parseHexColor(hex: String): Color {
    val cleaned = hex.trim().removePrefix("#")
    val value = cleaned.toLong(16)
    return when (cleaned.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> throw IllegalArgumentException("Invalid hex color: $hex")
    }
}

private fun resolveFontFamily(fontKeyAndroid: String): FontFamily =
    when (fontKeyAndroid) {
        "jetbrains_mono" -> FontFamily.Monospace
        "system_sans" -> FontFamily.SansSerif
        else -> FontFamily.SansSerif
    }

private fun resolveHeadingWeight(weight: Int): FontWeight =
    when {
        weight >= 700 -> FontWeight.Bold
        weight >= 600 -> FontWeight.SemiBold
        else -> FontWeight.Medium
    }

private fun resolveCornerShape(radiusDp: Int): Shape =
    if (radiusDp >= 999) CircleShape else RoundedCornerShape(radiusDp.dp)

fun AtollThemePack.toAtollTokens(): AtollTokens {
    return AtollTokens(
        id = id,
        displayName = displayName,
        shortCode = shortCode,
        isDark = mode.equals("dark", ignoreCase = true),
        bg = parseHexColor(colors.background),
        surface = parseHexColor(colors.surface),
        surfaceElevated = parseHexColor(colors.surfaceElevated),
        primary = parseHexColor(colors.primary),
        onPrimary = parseHexColor(colors.onPrimary),
        secondary = parseHexColor(colors.secondary),
        tertiary = parseHexColor(colors.tertiary),
        error = parseHexColor(colors.error),
        textPrimary = parseHexColor(colors.textPrimary),
        textMuted = parseHexColor(colors.textMuted),
        border = parseHexColor(colors.border),
        borderFocus = parseHexColor(colors.borderFocus),
        islandColors = islandPalette.toOrderedMap(),
        fontFamily = resolveFontFamily(typography.fontKeyAndroid),
        baseSizeSp = typography.baseSizePx.sp,
        headingWeight = resolveHeadingWeight(typography.headingWeight),
        uppercaseLabels = typography.uppercaseLabels,
        cardShape = resolveCornerShape(shape.cardRadiusDp),
        buttonShape = resolveCornerShape(shape.buttonRadiusDp),
        chipShape = resolveCornerShape(shape.chipRadiusDp),
        inputShape = resolveCornerShape(shape.inputRadiusDp),
        surfaceStyle = surface.style,
        borderWidth = surface.borderWidthDp.dp,
        elevation = surface.elevationDp.dp,
        densityPreset = density.preset,
        cardPadding = density.cardPaddingDp.dp,
        listGap = density.listGapDp.dp,
        itemMinHeight = density.itemMinHeightDp.dp,
        terminalChrome = chrome.terminalChrome,
        commandPrefix = chrome.commandPrefix,
        statusPrefix = chrome.statusPrefix,
        searchPlaceholder = chrome.searchPlaceholder,
        blinkCursor = chrome.blinkCursor,
    )
}

val LocalAtollTokens = staticCompositionLocalOf<AtollTokens> {
    ThemeRegistry.fallbackCleanLightPack.toAtollTokens()
}

@Composable
fun AtollTheme(
    themePack: AtollThemePack,
    content: @Composable () -> Unit,
) {
    val tokens = remember(themePack) { themePack.toAtollTokens() }

    val colorScheme = remember(tokens) {
        if (tokens.isDark) {
            darkColorScheme(
                primary = tokens.primary,
                onPrimary = tokens.onPrimary,
                primaryContainer = tokens.surfaceElevated,
                onPrimaryContainer = tokens.primary,
                secondary = tokens.secondary,
                onSecondary = tokens.onPrimary,
                secondaryContainer = tokens.surfaceElevated,
                onSecondaryContainer = tokens.textPrimary,
                tertiary = tokens.tertiary,
                onTertiary = tokens.onPrimary,
                background = tokens.bg,
                onBackground = tokens.textPrimary,
                surface = tokens.surface,
                onSurface = tokens.textPrimary,
                surfaceVariant = tokens.surfaceElevated,
                onSurfaceVariant = tokens.textMuted,
                outline = tokens.border,
                outlineVariant = tokens.border,
                error = tokens.error,
                onError = tokens.onPrimary,
            )
        } else {
            lightColorScheme(
                primary = tokens.primary,
                onPrimary = tokens.onPrimary,
                primaryContainer = tokens.surfaceElevated,
                onPrimaryContainer = tokens.primary,
                secondary = tokens.secondary,
                onSecondary = tokens.onPrimary,
                secondaryContainer = tokens.surfaceElevated,
                onSecondaryContainer = tokens.textPrimary,
                tertiary = tokens.tertiary,
                onTertiary = tokens.onPrimary,
                background = tokens.bg,
                onBackground = tokens.textPrimary,
                surface = tokens.surface,
                onSurface = tokens.textPrimary,
                surfaceVariant = tokens.surfaceElevated,
                onSurfaceVariant = tokens.textMuted,
                outline = tokens.border,
                outlineVariant = tokens.border,
                error = tokens.error,
                onError = tokens.onPrimary,
            )
        }
    }

    val typography = remember(tokens) {
        val base = tokens.baseSizeSp.value
        Typography(
            headlineSmall = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = (base + 6f).sp,
                lineHeight = (base + 12f).sp,
            ),
            titleLarge = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = (base + 4f).sp,
                lineHeight = (base + 10f).sp,
            ),
            titleMedium = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = (base + 2f).sp,
                lineHeight = (base + 8f).sp,
            ),
            titleSmall = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = base.sp,
                lineHeight = (base + 6f).sp,
            ),
            bodyLarge = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = (base + 1f).sp,
                lineHeight = (base + 7f).sp,
            ),
            bodyMedium = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = base.sp,
                lineHeight = (base + 6f).sp,
            ),
            bodySmall = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = (base - 2f).coerceAtLeast(11f).sp,
                lineHeight = (base + 3f).sp,
            ),
            labelLarge = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = base.sp,
                lineHeight = (base + 4f).sp,
            ),
            labelMedium = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.headingWeight,
                fontSize = (base - 2f).coerceAtLeast(11f).sp,
                lineHeight = (base + 2f).sp,
            ),
            labelSmall = TextStyle(
                fontFamily = tokens.fontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = (base - 3f).coerceAtLeast(10f).sp,
                lineHeight = (base + 1f).sp,
            ),
        )
    }

    val shapes = remember(themePack) {
        Shapes(
            extraSmall = RoundedCornerShape(themePack.shape.inputRadiusDp.dp),
            small = RoundedCornerShape(themePack.shape.buttonRadiusDp.dp),
            medium = RoundedCornerShape(themePack.shape.cardRadiusDp.dp),
            large = RoundedCornerShape(themePack.shape.cardRadiusDp.dp),
        )
    }

    CompositionLocalProvider(LocalAtollTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}
