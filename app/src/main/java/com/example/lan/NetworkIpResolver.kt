package com.example.lan

import java.net.Inet4Address
import java.net.NetworkInterface

enum class NetworkAddressKind {
    WIFI_LAN,
    TAILSCALE_VPN,
    OTHER,
}

data class DeviceNetworkAddress(
    val interfaceName: String,
    val ipAddress: String,
    val kind: NetworkAddressKind,
) {
    fun buildUrl(port: Int): String = "http://$ipAddress:$port"
}

/**
 * Resolves active non-loopback IPv4 interfaces on the Android device, classifying
 * local Wi-Fi / LAN addresses separately from Tailscale (`100.64.0.0/10`) and VPN tunnels.
 */
object NetworkIpResolver {
    fun resolveAddresses(): List<DeviceNetworkAddress> {
        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val seenIps = LinkedHashSet<String>()
        val results = mutableListOf<DeviceNetworkAddress>()

        for (netIf in interfaces) {
            val isUsable = runCatching {
                netIf.isUp && !netIf.isLoopback && !netIf.isVirtual
            }.getOrDefault(false)
            if (!isUsable) continue

            val ifName = netIf.name.orEmpty().lowercase()
            val addrs = runCatching { netIf.inetAddresses.toList() }.getOrDefault(emptyList())

            for (addr in addrs) {
                if (addr !is Inet4Address) continue
                if (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) continue
                val hostIp = addr.hostAddress ?: continue
                if (!seenIps.add(hostIp)) continue

                results += DeviceNetworkAddress(
                    interfaceName = netIf.name.orEmpty(),
                    ipAddress = hostIp,
                    kind = classify(ifName, hostIp),
                )
            }
        }

        return results.sortedWith(
            compareBy<DeviceNetworkAddress> { kindSortOrder(it.kind) }
                .thenBy { it.interfaceName }
                .thenBy { it.ipAddress },
        )
    }

    internal fun classify(interfaceName: String, ipv4: String): NetworkAddressKind {
        val octets = ipv4.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size == 4) {
            val first = octets[0]
            val second = octets[1]
            // CGNAT 100.64.0.0/10 used by Tailscale
            if (first == 100 && second in 64..127) {
                return NetworkAddressKind.TAILSCALE_VPN
            }
        }
        val lowerIf = interfaceName.lowercase()
        if (lowerIf.startsWith("tailscale") || lowerIf.startsWith("tun") || lowerIf.startsWith("wg")) {
            return NetworkAddressKind.TAILSCALE_VPN
        }
        if (octets.size == 4) {
            val first = octets[0]
            val second = octets[1]
            val isRfc1918 = first == 10 ||
                (first == 172 && second in 16..31) ||
                (first == 192 && second == 168)
            if (isRfc1918) {
                return NetworkAddressKind.WIFI_LAN
            }
        }
        return NetworkAddressKind.OTHER
    }

    private fun kindSortOrder(kind: NetworkAddressKind): Int = when (kind) {
        NetworkAddressKind.WIFI_LAN -> 0
        NetworkAddressKind.TAILSCALE_VPN -> 1
        NetworkAddressKind.OTHER -> 2
    }
}
