package com.example.lan

import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * Selects an available TCP port within `8080..8099`, trying the preferred port first.
 */
object PortSelector {
    val DEFAULT_PORT_RANGE: IntRange = 8080..8099

    fun findAvailablePort(
        preferredPort: Int = DEFAULT_PORT_RANGE.first,
        range: IntRange = DEFAULT_PORT_RANGE,
    ): Int {
        val candidates = buildList {
            if (preferredPort in range) add(preferredPort)
            for (port in range) {
                if (port != preferredPort) add(port)
            }
        }

        for (port in candidates) {
            if (isPortFree(port)) {
                return port
            }
        }

        throw IllegalStateException(
            "Nenhuma porta disponível encontrada na faixa ${range.first}..${range.last}.",
        )
    }

    private fun isPortFree(port: Int): Boolean = runCatching {
        ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port))
            true
        }
    }.getOrDefault(false)
}
