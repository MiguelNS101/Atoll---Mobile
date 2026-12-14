package com.example.sync.adapters

import com.example.core.AtollJson
import com.example.core.E2eeMeta
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.sync.ConnectionTestResult
import com.example.sync.CryptoVault
import com.example.sync.PullResult
import com.example.sync.SyncAdapter
import com.example.sync.SyncDriverId
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * BYOB Firebase driver using Identity Toolkit REST + Firestore REST APIs (no heavy Firebase SDK).
 * Matches `ANDROID_HANDOFF.md` Section 6.3 (`users/{uid}/vault_records/{id}`).
 */
class FirebaseAdapter(
    engine: HttpClientEngine? = null,
) : SyncAdapter {

    override val driverId: SyncDriverId = SyncDriverId.FIREBASE

    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    } else {
        HttpClient(CIO) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    }

    private var projectId: String = ""
    private var apiKey: String = ""
    private var email: String = ""
    private var password: String = ""
    private var idToken: String = ""
    private var refreshToken: String = ""
    private var localId: String = ""

    @Serializable
    private data class SignInRequest(
        val email: String,
        val password: String,
        val returnSecureToken: Boolean = true,
    )

    @Serializable
    private data class SignInResponse(
        val idToken: String,
        val refreshToken: String,
        val localId: String,
    )

    @Serializable
    private data class RefreshTokenResponse(
        @SerialName("id_token") val idToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("user_id") val userId: String? = null,
    )

    override suspend fun configure(config: Map<String, String>) {
        val proj = config["projectId"].orEmpty().trim()
        val key = config["apiKey"].orEmpty().trim()
        require(proj.isNotEmpty()) { "projectId do Firebase é obrigatório." }
        require(key.isNotEmpty()) { "apiKey do Firebase é obrigatória." }

        projectId = proj
        apiKey = key
        email = config["email"].orEmpty().trim()
        password = config["password"].orEmpty()
        idToken = config["idToken"].orEmpty().trim()
        refreshToken = config["refreshToken"].orEmpty().trim()
        localId = config["localId"].orEmpty().trim()
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val startedAt = System.currentTimeMillis()
        return runCatching {
            val resp = executeAuthorized { token, uid ->
                val queryBody = buildRunQueryBody(sinceMs = 0L, limit = 1)
                client.post("${firestoreUserRoot(uid)}:runQuery") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(AtollJson.encodeToString(JsonObject.serializer(), queryBody))
                }
            }
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (resp.status.value in 200..299) {
                ConnectionTestResult(ok = true, latencyMs = latency, message = "Conectado ao Firebase (${latency}ms)")
            } else {
                ConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = "Firebase retornou HTTP ${resp.status.value}",
                )
            }
        }.getOrElse { err ->
            ConnectionTestResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
                message = err.message ?: "Falha na conexão com Firebase.",
            )
        }
    }

    override suspend fun pushDeltas(records: List<SyncRecord>) {
        if (records.isEmpty()) return
        for (chunk in records.chunked(MAX_COMMIT_SIZE)) {
            val resp = executeAuthorized { token, uid ->
                val commitBody = buildJsonObject {
                    put(
                        "writes",
                        buildJsonArray {
                            for (rec in chunk) {
                                add(
                                    buildJsonObject {
                                        put(
                                            "update",
                                            buildJsonObject {
                                                put("name", documentPath(uid, rec.id))
                                                put("fields", encodeRecordFields(rec))
                                            },
                                        )
                                        put(
                                            "updateMask",
                                            buildJsonObject {
                                                put(
                                                    "fieldPaths",
                                                    JsonArray(
                                                        listOf(
                                                            JsonPrimitive("id"),
                                                            JsonPrimitive("entityType"),
                                                            JsonPrimitive("updatedAt"),
                                                            JsonPrimitive("deletedAt"),
                                                            JsonPrimitive("encrypted"),
                                                            JsonPrimitive("payload"),
                                                        ),
                                                    ),
                                                )
                                            },
                                        )
                                    },
                                )
                            }
                        },
                    )
                }

                client.post("$firestoreBaseUrl/documents:commit") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(AtollJson.encodeToString(JsonObject.serializer(), commitBody))
                }
            }
            if (resp.status.value !in 200..299) {
                throw IllegalStateException("Firebase pushDeltas falhou (HTTP ${resp.status.value}).")
            }
        }
    }

    override suspend fun pullDeltas(sinceCursor: String?): PullResult {
        val sinceMs = sinceCursor?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val resp = executeAuthorized { token, uid ->
            val queryBody = buildRunQueryBody(sinceMs = sinceMs, limit = null)
            client.post("${firestoreUserRoot(uid)}:runQuery") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(AtollJson.encodeToString(JsonObject.serializer(), queryBody))
            }
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("Firebase pullDeltas falhou (HTTP ${resp.status.value}).")
        }

        val resultsArray = AtollJson.parseToJsonElement(resp.bodyAsText()).jsonArray
        val records = mutableListOf<SyncRecord>()
        for (entry in resultsArray) {
            val doc = entry.jsonObject["document"]?.jsonObject ?: continue
            val fields = doc["fields"]?.jsonObject ?: continue
            decodeRecordFields(fields)?.let { records += it }
        }

        val maxUpdatedAt = records.maxOfOrNull { it.updatedAt }
        val nextCursor = maxUpdatedAt?.toString() ?: sinceCursor
        return PullResult(
            records = records,
            nextCursor = nextCursor,
            hasMore = false,
        )
    }

    override suspend fun fetchE2eeMeta(): E2eeMeta? {
        val resp = executeAuthorized { token, uid ->
            client.get("${firestoreUserRoot(uid)}/vault_records/${CryptoVault.E2EE_META_RECORD_ID}") {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
        if (resp.status == HttpStatusCode.NotFound) {
            return null
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("Firebase fetchE2eeMeta falhou (HTTP ${resp.status.value}).")
        }
        val doc = AtollJson.parseToJsonElement(resp.bodyAsText()).jsonObject
        val fields = doc["fields"]?.jsonObject ?: return null
        val record = decodeRecordFields(fields) ?: return null
        return AtollJson.decodeFromString(E2eeMeta.serializer(), record.payload)
    }

    override suspend fun saveE2eeMeta(meta: E2eeMeta) {
        val record = SyncRecord(
            id = CryptoVault.E2EE_META_RECORD_ID,
            entityType = SyncRecordEntityType.E2EE_META,
            updatedAt = System.currentTimeMillis(),
            deletedAt = null,
            encrypted = false,
            payload = AtollJson.encodeToString(E2eeMeta.serializer(), meta),
        )
        pushDeltas(listOf(record))
    }

    override fun exportPairingConfig(): PairingPayload = PairingPayload(
        v = 2,
        driver = PairingDriver.FIREBASE,
        config = mapOf(
            "projectId" to projectId,
            "apiKey" to apiKey,
        ),
    )

    private val firestoreBaseUrl: String
        get() = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)"

    private fun firestoreUserRoot(uid: String): String =
        "$firestoreBaseUrl/documents/users/$uid"

    private fun documentPath(uid: String, recordId: String): String =
        "projects/$projectId/databases/(default)/documents/users/$uid/vault_records/$recordId"

    private fun buildRunQueryBody(sinceMs: Long, limit: Int?): JsonObject = buildJsonObject {
        put(
            "structuredQuery",
            buildJsonObject {
                put(
                    "from",
                    buildJsonArray {
                        add(buildJsonObject { put("collectionId", "vault_records") })
                    },
                )
                if (sinceMs > 0L) {
                    put(
                        "where",
                        buildJsonObject {
                            put(
                                "fieldFilter",
                                buildJsonObject {
                                    put("field", buildJsonObject { put("fieldPath", "updatedAt") })
                                    put("op", "GREATER_THAN_OR_EQUAL")
                                    put("value", buildJsonObject { put("integerValue", sinceMs.toString()) })
                                },
                            )
                        },
                    )
                }
                put(
                    "orderBy",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("field", buildJsonObject { put("fieldPath", "updatedAt") })
                                put("direction", "ASCENDING")
                            },
                        )
                    },
                )
                if (limit != null) {
                    put("limit", limit)
                }
            },
        )
    }

    private suspend fun executeAuthorized(
        block: suspend (token: String, uid: String) -> HttpResponse,
    ): HttpResponse {
        val (token, uid) = ensureSession(forceRefresh = false)
        val first = block(token, uid)
        if (first.status == HttpStatusCode.Unauthorized) {
            val (newToken, newUid) = ensureSession(forceRefresh = true)
            return block(newToken, newUid)
        }
        return first
    }

    private suspend fun ensureSession(forceRefresh: Boolean): Pair<String, String> {
        if (!forceRefresh && idToken.isNotBlank() && localId.isNotBlank()) {
            return idToken to localId
        }

        if (forceRefresh && refreshToken.isNotBlank()) {
            val encodedRefresh = URLEncoder.encode(refreshToken, StandardCharsets.UTF_8.name())
            val resp = client.post("https://securetoken.googleapis.com/v1/token?key=$apiKey") {
                contentType(ContentType.Application.FormUrlEncoded)
                setBody("grant_type=refresh_token&refresh_token=$encodedRefresh")
            }
            if (resp.status.value in 200..299) {
                val parsed = AtollJson.decodeFromString(RefreshTokenResponse.serializer(), resp.bodyAsText())
                idToken = parsed.idToken
                if (!parsed.refreshToken.isNullOrBlank()) {
                    refreshToken = parsed.refreshToken
                }
                if (!parsed.userId.isNullOrBlank()) {
                    localId = parsed.userId
                }
                return idToken to localId
            }
        }

        if (email.isNotBlank() && password.isNotBlank()) {
            val resp = client.post(
                "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$apiKey",
            ) {
                contentType(ContentType.Application.Json)
                setBody(
                    AtollJson.encodeToString(
                        SignInRequest.serializer(),
                        SignInRequest(email = email, password = password),
                    ),
                )
            }
            if (resp.status.value !in 200..299) {
                throw IllegalStateException("Falha na autenticação Firebase (HTTP ${resp.status.value}).")
            }
            val parsed = AtollJson.decodeFromString(SignInResponse.serializer(), resp.bodyAsText())
            idToken = parsed.idToken
            refreshToken = parsed.refreshToken
            localId = parsed.localId
            return idToken to localId
        }

        throw IllegalStateException("Configure e-mail/senha ou sessão do Firebase.")
    }

    companion object {
        private const val MAX_COMMIT_SIZE = 500

        internal fun encodeRecordFields(record: SyncRecord): JsonObject = buildJsonObject {
            put("id", buildJsonObject { put("stringValue", record.id) })
            put("entityType", buildJsonObject { put("stringValue", record.entityType.wireValue) })
            put("updatedAt", buildJsonObject { put("integerValue", record.updatedAt.toString()) })
            put(
                "deletedAt",
                if (record.deletedAt == null) {
                    buildJsonObject { put("nullValue", JsonNull) }
                } else {
                    buildJsonObject { put("integerValue", record.deletedAt.toString()) }
                },
            )
            put("encrypted", buildJsonObject { put("booleanValue", record.encrypted) })
            put("payload", buildJsonObject { put("stringValue", record.payload) })
        }

        internal fun decodeRecordFields(fields: JsonObject): SyncRecord? {
            val id = fields["id"]?.jsonObject?.get("stringValue")?.jsonPrimitive?.contentOrNull
                ?: return null
            val entityTypeRaw = fields["entityType"]?.jsonObject?.get("stringValue")?.jsonPrimitive?.contentOrNull
                ?: return null
            val entityType = SyncRecordEntityType.entries.firstOrNull { it.wireValue == entityTypeRaw }
                ?: return null
            val updatedAt = fields["updatedAt"]?.jsonObject?.get("integerValue")?.jsonPrimitive?.contentOrNull
                ?.toLongOrNull() ?: return null
            val deletedAtObj = fields["deletedAt"]?.jsonObject
            val deletedAt = deletedAtObj?.get("integerValue")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            val encrypted = fields["encrypted"]?.jsonObject?.get("booleanValue")?.jsonPrimitive?.booleanOrNull
                ?: false
            val payload = fields["payload"]?.jsonObject?.get("stringValue")?.jsonPrimitive?.contentOrNull
                ?: return null

            return SyncRecord(
                id = id,
                entityType = entityType,
                updatedAt = updatedAt,
                deletedAt = deletedAt,
                encrypted = encrypted,
                payload = payload,
            )
        }
    }
}
