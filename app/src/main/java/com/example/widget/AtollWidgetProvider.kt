package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import com.example.AtollApp
import com.example.MainActivity
import com.example.R
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.ThemeRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 4x1 home screen widget reflecting the active Atoll theme pack (Clean Light, Clean Dark,
 * Cyber Neon), live Room counts, LAN server badge, and 1-tap actions to Search, Add Bookmark,
 * or open the Devices/LAN tab.
 */
class AtollWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? AtollApp ?: return@launch
                val container = app.container
                val themeId = runCatching {
                    container.localSettings.selectedThemeId.first()
                }.getOrDefault(ThemeRegistry.DEFAULT_THEME_ID)
                val themes = container.themeRegistry.loadThemes(context.applicationContext)
                val activeTheme = container.themeRegistry.resolveTheme(themes, themeId)

                val islandsCount = runCatching {
                    container.outboxRepository.observeActiveIslandCount().first()
                }.getOrDefault(0)
                val bookmarksCount = runCatching {
                    container.outboxRepository.observeActiveBookmarkCount().first()
                }.getOrDefault(0)
                val lanOnline = container.lanServerManager.state.value.isRunning

                val views = buildRemoteViews(
                    context = context.applicationContext,
                    theme = activeTheme,
                    islandsCount = islandsCount,
                    bookmarksCount = bookmarksCount,
                    lanOnline = lanOnline,
                )

                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_WIDGET_ACTION = "com.example.widget.EXTRA_WIDGET_ACTION"
        const val ACTION_OPEN_SEARCH = "OPEN_SEARCH"
        const val ACTION_OPEN_ADD_BOOKMARK = "OPEN_ADD_BOOKMARK"
        const val ACTION_OPEN_DEVICES = "OPEN_DEVICES"
        const val ACTION_OPEN_HOME = "OPEN_HOME"

        private const val REQ_HOME = 5100
        private const val REQ_SEARCH = 5101
        private const val REQ_ADD = 5102
        private const val REQ_DEVICES = 5103

        fun requestUpdate(context: Context) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx) ?: return
            val component = ComponentName(appCtx, AtollWidgetProvider::class.java)
            val ids = runCatching { manager.getAppWidgetIds(component) }.getOrDefault(intArrayOf())
            if (ids.isEmpty()) return

            val intent = Intent(appCtx, AtollWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            appCtx.sendBroadcast(intent)
        }

        internal fun buildRemoteViews(
            context: Context,
            theme: AtollThemePack,
            islandsCount: Int,
            bookmarksCount: Int,
            lanOnline: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_atoll_4x1)

            val surfaceColor = parseColorSafe(theme.colors.surface, Color.WHITE)
            val elevatedColor = parseColorSafe(theme.colors.surfaceElevated, Color.LTGRAY)
            val borderColor = parseColorSafe(theme.colors.border, Color.GRAY)
            val primaryColor = parseColorSafe(theme.colors.primary, Color.BLUE)
            val onPrimaryColor = parseColorSafe(theme.colors.onPrimary, Color.WHITE)
            val textPrimary = parseColorSafe(theme.colors.textPrimary, Color.BLACK)
            val textMuted = parseColorSafe(theme.colors.textMuted, Color.DKGRAY)
            val onlineColor = parseColorSafe(theme.islandPalette.green, primaryColor)

            val density = context.resources.displayMetrics.density
            val outerRadiusPx = theme.shape.widgetOuterRadiusPx * density
            val innerRadiusPx = theme.shape.widgetInnerRadiusPx * density
            val borderStrokePx = (theme.surface.borderWidthDp.toFloat().coerceAtLeast(1f)) * density

            // Render crisp card background matching Clean Light / Clean Dark / Cyber Neon corners & border
            val cardBitmap = renderRoundedRectBitmap(
                widthPx = (320 * density).toInt().coerceAtLeast(160),
                heightPx = (72 * density).toInt().coerceAtLeast(48),
                fillColor = surfaceColor,
                strokeColor = if (theme.chrome.terminalChrome) primaryColor else borderColor,
                strokeWidthPx = borderStrokePx,
                cornerRadiusPx = outerRadiusPx,
            )
            views.setImageViewBitmap(R.id.widget_bg_image, cardBitmap)

            val btnSizePx = (40 * density).toInt().coerceAtLeast(32)
            val secondaryBtnBitmap = renderRoundedRectBitmap(
                widthPx = btnSizePx,
                heightPx = btnSizePx,
                fillColor = elevatedColor,
                strokeColor = borderColor,
                strokeWidthPx = borderStrokePx,
                cornerRadiusPx = innerRadiusPx,
            )
            val primaryBtnBitmap = renderRoundedRectBitmap(
                widthPx = btnSizePx,
                heightPx = btnSizePx,
                fillColor = primaryColor,
                strokeColor = primaryColor,
                strokeWidthPx = borderStrokePx,
                cornerRadiusPx = innerRadiusPx,
            )

            views.setImageViewBitmap(R.id.widget_btn_search_bg, secondaryBtnBitmap)
            views.setImageViewBitmap(R.id.widget_btn_add_bg, primaryBtnBitmap)
            views.setImageViewBitmap(R.id.widget_btn_devices_bg, secondaryBtnBitmap)

            views.setInt(R.id.widget_btn_search_icon, "setColorFilter", primaryColor)
            views.setInt(R.id.widget_btn_add_icon, "setColorFilter", onPrimaryColor)
            views.setInt(
                R.id.widget_btn_devices_icon,
                "setColorFilter",
                if (lanOnline) onlineColor else primaryColor,
            )

            // Title & counts formatted using theme chrome rules
            val baseName = context.getString(R.string.app_name)
            val formattedTitle = if (theme.chrome.terminalChrome) {
                "${theme.chrome.commandPrefix}${baseName.uppercase()}"
            } else {
                baseName
            }
            views.setTextViewText(R.id.widget_title, formattedTitle)
            views.setTextColor(R.id.widget_title, textPrimary)

            val countsText = context.getString(R.string.widget_counts_format, islandsCount, bookmarksCount)
            views.setTextViewText(
                R.id.widget_counts,
                if (theme.typography.uppercaseLabels) countsText.uppercase() else countsText,
            )
            views.setTextColor(R.id.widget_counts, textMuted)

            if (lanOnline) {
                views.setViewVisibility(R.id.widget_lan_badge, View.VISIBLE)
                val badgeText = if (theme.chrome.terminalChrome) "[LAN]" else context.getString(R.string.widget_lan_badge)
                views.setTextViewText(R.id.widget_lan_badge, badgeText)
                views.setTextColor(R.id.widget_lan_badge, onlineColor)
            } else {
                views.setViewVisibility(R.id.widget_lan_badge, View.GONE)
            }

            // 1-tap PendingIntents targeting MainActivity
            views.setOnClickPendingIntent(
                R.id.widget_info_container,
                createActionPendingIntent(context, ACTION_OPEN_HOME, REQ_HOME),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_search,
                createActionPendingIntent(context, ACTION_OPEN_SEARCH, REQ_SEARCH),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_add,
                createActionPendingIntent(context, ACTION_OPEN_ADD_BOOKMARK, REQ_ADD),
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_devices,
                createActionPendingIntent(context, ACTION_OPEN_DEVICES, REQ_DEVICES),
            )

            return views
        }

        private fun createActionPendingIntent(
            context: Context,
            actionKey: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_WIDGET_ACTION, actionKey)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun parseColorSafe(hex: String, fallback: Int): Int =
            runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

        private fun renderRoundedRectBitmap(
            widthPx: Int,
            heightPx: Int,
            fillColor: Int,
            strokeColor: Int,
            strokeWidthPx: Float,
            cornerRadiusPx: Float,
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val inset = strokeWidthPx / 2f
            val rect = RectF(inset, inset, widthPx - inset, heightPx - inset)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = fillColor
            }
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, fillPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = strokeColor
                strokeWidth = strokeWidthPx
            }
            canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, strokePaint)
            return bitmap
        }
    }
}
