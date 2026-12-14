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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * BYOB Supabase sync driver using pure PostgREST + GoTrue REST APIs via Ktor Client.
 * Matches `ANDROID_HANDOFF.md` Section 6.2 (`public.vault_records`, `server_seq` cursor, snake_case).
 */
class SupabaseAdapter(
    engine: HttpClientEngine? = null,
) : SyncAdapter {

    override val driverId: SyncDriverId = SyncDriverId.SUPABASE

    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    } else {
        HttpClient(CIO) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    }

    private var baseUrl: String = ""
    private var anonKey: String = ""
    private var email: String = ""
    private var password: String = ""
    private var accessToken: String = ""
    private var refreshToken: String = ""

    @Serializable
    private data class GoTruePasswordRequest(
        val email: String,
        val password: String,
    )

    @Serializable
    private data class GoTrueRefreshRequest(
        @SerialName("refresh_token") val refreshToken: String,
    )

    @Serializable
    private data class GoTrueTokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
    )

    @Serializable
    private data class SupabasePushRow(
        val id: String,
        @SerialName("entity_type") val entityType: String,
        @SerialName("updated_at") val updatedAt: Long,
        @SerialName("deleted_at") val deletedAt: Long? = null,
        val encrypted: Boolean,
        val payload: String,
    )

    @Serializable
    private data class SupabasePullRow(
        val id: String,
        @SerialName("entity_type") val entityType: String,
        @SerialName("updated_at") val updatedAt: Long,
        @SerialName("deleted_at") val deletedAt: Long? = null,
        val encrypted: Boolean = false,
        val payload: String,
        @SerialName("server_seq") val serverSeq: Long? = null,
    )

    override suspend fun configure(config: Map<String, String>) {
        val rawUrl = config["url"].orEmpty().trim().trimEnd('/')
        require(rawUrl.startsWith("https://") || rawUrl.startsWith("http://")) {
            "URL do Supabase inválida: informe um endereço http(s)://."
        }
        val key = config["anonKey"].orEmpty().trim()
        require(key.isNotEmpty()) { "Chave pública anonKey do Supabase é obrigatória." }

        baseUrl = rawUrl
        anonKey = key
        email = config["email"].orEmpty().trim()
        password = config["password"].orEmpty()
        accessToken = config["accessToken"].orEmpty().trim()
        refreshToken = config["refreshToken"].orEmpty().trim()
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val startedAt = System.currentTimeMillis()
        return runCatching {
            val resp = executeAuthorized { token ->
                client.get("$baseUrl/rest/v1/vault_records?select=id&limit=1") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                }
            }
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (resp.status.value in 200..299) {
                ConnectionTestResult(ok = true, latencyMs = latency, message = "Conectado ao Supabase (${latency}ms)")
            } else {
                ConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = "Supabase retornou HTTP ${resp.status.value}",
                )
            }
        }.getOrElse { err ->
            ConnectionTestResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
                message = err.message ?: "Falha na conexão com Supabase.",
            )
        }
    }

    override suspend fun pushDeltas(records: List<SyncRecord>) {
        if (records.isEmpty()) return
        for (chunk in records.chunked(MAX_BATCH_SIZE)) {
            val rows = chunk.map { rec ->
                SupabasePushRow(
                    id = rec.id,
                    entityType = rec.entityType.wireValue,
                    updatedAt = rec.updatedAt,
                    deletedAt = rec.deletedAt,
                    encrypted = rec.encrypted,
                    payload = rec.payload,
                )
            }
            val bodyJson = AtollJson.encodeToString(ListSerializer(SupabasePushRow.serializer()), rows)
            val resp = executeAuthorized { token ->
                client.post("$baseUrl/rest/v1/vault_records?on_conflict=user_id,id") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header("Prefer", "resolution=merge-duplicates,return=minimal")
                    contentType(ContentType.Application.Json)
                    setBody(bodyJson)
                }
            }
            if (resp.status.value !in 200..299) {
                throw IllegalStateException("Supabase pushDeltas falhou (HTTP ${resp.status.value}).")
            }
        }
    }

    override suspend fun pullDeltas(sinceCursor: String?): PullResult {
        val sinceSeq = sinceCursor?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val url = "$baseUrl/rest/v1/vault_records" +
            "?select=id,entity_type,updated_at,deleted_at,encrypted,payload,server_seq" +
            "&server_seq=gt.$sinceSeq&order=server_seq.asc&limit=$PULL_LIMIT"

        val resp = executeAuthorized { token ->
            client.get(url) {
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer $token")
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            }
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("Supabase pullDeltas falhou (HTTP ${resp.status.value}).")
        }

        val rows = AtollJson.decodeFromString(
            ListSerializer(SupabasePullRow.serializer()),
            resp.bodyAsText(),
        )
        val records = rows.mapNotNull { row ->
            val type = SyncRecordEntityType.entries.firstOrNull { it.wireValue == row.entityType }
                ?: return@mapNotNull null
            SyncRecord(
                id = row.id,
                entityType = type,
                updatedAt = row.updatedAt,
                deletedAt = row.deletedAt,
                encrypted = row.encrypted,
                payload = row.payload,
            )
        }
        val maxSeq = rows.mapNotNull { it.serverSeq }.maxOrNull()
        val nextCursor = maxSeq?.toString() ?: sinceCursor
        return PullResult(
            records = records,
            nextCursor = nextCursor,
            hasMore = rows.size >= PULL_LIMIT,
        )
    }

    override suspend fun fetchE2eeMeta(): E2eeMeta? {
        val url = "$baseUrl/rest/v1/vault_records" +
            "?id=eq.${CryptoVault.E2EE_META_RECORD_ID}" +
            "&entity_type=eq.e2ee_meta&select=id,entity_type,updated_at,deleted_at,encrypted,payload&limit=1"
        val resp = executeAuthorized { token ->
            client.get(url) {
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer $token")
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            }
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("Supabase fetchE2eeMeta falhou (HTTP ${resp.status.value}).")
        }
        val rows = AtollJson.decodeFromString(
            ListSerializer(SupabasePullRow.serializer()),
            resp.bodyAsText(),
        )
        val payload = rows.firstOrNull()?.payload ?: return null
        return AtollJson.decodeFromString(E2eeMeta.serializer(), payload)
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
        driver = PairingDriver.SUPABASE,
        config = mapOf(
            "url" to baseUrl,
            "anonKey" to anonKey,
        ),
    )

    private suspend fun executeAuthorized(block: suspend (token: String) -> HttpResponse): HttpResponse {
        val token = ensureToken(forceRefresh = false)
        val first = block(token)
        if (first.status == HttpStatusCode.Unauthorized) {
            val refreshed = ensureToken(forceRefresh = true)
            return block(refreshed)
        }
        return first
    }

    private suspend fun ensureToken(forceRefresh: Boolean): String {
        if (!forceRefresh && accessToken.isNotBlank()) {
            return accessToken
        }

        if (forceRefresh && refreshToken.isNotBlank()) {
            val resp = client.post("$baseUrl/auth/v1/token?grant_type=refresh_token") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody(AtollJson.encodeToString(GoTrueRefreshRequest.serializer(), GoTrueRefreshRequest(refreshToken)))
            }
            if (resp.status.value in 200..299) {
                val parsed = AtollJson.decodeFromString(GoTrueTokenResponse.serializer(), resp.bodyAsText())
                accessToken = parsed.accessToken
                if (!parsed.refreshToken.isNullOrBlank()) {
                    refreshToken = parsed.refreshToken
                }
                return accessToken
            }
        }

        if (email.isNotBlank() && password.isNotBlank()) {
            val resp = client.post("$baseUrl/auth/v1/token?grant_type=password") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody(
                    AtollJson.encodeToString(
                        GoTruePasswordRequest.serializer(),
                        GoTruePasswordRequest(email = email, password = password),
                    ),
                )
            }
            if (resp.status.value !in 200..299) {
                throw IllegalStateException("Falha na autenticação Supabase (HTTP ${resp.status.value}).")
            }
            val parsed = AtollJson.decodeFromString(GoTrueTokenResponse.serializer(), resp.bodyAsText())
            accessToken = parsed.accessToken
            refreshToken = parsed.refreshToken.orEmpty()
            return accessToken
        }

        throw IllegalStateException("Configure e-mail/senha ou token de acesso do Supabase.")
    }

    companion object {
        private const val MAX_BATCH_SIZE = 500
        private const val PULL_LIMIT = 500
    }
}
