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
import com.example.sync.SyncEngine
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * BYOB GitHub Gist sync driver with ETag/304 caching, truncated raw_url fallback,
 * deterministic LWW snapshot merging, and private Gist bootstrap helper.
 */
class GistAdapter(
    engine: HttpClientEngine? = null,
) : SyncAdapter {

    override val driverId: SyncDriverId = SyncDriverId.GIST

    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    } else {
        HttpClient(CIO) {
            install(ContentNegotiation) { json(AtollJson) }
        }
    }

    private var token: String = ""
    private var gistId: String = ""
    private var filename: String = DEFAULT_FILENAME

    @Serializable
    internal data class GistVaultSnapshot(
        val schemaVersion: Int = 2,
        val updatedAt: Long = 0L,
        val records: List<SyncRecord> = emptyList(),
    )

    @Serializable
    private data class GistFileEntry(
        val content: String? = null,
        val truncated: Boolean = false,
        @SerialName("raw_url") val rawUrl: String? = null,
    )

    @Serializable
    private data class GistResponse(
        val id: String = "",
        val files: Map<String, GistFileEntry> = emptyMap(),
    )

    @Serializable
    private data class GistFileWrite(
        val content: String,
    )

    @Serializable
    private data class GistPatchRequest(
        val files: Map<String, GistFileWrite>,
    )

    @Serializable
    private data class GistCreateRequest(
        val description: String,
        val public: Boolean = false,
        val files: Map<String, GistFileWrite>,
    )

    override suspend fun configure(config: Map<String, String>) {
        token = config["token"].orEmpty().trim()
        gistId = config["gistId"].orEmpty().trim()
        filename = config["filename"].orEmpty().trim().ifEmpty { DEFAULT_FILENAME }

        require(token.isNotEmpty()) { "Token GitHub (scope gist) é obrigatório." }
        require(gistId.isNotEmpty()) { "ID do Gist é obrigatório." }
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val startedAt = System.currentTimeMillis()
        return runCatching {
            val resp = client.get("$GITHUB_API_BASE/gists/$gistId") {
                applyGithubHeaders()
            }
            val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            if (resp.status.value in 200..299) {
                ConnectionTestResult(ok = true, latencyMs = latency, message = "Conectado ao GitHub Gist (${latency}ms)")
            } else {
                ConnectionTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = "GitHub Gist retornou HTTP ${resp.status.value}",
                )
            }
        }.getOrElse { err ->
            ConnectionTestResult(
                ok = false,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
                message = err.message ?: "Falha na conexão com GitHub Gist.",
            )
        }
    }

    override suspend fun pullDeltas(sinceCursor: String?): PullResult {
        val resp = client.get("$GITHUB_API_BASE/gists/$gistId") {
            applyGithubHeaders()
            if (!sinceCursor.isNullOrBlank()) {
                header(HttpHeaders.IfNoneMatch, sinceCursor)
            }
        }

        if (resp.status == HttpStatusCode.NotModified) {
            return PullResult(
                records = emptyList(),
                nextCursor = sinceCursor,
                hasMore = false,
            )
        }

        if (resp.status.value !in 200..299) {
            throw IllegalStateException("GitHub Gist pullDeltas falhou (HTTP ${resp.status.value}).")
        }

        val etag = resp.headers[HttpHeaders.ETag]?.trim()?.takeIf { it.isNotEmpty() }
        val gist = AtollJson.decodeFromString(GistResponse.serializer(), resp.bodyAsText())
        val snapshot = readSnapshotFromGist(gist)

        return PullResult(
            records = snapshot.records,
            nextCursor = etag ?: sinceCursor,
            hasMore = false,
        )
    }

    override suspend fun pushDeltas(records: List<SyncRecord>) {
        if (records.isEmpty()) return

        // Always GET latest remote snapshot before PATCH to perform deterministic LWW merge
        val existingResp = client.get("$GITHUB_API_BASE/gists/$gistId") {
            applyGithubHeaders()
        }
        if (existingResp.status.value !in 200..299) {
            throw IllegalStateException("GitHub Gist leitura pré-push falhou (HTTP ${existingResp.status.value}).")
        }

        val gist = AtollJson.decodeFromString(GistResponse.serializer(), existingResp.bodyAsText())
        val remoteSnapshot = readSnapshotFromGist(gist)

        val mergedMap = LinkedHashMap<String, SyncRecord>()
        for (existing in remoteSnapshot.records) {
            mergedMap[existing.id] = existing
        }
        for (incoming in records) {
            val current = mergedMap[incoming.id]
            if (current == null || SyncEngine.shouldApplyRemote(
                    current.updatedAt,
                    current.deletedAt,
                    incoming.updatedAt,
                    incoming.deletedAt,
                )
            ) {
                mergedMap[incoming.id] = incoming
            }
        }

        val sortedRecords = mergedMap.values.sortedWith(
            compareBy<SyncRecord> { it.id }
                .thenBy { it.entityType.wireValue },
        )

        val nextSnapshot = GistVaultSnapshot(
            schemaVersion = 2,
            updatedAt = System.currentTimeMillis(),
            records = sortedRecords,
        )
        val snapshotJson = AtollJson.encodeToString(GistVaultSnapshot.serializer(), nextSnapshot)
        val patchBody = AtollJson.encodeToString(
            GistPatchRequest.serializer(),
            GistPatchRequest(files = mapOf(filename to GistFileWrite(content = snapshotJson))),
        )

        val patchResp = client.patch("$GITHUB_API_BASE/gists/$gistId") {
            applyGithubHeaders()
            contentType(ContentType.Application.Json)
            setBody(patchBody)
        }
        if (patchResp.status.value !in 200..299) {
            throw IllegalStateException("GitHub Gist pushDeltas falhou (HTTP ${patchResp.status.value}).")
        }
    }

    override suspend fun fetchE2eeMeta(): E2eeMeta? {
        val pulled = pullDeltas(sinceCursor = null)
        val metaRecord = pulled.records.firstOrNull {
            it.id == CryptoVault.E2EE_META_RECORD_ID || it.entityType == SyncRecordEntityType.E2EE_META
        } ?: return null
        return AtollJson.decodeFromString(E2eeMeta.serializer(), metaRecord.payload)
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

    /**
     * Creates a new private (`public = false`) GitHub Gist initialized with an empty Atoll v2 snapshot.
     * Returns the newly created Gist ID.
     */
    suspend fun createVaultGist(
        githubToken: String = token,
        targetFilename: String = filename.ifBlank { DEFAULT_FILENAME },
    ): String {
        val cleanToken = githubToken.trim()
        require(cleanToken.isNotEmpty()) { "Informe seu GitHub Personal Access Token (escopo gist)." }

        val initialSnapshot = GistVaultSnapshot(
            schemaVersion = 2,
            updatedAt = System.currentTimeMillis(),
            records = emptyList(),
        )
        val content = AtollJson.encodeToString(GistVaultSnapshot.serializer(), initialSnapshot)
        val requestBody = AtollJson.encodeToString(
            GistCreateRequest.serializer(),
            GistCreateRequest(
                description = "Atoll Vault Sync v2 (Privado)",
                public = false,
                files = mapOf(targetFilename to GistFileWrite(content = content)),
            ),
        )

        val resp = client.post("$GITHUB_API_BASE/gists") {
            header(HttpHeaders.Authorization, "Bearer $cleanToken")
            header(HttpHeaders.Accept, GITHUB_ACCEPT)
            header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION)
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }
        if (resp.status.value !in 200..299) {
            throw IllegalStateException("Falha ao criar Gist privado (HTTP ${resp.status.value}).")
        }
        val created = AtollJson.decodeFromString(GistResponse.serializer(), resp.bodyAsText())
        require(created.id.isNotBlank()) { "GitHub não retornou o ID do novo Gist." }
        return created.id
    }

    override fun exportPairingConfig(): PairingPayload = PairingPayload(
        v = 2,
        driver = PairingDriver.GIST,
        config = mapOf(
            "gistId" to gistId,
            "filename" to filename,
        ),
    )

    private suspend fun readSnapshotFromGist(gist: GistResponse): GistVaultSnapshot {
        val entry = gist.files[filename] ?: return GistVaultSnapshot()
        val rawContent = if (entry.truncated && !entry.rawUrl.isNullOrBlank()) {
            val rawResp = client.get(entry.rawUrl) {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
            if (rawResp.status.value !in 200..299) {
                throw IllegalStateException("Falha ao baixar conteúdo completo do Gist (HTTP ${rawResp.status.value}).")
            }
            rawResp.bodyAsText()
        } else {
            entry.content.orEmpty()
        }

        if (rawContent.isBlank()) return GistVaultSnapshot()
        return runCatching {
            AtollJson.decodeFromString(GistVaultSnapshot.serializer(), rawContent)
        }.getOrElse { GistVaultSnapshot() }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyGithubHeaders() {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(HttpHeaders.Accept, GITHUB_ACCEPT)
        header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION)
    }

    companion object {
        const val DEFAULT_FILENAME = "atoll-vault.v2.json"
        private const val GITHUB_API_BASE = "https://api.github.com"
        private const val GITHUB_ACCEPT = "application/vnd.github+json"
        private const val GITHUB_API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val GITHUB_API_VERSION = "2022-11-28"
    }
}
