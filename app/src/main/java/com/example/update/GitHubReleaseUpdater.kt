package com.example.update

import com.example.core.AtollJson
import com.example.core.isRemoteVersionNewer
import com.example.core.parseSemVer
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()

    data class UpdateAvailable(
        val version: String,
        val tagName: String,
        val releaseNotes: String,
        val apkUrl: String,
        val apkSizeBytes: Long,
        val htmlUrl: String,
    ) : UpdateCheckResult()

    data class Error(val message: String) : UpdateCheckResult()
}

sealed class ApkDownloadProgress {
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val percent: Int,
    ) : ApkDownloadProgress()

    data class Completed(val file: File) : ApkDownloadProgress()

    data class Failed(val message: String) : ApkDownloadProgress()
}

@Serializable
private data class GitHubReleaseResponse(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
private data class GitHubReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

/**
 * Checks GitHub Releases for newer SemVer versions of Atoll and streams the APK
 * into cache using the project's existing Ktor Client stack.
 *
 * Accepts an optional [HttpClientEngine] for deterministic unit tests via `MockEngine`.
 */
class GitHubReleaseUpdater(
    engine: HttpClientEngine? = null,
) {
    private val client: HttpClient = if (engine != null) {
        HttpClient(engine) {
            followRedirects = true
            expectSuccess = false
        }
    } else {
        HttpClient(CIO) {
            followRedirects = true
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 120_000
                socketTimeoutMillis = 30_000
            }
        }
    }

    suspend fun checkForUpdate(
        repoSlug: String,
        currentVersion: String,
    ): UpdateCheckResult {
        val cleanedRepo = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        if (cleanedRepo.isEmpty() || cleanedRepo.contains(PLACEHOLDER_OWNER, ignoreCase = true)) {
            return UpdateCheckResult.Error(
                "Configure o repositório GitHub (ex.: usuario/atoll-android) antes de verificar atualizações.",
            )
        }
        if (!REPO_SLUG_REGEX.matches(cleanedRepo)) {
            return UpdateCheckResult.Error(
                "Formato de repositório inválido. Use usuario/repositorio.",
            )
        }

        val url = "https://api.github.com/repos/$cleanedRepo/releases/latest"
        return try {
            val response = client.get(url) {
                header(HttpHeaders.Accept, GITHUB_ACCEPT_HEADER)
                header(HttpHeaders.UserAgent, USER_AGENT)
            }

            when (response.status) {
                HttpStatusCode.NotFound -> return UpdateCheckResult.Error(
                    "Nenhuma release publicada encontrada em $cleanedRepo (HTTP 404).",
                )
                HttpStatusCode.Forbidden,
                HttpStatusCode.TooManyRequests,
                -> return UpdateCheckResult.Error(
                    "Limite de requisições da API do GitHub atingido (HTTP ${response.status.value}). Tente novamente mais tarde.",
                )
            }

            if (!response.status.isSuccess()) {
                return UpdateCheckResult.Error(
                    "Erro ao consultar GitHub Releases (HTTP ${response.status.value}).",
                )
            }

            val rawBody = response.bodyAsText()
            val release = AtollJson.decodeFromString(GitHubReleaseResponse.serializer(), rawBody)
            if (release.tagName.isBlank()) {
                return UpdateCheckResult.Error("Resposta da release sem tag_name válido.")
            }

            if (!isRemoteVersionNewer(currentVersion = currentVersion, remoteTag = release.tagName)) {
                return UpdateCheckResult.UpToDate
            }

            val apkAssets = release.assets.filter { asset ->
                asset.name.lowercase().endsWith(".apk") &&
                    asset.browserDownloadUrl.startsWith("https://", ignoreCase = true)
            }
            val selectedAsset = apkAssets.firstOrNull { asset ->
                asset.name.lowercase().endsWith("-release.apk")
            } ?: apkAssets.firstOrNull()
                ?: return UpdateCheckResult.Error(
                    "A release ${release.tagName} não possui um arquivo APK disponível para download.",
                )

            val parsedVersion = parseSemVer(release.tagName)?.toString()
                ?: release.tagName.removePrefix("v")

            UpdateCheckResult.UpdateAvailable(
                version = parsedVersion,
                tagName = release.tagName,
                releaseNotes = release.body.orEmpty().trim(),
                apkUrl = selectedAsset.browserDownloadUrl,
                apkSizeBytes = selectedAsset.size,
                htmlUrl = release.htmlUrl.orEmpty(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateCheckResult.Error(
                e.message?.takeIf { it.isNotBlank() } ?: "Falha de rede ao verificar atualizações.",
            )
        }
    }

    fun downloadApk(
        apkUrl: String,
        targetDir: File,
    ): Flow<ApkDownloadProgress> = flow {
        if (!apkUrl.startsWith("https://", ignoreCase = true)) {
            emit(ApkDownloadProgress.Failed("URL de download inválida: apenas HTTPS é permitido."))
            return@flow
        }

        if (!targetDir.exists() && !targetDir.mkdirs()) {
            emit(ApkDownloadProgress.Failed("Não foi possível preparar o diretório de cache de atualização."))
            return@flow
        }

        // Remove stale APK or partial downloads before streaming the new one
        targetDir.listFiles()?.forEach { existing ->
            if (existing.isFile && (existing.name.endsWith(".apk") || existing.name.endsWith(".apk.part"))) {
                existing.delete()
            }
        }

        val partFile = File(targetDir, "$APK_FILENAME.part")
        val finalFile = File(targetDir, APK_FILENAME)

        try {
            client.prepareGet(apkUrl) {
                header(HttpHeaders.UserAgent, USER_AGENT)
                header(HttpHeaders.Accept, "application/octet-stream")
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    emit(
                        ApkDownloadProgress.Failed(
                            "Falha ao baixar APK (HTTP ${response.status.value}).",
                        ),
                    )
                    return@execute
                }

                val totalBytes = response.contentLength() ?: -1L
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var downloaded = 0L
                var lastEmittedPercent = -1
                var lastEmittedBytes = 0L

                emit(
                    ApkDownloadProgress.Downloading(
                        downloadedBytes = 0L,
                        totalBytes = totalBytes,
                        percent = 0,
                    ),
                )

                FileOutputStream(partFile).use { output ->
                    while (true) {
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                            downloaded += read

                            val percent = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            val bytesDelta = downloaded - lastEmittedBytes
                            if (percent != lastEmittedPercent || bytesDelta >= EMIT_CHUNK_BYTES) {
                                lastEmittedPercent = percent
                                lastEmittedBytes = downloaded
                                emit(
                                    ApkDownloadProgress.Downloading(
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        percent = percent,
                                    ),
                                )
                            }
                        }
                    }
                    output.flush()
                }

                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                emit(
                    ApkDownloadProgress.Downloading(
                        downloadedBytes = downloaded,
                        totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                        percent = 100,
                    ),
                )
                emit(ApkDownloadProgress.Completed(finalFile))
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            emit(
                ApkDownloadProgress.Failed(
                    e.message?.takeIf { it.isNotBlank() } ?: "Erro durante o download do APK.",
                ),
            )
        }
    }.flowOn(Dispatchers.IO)

    fun close() {
        client.close()
    }

    companion object {
        const val USER_AGENT = "Atoll-Android"
        const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        const val PLACEHOLDER_OWNER = "SEU_USUARIO"
        const val APK_FILENAME = "atoll-update.apk"
        const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L

        private const val EMIT_CHUNK_BYTES = 64L * 1024L
        private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    }
}
