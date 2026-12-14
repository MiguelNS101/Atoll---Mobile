package com.example.lan

import com.example.ui.theme.AtollThemePack
import java.util.Locale

/**
 * Generates the exact `:root` CSS custom properties documented in ANDROID_HANDOFF.md Section 7.2
 * so the embedded Web SPA mirrors the active Android theme (`clean_light`, `clean_dark`, `cyber_neon`).
 */
object ThemeCssGenerator {
    fun generateCss(theme: AtollThemePack): String {
        val borderWidth = formatCssNumber(theme.surface.borderWidthDp)
        val elevation = formatCssNumber(theme.surface.elevationDp)
        val isDark = theme.mode.equals("dark", ignoreCase = true)
        val textTransform = if (theme.typography.uppercaseLabels) "uppercase" else "none"
        val cardShadow = if (theme.surface.style == "elevated" && theme.surface.elevationDp > 0.0) {
            if (isDark) "0 8px 24px rgba(0, 0, 0, 0.35)" else "0 2px 10px rgba(15, 23, 42, 0.06)"
        } else {
            "none"
        }

        return buildString {
            appendLine(":root {")
            appendLine("  color-scheme: ${if (isDark) "dark" else "light"};")
            // 12 semantic color tokens
            appendLine("  --atoll-bg: ${theme.colors.background};")
            appendLine("  --atoll-surface: ${theme.colors.surface};")
            appendLine("  --atoll-surface-elevated: ${theme.colors.surfaceElevated};")
            appendLine("  --atoll-primary: ${theme.colors.primary};")
            appendLine("  --atoll-on-primary: ${theme.colors.onPrimary};")
            appendLine("  --atoll-secondary: ${theme.colors.secondary};")
            appendLine("  --atoll-tertiary: ${theme.colors.tertiary};")
            appendLine("  --atoll-error: ${theme.colors.error};")
            appendLine("  --atoll-text-primary: ${theme.colors.textPrimary};")
            appendLine("  --atoll-text-muted: ${theme.colors.textMuted};")
            appendLine("  --atoll-border: ${theme.colors.border};")
            appendLine("  --atoll-border-focus: ${theme.colors.borderFocus};")
            // 8 island palette tokens
            appendLine("  --atoll-island-blue: ${theme.islandPalette.blue};")
            appendLine("  --atoll-island-purple: ${theme.islandPalette.purple};")
            appendLine("  --atoll-island-green: ${theme.islandPalette.green};")
            appendLine("  --atoll-island-orange: ${theme.islandPalette.orange};")
            appendLine("  --atoll-island-red: ${theme.islandPalette.red};")
            appendLine("  --atoll-island-cyan: ${theme.islandPalette.cyan};")
            appendLine("  --atoll-island-pink: ${theme.islandPalette.pink};")
            appendLine("  --atoll-island-yellow: ${theme.islandPalette.yellow};")
            // 3 typography tokens
            appendLine("  --atoll-font-ui: ${theme.typography.fontStackWeb};")
            appendLine("  --atoll-font-size: ${theme.typography.baseSizePx}px;")
            appendLine("  --atoll-heading-weight: ${theme.typography.headingWeight};")
            // 4 shape tokens
            appendLine("  --atoll-radius-card: ${theme.shape.cardRadiusDp}px;")
            appendLine("  --atoll-radius-btn: ${theme.shape.buttonRadiusDp}px;")
            appendLine("  --atoll-radius-chip: ${theme.shape.chipRadiusDp}px;")
            appendLine("  --atoll-radius-input: ${theme.shape.inputRadiusDp}px;")
            // 2 surface tokens
            appendLine("  --atoll-border-width: ${borderWidth}px;")
            appendLine("  --atoll-elevation: $elevation;")
            // 3 density tokens
            appendLine("  --atoll-card-padding: ${theme.density.cardPaddingDp}px;")
            appendLine("  --atoll-list-gap: ${theme.density.listGapDp}px;")
            appendLine("  --atoll-item-min-height: ${theme.density.itemMinHeightDp}px;")
            // Supplemental presentation helpers for the Web SPA
            appendLine("  --atoll-text-transform: $textTransform;")
            appendLine("  --atoll-card-shadow: $cardShadow;")
            appendLine("}")
        }
    }

    private fun formatCssNumber(value: Double): String {
        val asLong = value.toLong()
        return if (value == asLong.toDouble()) {
            asLong.toString()
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }
}
