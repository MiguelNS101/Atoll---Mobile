package com.example.lan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AtollApp
import com.example.MainActivity
import com.example.R
import com.example.data.local.LocalSettingsRepository
import com.example.widget.AtollWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * ForegroundService (`dataSync`) keeping the embedded Ktor CIO LAN server alive while the
 * user switches apps or accesses the phone from the desktop extension / browser.
 */
class LanServerForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null

    private val serverManager: AtollLanServerManager
        get() = (application as AtollApp).container.lanServerManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()

        if (intent?.action == ACTION_STOP) {
            stateObserverJob?.cancel()
            stateObserverJob = null
            serviceScope.launch {
                serverManager.stop()
                AtollWidgetProvider.requestUpdate(applicationContext)
                AtollLanQuickTileService.requestListeningState(applicationContext)
                stopForegroundCompat()
                stopSelf()
            }
            return START_NOT_STICKY
        }

        // CRITICAL (Android 12+/14+): call startForeground synchronously BEFORE launching any coroutine.
        val initialNotification = buildNotification(serverManager.state.value, starting = !serverManager.state.value.isRunning)
        startForegroundCompat(initialNotification)

        if (stateObserverJob == null) {
            stateObserverJob = serviceScope.launch {
                serverManager.state.collectLatest { state ->
                    if (state.isRunning) {
                        updateNotification(buildNotification(state, starting = false))
                    }
                    AtollWidgetProvider.requestUpdate(applicationContext)
                    AtollLanQuickTileService.requestListeningState(applicationContext)
                }
            }
        }

        serviceScope.launch {
            val result = serverManager.start()
            AtollWidgetProvider.requestUpdate(applicationContext)
            AtollLanQuickTileService.requestListeningState(applicationContext)
            if (result.isFailure) {
                stopForegroundCompat()
                stopSelf()
            } else {
                updateNotification(buildNotification(serverManager.state.value, starting = false))
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        stateObserverJob?.cancel()
        stateObserverJob = null
        val manager = runCatching { serverManager }.getOrNull()
        if (manager != null && manager.state.value.isRunning) {
            CoroutineScope(Dispatchers.IO).launch {
                manager.stop()
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.lan_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.lan_notification_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun updateNotification(notification: Notification) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(state: LanServerState, starting: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, LanServerForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = getString(R.string.lan_notification_title)
        val contentText = if (starting && !state.isRunning) {
            getString(R.string.lan_notification_starting)
        } else {
            val url = state.primaryUrl ?: "http://0.0.0.0:${state.port ?: LocalSettingsRepository.DEFAULT_LAN_PORT}"
            getString(
                R.string.lan_notification_running_summary,
                url,
                state.connectedClients,
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_share_island)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(
                0,
                getString(R.string.lan_notification_action_stop),
                stopPendingIntent,
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID = "atoll_lan_server"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.example.lan.ACTION_START"
        const val ACTION_STOP = "com.example.lan.ACTION_STOP"
        private const val REQUEST_CODE_OPEN = 1001
        private const val REQUEST_CODE_STOP = 1002

        fun start(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LanServerForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LanServerForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                appCtx.startService(intent)
            }.onFailure {
                // Fallback if background service start is restricted while service is already down
                appCtx.stopService(intent)
            }
        }
    }
}
