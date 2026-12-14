package com.example.lan

import androidx.compose.runtime.Immutable
import com.example.ui.theme.ThemeRegistry

@Immutable
data class LanServerState(
    val isRunning: Boolean = false,
    val port: Int? = null,
    val addresses: List<DeviceNetworkAddress> = emptyList(),
    val pinEnabled: Boolean = false,
    val connectedClients: Int = 0,
    val activeThemeId: String = ThemeRegistry.DEFAULT_THEME_ID,
    val lastError: String? = null,
) {
    val localUrls: List<String>
        get() {
            val activePort = port ?: return emptyList()
            return addresses
                .filter { it.kind == NetworkAddressKind.WIFI_LAN || it.kind == NetworkAddressKind.OTHER }
                .map { it.buildUrl(activePort) }
        }

    val tailscaleUrls: List<String>
        get() {
            val activePort = port ?: return emptyList()
            return addresses
                .filter { it.kind == NetworkAddressKind.TAILSCALE_VPN }
                .map { it.buildUrl(activePort) }
        }

    val primaryUrl: String?
        get() = localUrls.firstOrNull()
            ?: tailscaleUrls.firstOrNull()
            ?: port?.let { "http://127.0.0.1:$it" }
}
