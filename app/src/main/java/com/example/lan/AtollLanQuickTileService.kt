package com.example.lan

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.AtollApp
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile (API 24+) allowing one-tap toggle of the embedded Atoll LAN
 * Server directly from the notification shade.
 */
class AtollLanQuickTileService : TileService() {
    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateJob: Job? = null

    private fun serverManagerOrNull(): AtollLanServerManager? =
        (application as? AtollApp)?.container?.lanServerManager

    override fun onStartListening() {
        super.onStartListening()
        val manager = serverManagerOrNull()
        renderTile(manager?.state?.value ?: LanServerState())

        stateJob?.cancel()
        if (manager != null) {
            stateJob = tileScope.launch {
                manager.state.collectLatest { state ->
                    renderTile(state)
                }
            }
        }
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val manager = serverManagerOrNull()
        val currentlyRunning = manager?.state?.value?.isRunning == true
        if (currentlyRunning) {
            LanServerForegroundService.stop(this)
            renderOptimisticState(running = false, port = null)
        } else {
            LanServerForegroundService.start(this)
            renderOptimisticState(running = true, port = manager?.state?.value?.port)
        }
    }

    override fun onDestroy() {
        stateJob?.cancel()
        stateJob = null
        tileScope.cancel()
        super.onDestroy()
    }

    private fun renderTile(state: LanServerState) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.qs_tile_lan_label)
        tile.state = if (state.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (state.isRunning) {
                state.port?.let { ":$it" } ?: getString(R.string.qs_tile_lan_starting)
            } else {
                getString(R.string.qs_tile_lan_offline)
            }
        }
        tile.updateTile()
    }

    private fun renderOptimisticState(running: Boolean, port: Int?) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.qs_tile_lan_label)
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (running) {
                port?.let { ":$it" } ?: getString(R.string.qs_tile_lan_starting)
            } else {
                getString(R.string.qs_tile_lan_offline)
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestListeningState(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                requestListeningState(
                    appCtx,
                    ComponentName(appCtx, AtollLanQuickTileService::class.java),
                )
            }
        }
    }
}
