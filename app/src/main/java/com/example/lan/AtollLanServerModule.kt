package com.example.lan

import com.example.core.AtollJson
import com.example.core.E2eeMeta
import com.example.core.SyncRecord
import com.example.ui.theme.AtollThemePack
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.jvm.javaio.toInputStream
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class LanMetaResponse(
    val app: String = "Atoll",
    val version: Int = 2,
    val schemaVersion: Int = 2,
    val deviceName: String,
    val deviceId: String,
    val pinRequired: Boolean,
    val activeThemeId: String,
)

@Serializable
data class LanPinVerifyRequest(
    val pin: String? = null,
)

@Serializable
data class LanOkResponse(
    val ok: Boolean = true,
)

@Serializable
data class LanErrorResponse(
    val error: String,
)

@Serializable
data class LanSyncPushRequest(
    val records: List<SyncRecord>,
)

@Serializable
data class LanSyncPushResponse(
    val ok: Boolean = true,
    val accepted: Int,
)

@Serializable
data class LanE2eeMetaResponse(
    val meta: E2eeMeta? = null,
)

@Serializable
data class LanE2eeMetaPutRequest(
    val meta: E2eeMeta? = null,
    val updatedAt: Long? = null,
)

@Serializable
data class LanWsDeltaEvent(
    val type: String = "delta",
    val records: List<SyncRecord>,
)

@Serializable
data class LanWsFilesChangedEvent(
    val type: String = "files_changed",
)

/**
 * Tracks active WebSocket clients and broadcasts JSON delta / file events safely.
 */
class LanWebSocketHub {
    private val sessions = CopyOnWriteArraySet<DefaultWebSocketServerSession>()
    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    fun register(session: DefaultWebSocketServerSession) {
        sessions.add(session)
        _connectedClients.value = sessions.size
    }

    fun unregister(session: DefaultWebSocketServerSession) {
        sessions.remove(session)
        _connectedClients.value = sessions.size
    }

    suspend fun broadcastDelta(records: List<SyncRecord>) {
        if (records.isEmpty() || sessions.isEmpty()) return
        val json = AtollJson.encodeToString(
            LanWsDeltaEvent.serializer(),
            LanWsDeltaEvent(records = records),
        )
        broadcastText(json)
    }

    suspend fun broadcastFilesChanged() {
        if (sessions.isEmpty()) return
        val json = AtollJson.encodeToString(
            LanWsFilesChangedEvent.serializer(),
            LanWsFilesChangedEvent(),
        )
        broadcastText(json)
    }

    suspend fun closeAll() {
        val snapshot = sessions.toList()
        sessions.clear()
        _connectedClients.value = 0
        for (session in snapshot) {
            runCatching {
                session.close(CloseReason(CloseReason.Codes.GOING_AWAY, "Servidor encerrado"))
            }
        }
    }

    private suspend fun broadcastText(payload: String) {
        val deadSessions = mutableListOf<DefaultWebSocketServerSession>()
        for (session in sessions) {
            val sent = runCatching {
                session.send(Frame.Text(payload))
                true
            }.getOrDefault(false)
            if (!sent) {
                deadSessions += session
            }
        }
        if (deadSessions.isNotEmpty()) {
            sessions.removeAll(deadSessions.toSet())
            _connectedClients.value = sessions.size
        }
    }
}

data class LanServerDependencies(
    val deviceName: String,
    val deviceIdProvider: suspend () -> String,
    val pinProvider: () -> String,
    val themeProvider: () -> AtollThemePack,
    val indexHtmlProvider: () -> String,
    val fileStorage: FileTransferStorage,
    val syncBridge: LanSyncBridge,
    val wsHub: LanWebSocketHub = LanWebSocketHub(),
)

internal fun isPinAuthorized(expectedPin: String, providedPin: String?): Boolean {
    val expected = expectedPin.trim()
    if (expected.isEmpty()) return true
    val actual = providedPin?.trim() ?: return false
    return MessageDigest.isEqual(
        expected.toByteArray(StandardCharsets.UTF_8),
        actual.toByteArray(StandardCharsets.UTF_8),
    )
}

private val PUBLIC_API_PATHS = setOf(
    "/api/v2/meta",
    "/api/v2/theme.css",
    "/api/v2/auth/verify",
    "/api/v2/ws",
)

private const val INVALID_PIN_MESSAGE = "PIN inválido ou ausente"
private const val HEADER_AUTH_PIN = "x-auth-pin"
private const val HEADER_FILE_NAME = "x-file-name"

/**
 * Configures the full Atoll LAN v2 HTTP + WebSocket API contract documented in ANDROID_HANDOFF.md Section 4.
 * Decoupled from Android runtime so it runs identically inside Ktor CIO and Ktor `testApplication`.
 */
fun Application.configureAtollLanServer(deps: LanServerDependencies) {
    install(ContentNegotiation) {
        json(AtollJson)
    }

    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 30.seconds
        maxFrameSize = Long.MAX_VALUE
        masking = false
    }

    install(CORS) {
        // Required by ANDROID_HANDOFF.md Section 4 so browser extensions (chrome-extension://,
        // moz-extension://) and local web browsers can reach the device LAN server.
        anyHost()
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Accept)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HEADER_AUTH_PIN)
        allowHeader(HEADER_FILE_NAME)
        exposeHeader(HttpHeaders.ContentDisposition)
    }

    install(StatusPages) {
        exception<VaultLockedException> { call, cause ->
            call.respond(
                HttpStatusCode.Locked,
                LanErrorResponse(cause.message ?: "Cofre criptografado bloqueado."),
            )
        }
        exception<IllegalArgumentException> { call, cause ->
            call.respond(
                HttpStatusCode.BadRequest,
                LanErrorResponse(cause.message ?: "Requisição inválida."),
            )
        }
        exception<SecurityException> { call, cause ->
            call.respond(
                HttpStatusCode.BadRequest,
                LanErrorResponse(cause.message ?: "Caminho de arquivo não permitido."),
            )
        }
        exception<SerializationException> { call, _ ->
            call.respond(
                HttpStatusCode.BadRequest,
                LanErrorResponse("JSON inválido no corpo da requisição."),
            )
        }
        exception<Throwable> { call, _ ->
            call.respond(
                HttpStatusCode.InternalServerError,
                LanErrorResponse("Erro interno no servidor LAN do Atoll."),
            )
        }
    }

    // Reactive PIN authentication middleware evaluated dynamically per request
    val pinAuthPlugin = createApplicationPlugin(name = "AtollReactivePinAuth") {
        onCall { call ->
            if (call.request.httpMethod == HttpMethod.Options) return@onCall
            val path = call.request.path()
            if (!path.startsWith("/api/v2/")) return@onCall
            if (path in PUBLIC_API_PATHS) return@onCall

            val expectedPin = deps.pinProvider()
            val providedPin = call.request.headers[HEADER_AUTH_PIN]
            if (!isPinAuthorized(expectedPin, providedPin)) {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    LanErrorResponse(INVALID_PIN_MESSAGE),
                )
            }
        }
    }
    install(pinAuthPlugin)

    routing {
        // --- Public routes ---

        get("/") {
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(
                text = deps.indexHtmlProvider(),
                contentType = ContentType.Text.Html.withCharset(Charsets.UTF_8),
            )
        }

        get("/api/v2/meta") {
            val activeTheme = deps.themeProvider()
            val pinRequired = deps.pinProvider().trim().isNotEmpty()
            val deviceId = deps.deviceIdProvider()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(
                LanMetaResponse(
                    deviceName = deps.deviceName,
                    deviceId = deviceId,
                    pinRequired = pinRequired,
                    activeThemeId = activeTheme.id,
                ),
            )
        }

        get("/api/v2/theme.css") {
            val css = ThemeCssGenerator.generateCss(deps.themeProvider())
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(
                text = css,
                contentType = ContentType.Text.CSS.withCharset(Charsets.UTF_8),
            )
        }

        post("/api/v2/auth/verify") {
            val expectedPin = deps.pinProvider()
            val headerPin = call.request.headers[HEADER_AUTH_PIN]
            val bodyPin = if (headerPin == null) {
                val rawBody = runCatching { call.receiveText() }.getOrDefault("")
                if (rawBody.isNotBlank()) {
                    runCatching {
                        AtollJson.decodeFromString(LanPinVerifyRequest.serializer(), rawBody).pin
                    }.getOrNull()
                } else {
                    null
                }
            } else {
                null
            }

            val providedPin = headerPin ?: bodyPin
            if (isPinAuthorized(expectedPin, providedPin)) {
                call.respond(HttpStatusCode.OK, LanOkResponse(ok = true))
            } else {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    LanErrorResponse(INVALID_PIN_MESSAGE),
                )
            }
        }

        // --- PIN-protected Sync routes ---

        post("/api/v2/sync/push") {
            val request = call.receive<LanSyncPushRequest>()
            val result = deps.syncBridge.applyPushedRecords(request.records)
            if (result.appliedRecords.isNotEmpty()) {
                deps.wsHub.broadcastDelta(result.appliedRecords)
            }
            call.respond(
                HttpStatusCode.OK,
                LanSyncPushResponse(ok = true, accepted = result.accepted),
            )
        }

        get("/api/v2/sync/pull") {
            val since = call.request.queryParameters["since"]
            val response = deps.syncBridge.pullRecordsSince(since)
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.OK, response)
        }

        get("/api/v2/sync/e2ee-meta") {
            val meta = deps.syncBridge.getE2eeMeta()
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.OK, LanE2eeMetaResponse(meta = meta))
        }

        put("/api/v2/sync/e2ee-meta") {
            val rawBody = call.receiveText()
            if (rawBody.isBlank()) {
                call.respond(
                    HttpStatusCode.BadRequest,
                    LanErrorResponse("Corpo E2EE vazio."),
                )
                return@put
            }

            val wrapped = runCatching {
                AtollJson.decodeFromString(LanE2eeMetaPutRequest.serializer(), rawBody).meta
            }.getOrNull()

            val resolvedMeta = wrapped ?: AtollJson.decodeFromString(E2eeMeta.serializer(), rawBody)
            deps.syncBridge.saveE2eeMeta(resolvedMeta)
            call.respond(HttpStatusCode.OK, LanOkResponse(ok = true))
        }

        // --- PIN-protected File Transfer Hub routes ---

        get("/api/v2/files") {
            val files = withContext(Dispatchers.IO) {
                deps.fileStorage.listFiles()
            }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respond(HttpStatusCode.OK, files)
        }

        post("/api/v2/upload") {
            val rawName = call.request.headers[HEADER_FILE_NAME]
                ?: call.request.queryParameters["name"]
                ?: throw IllegalArgumentException("Cabeçalho x-file-name ausente.")

            // Fail fast before buffering or reading body if filename is invalid
            val sanitizedName = deps.fileStorage.sanitizeFileName(rawName)
            val inputStream = call.receiveChannel().toInputStream()

            val savedMeta = withContext(Dispatchers.IO) {
                inputStream.use { stream ->
                    deps.fileStorage.saveFile(sanitizedName, stream)
                }
            }

            deps.wsHub.broadcastFilesChanged()
            call.respond(HttpStatusCode.Created, savedMeta)
        }

        get("/api/v2/download") {
            val rawFile = call.request.queryParameters["file"]
                ?: throw IllegalArgumentException("Parâmetro de consulta 'file' ausente.")

            // Throws IllegalArgumentException (400 Bad Request) on path traversal attempts
            val safeName = deps.fileStorage.sanitizeFileName(rawFile)
            val file = withContext(Dispatchers.IO) {
                deps.fileStorage.resolveReadableFile(safeName)
            }

            if (file == null) {
                call.respond(
                    HttpStatusCode.NotFound,
                    LanErrorResponse("Arquivo não encontrado."),
                )
                return@get
            }

            val asciiFallback = safeName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val encodedUtf8 = URLEncoder.encode(safeName, StandardCharsets.UTF_8.name())
                .replace("+", "%20")

            call.response.header(
                HttpHeaders.ContentDisposition,
                "${ContentDisposition.Attachment}; filename=\"$asciiFallback\"; filename*=UTF-8''$encodedUtf8",
            )
            call.response.header("X-Content-Type-Options", "nosniff")
            call.respondFile(file)
        }

        delete("/api/v2/files") {
            val rawFile = call.request.queryParameters["file"]
                ?: throw IllegalArgumentException("Parâmetro de consulta 'file' ausente.")

            // Throws IllegalArgumentException (400 Bad Request) on path traversal attempts
            val safeName = deps.fileStorage.sanitizeFileName(rawFile)
            val deleted = withContext(Dispatchers.IO) {
                deps.fileStorage.deleteFile(safeName)
            }

            if (!deleted) {
                call.respond(
                    HttpStatusCode.NotFound,
                    LanErrorResponse("Arquivo não encontrado."),
                )
                return@delete
            }

            deps.wsHub.broadcastFilesChanged()
            call.respond(HttpStatusCode.OK, LanOkResponse(ok = true))
        }

        // --- Real-time WebSocket ---

        webSocket("/api/v2/ws") {
            val providedPin = call.request.queryParameters["pin"]
                ?: call.request.headers[HEADER_AUTH_PIN]
            if (!isPinAuthorized(deps.pinProvider(), providedPin)) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, INVALID_PIN_MESSAGE))
                return@webSocket
            }

            deps.wsHub.register(this)
            try {
                for (frame in incoming) {
                    if (frame is Frame.Close) {
                        break
                    }
                }
            } finally {
                deps.wsHub.unregister(this)
            }
        }
    }
}
