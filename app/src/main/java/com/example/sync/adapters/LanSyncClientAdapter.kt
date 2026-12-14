package com.example.sync.adapters

import com.example.core.AtollJson
import com.example.core.E2eeMeta
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.lan.LanE2eeMetaPutRequest
import com.example.lan.LanE2eeMetaResponse
import com.example.lan.LanMetaResponse
import com.example.lan.LanPullResponse
import com.example.lan.LanSyncPushRequest
import com.example.lan.LanWsDeltaEvent
import com.example.sync.ConnectionTestResult
import com.example.sync.CryptoVault
import com.example.sync.PullResult
import com.example.sync.SyncAdapter
import com.example.sync.SyncDriverId
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * BYOB LAN / Tailscale sync client connecting to another Atoll LAN v2 server over HTTP + WebSocket.
 * Matches `ANDROID_HANDOFF.md` Section 4.
 */
class LanSyncClientAdapter(
    engine: HttpClientEngine? = null,
) : SyncAdapter {

    override val driverId: SyncDriverId = SyncDriverId.LAN

    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            install(ContentNegotiation) { json(AtollJson) }
            install(WebSockets)
        }
    } else {
        HttpClient(CIO) {
            install(ContentNegotiation) { json(AtollJson) }
            install(WebSockets)
        }
    }

    private var baseUrl: String = ""
    private var pin: String = ""

    override suspend fun configure(config: Map<String, String>) {
        val rawUrl = config["baseUrl"].orEmpty().trim().trimEnd('/')
        require(rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            "Endereço LAN inválido: informe http:// ou https://."
        }
        baseUrl = rawUrl
        pin = config["pin"].orEmpty().trim()
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val startedAt = System.currentTimeMillis()
        return runCatching {
            val metaResp = client.get("$baseUrl/api/v2/meta") {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            }
            if (metaResp.status.value !in 200..299) {
                val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                return@runCatching ConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = "Servidor LAN retornou HTTP ${metaResp.status.value}",
                )
            }

            val meta = AtollJson.decodeFromString(LanMetaResponse.serializer(), metaResp.bodyAsText())
            if (meta.pinRequired) {
                val verifyResp = client.post("$baseUrl/api/v2/auth/verify") {
                    applyPinHeader()
                    header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                }
                if (verifyResp.status == HttpStatusCode.Unauthorized) {
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    return@runCatching ConnectionTestResult(
                        ok = false,
                        latencyMs = latency,
                        message = "PIN inválido ou ausente (HTTP 401).",
                    )
                }
                if (verifyResp.status.value !in 200..299) {
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    return@runCatching ConnectionTestResult(
                        ok = false,
                        latencyMs = latency,
                        message = "Falha ao validar PIN (HTTP ${verifyResp.status.value}).",
                    )
                }
            }

            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            ConnectionTestResult(
                ok = true,
                latencyMs = latency,
                message = "Conectado a ${meta.deviceName} (${latency}ms)",
            )
        }.getOrElse { err ->
            ConnectionTestResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
                message = err.message ?: "Não foi possível conectar ao servidor LAN.",
            )
        }
    }

    override suspend fun pushDeltas(records: List<SyncRecord>) {
        if (records.isEmpty()) return
        val body = AtollJson.encodeToString(
            LanSyncPushRequest.serializer(),
            LanSyncPushRequest(records = records),
        )
        val resp = client.post("$baseUrl/api/v2/sync/push") {
            applyPinHeader()
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (resp.status == HttpStatusCode.Unauthorized) {
            throw IllegalStateException("PIN inválido ou ausente no servidor LAN (HTTP 401).")
        }
        if (resp.status == HttpStatusCode.Locked) {
            throw IllegalStateException("Servidor LAN está com o cofre E2EE bloqueado (HTTP 423).")
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("LAN pushDeltas falhou (HTTP ${resp.status.value}).")
        }
    }

    override suspend fun pullDeltas(sinceCursor: String?): PullResult {
        val sinceParam = URLEncoder.encode(sinceCursor?.ifBlank { "0" } ?: "0", StandardCharsets.UTF_8.name())
        val resp = client.get("$baseUrl/api/v2/sync/pull?since=$sinceParam") {
            applyPinHeader()
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        }
        if (resp.status == HttpStatusCode.Unauthorized) {
            throw IllegalStateException("PIN inválido ou ausente no servidor LAN (HTTP 401).")
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("LAN pullDeltas falhou (HTTP ${resp.status.value}).")
        }
        val parsed = AtollJson.decodeFromString(LanPullResponse.serializer(), resp.bodyAsText())
        return PullResult(
            records = parsed.records,
            nextCursor = parsed.nextCursor ?: sinceCursor,
            hasMore = parsed.hasMore,
        )
    }

    override suspend fun fetchE2eeMeta(): E2eeMeta? {
        val resp = client.get("$baseUrl/api/v2/sync/e2ee-meta") {
            applyPinHeader()
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        }
        if (resp.status == HttpStatusCode.NotFound || resp.status == HttpStatusCode.MethodNotAllowed) {
            val pulled = pullDeltas(sinceCursor = "0")
            val metaRec = pulled.records.firstOrNull {
                it.id == CryptoVault.E2EE_META_RECORD_ID || it.entityType == SyncRecordEntityType.E2EE_META
            } ?: return null
            return AtollJson.decodeFromString(E2eeMeta.serializer(), metaRec.payload)
        }
        if (resp.status == HttpStatusCode.Unauthorized) {
            throw IllegalStateException("PIN inválido ou ausente (HTTP 401).")
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("LAN fetchE2eeMeta falhou (HTTP ${resp.status.value}).")
        }
        val text = resp.bodyAsText()
        val wrapped = runCatching {
            AtollJson.decodeFromString(LanE2eeMetaResponse.serializer(), text).meta
        }.getOrNull()
        if (wrapped != null) return wrapped
        return runCatching {
            AtollJson.decodeFromString(E2eeMeta.serializer(), text)
        }.getOrNull()
    }

    override suspend fun saveE2eeMeta(meta: E2eeMeta) {
        val body = AtollJson.encodeToString(
            LanE2eeMetaPutRequest.serializer(),
            LanE2eeMetaPutRequest(meta = meta, updatedAt = System.currentTimeMillis()),
        )
        val resp = client.put("$baseUrl/api/v2/sync/e2ee-meta") {
            applyPinHeader()
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (resp.status == HttpStatusCode.NotFound || resp.status == HttpStatusCode.MethodNotAllowed) {
            pushDeltas(
                listOf(
                    SyncRecord(
                        id = CryptoVault.E2EE_META_RECORD_ID,
                        entityType = SyncRecordEntityType.E2EE_META,
                        updatedAt = System.currentTimeMillis(),
                        deletedAt = null,
                        encrypted = false,
                        payload = AtollJson.encodeToString(E2eeMeta.serializer(), meta),
                    ),
                ),
            )
            return
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("LAN saveE2eeMeta falhou (HTTP ${resp.status.value}).")
        }
    }

    override fun subscribe(onRemoteChange: (List<SyncRecord>) -> Unit): () -> Unit {
        val wsBase = when {
            baseUrl.startsWith("https://") -> "wss://" + baseUrl.removePrefix("https://")
            baseUrl.startsWith("http://") -> "ws://" + baseUrl.removePrefix("http://")
            else -> return {}
        }
        val wsUrl = if (pin.isNotBlank()) {
            val encodedPin = URLEncoder.encode(pin, StandardCharsets.UTF_8.name())
            "$wsBase/api/v2/ws?pin=$encodedPin"
        } else {
            "$wsBase/api/v2/ws"
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val job = scope.launch {
            var backoffMs = 1_000L
            while (isActive) {
                runCatching {
                    client.webSocket(urlString = wsUrl) {
                        backoffMs = 1_000L
                        try {
                            for (frame in incoming) {
                                if (frame is Frame.Text) {
                                    val event = runCatching {
                                        AtollJson.decodeFromString(
                                            LanWsDeltaEvent.serializer(),
                                            frame.readText(),
                                        )
                                    }.getOrNull()
                                    if (event != null && event.type == "delta" && event.records.isNotEmpty()) {
                                        onRemoteChange(event.records)
                                    }
                                }
                            }
                        } finally {
                            runCatching {
                                close(CloseReason(CloseReason.Codes.NORMAL, "unsubscribe"))
                            }
                        }
                    }
                }
                if (!isActive) break
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(30_000L)
            }
        }

        return {
            job.cancel()
        }
    }

    override fun exportPairingConfig(): PairingPayload = PairingPayload(
        v = 2,
        driver = PairingDriver.LAN,
        config = mapOf("baseUrl" to baseUrl),
    )

    private fun io.ktor.client.request.HttpRequestBuilder.applyPinHeader() {
        if (pin.isNotBlank()) {
            header("x-auth-pin", pin)
        }
    }
}
