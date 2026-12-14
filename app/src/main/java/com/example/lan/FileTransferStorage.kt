package com.example.lan

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
data class TransferFileMeta(
    val name: String,
    val size: Long,
    val modified: Long,
)

/**
 * Sandboxed local file hub storage (`filesDir/atoll_transfers`) with strict
 * anti-path-traversal validation and atomic `.tmp` write-and-rename semantics.
 */
class FileTransferStorage(
    private val rootDir: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, DIRECTORY_NAME))

    private fun ensureRootDir(): File {
        if (!rootDir.exists() && !rootDir.mkdirs()) {
            throw IOException("Não foi possível criar o diretório de transferência: ${rootDir.absolutePath}")
        }
        return rootDir
    }

    /**
     * Validates and normalizes an incoming filename from headers or query parameters.
     * Rejects path separators, traversal segments, control characters, reserved names,
     * empty strings, and overly long filenames.
     */
    fun sanitizeFileName(raw: String): String {
        val decoded = decodePercentSafe(raw).trim()
        if (decoded.isEmpty()) {
            throw IllegalArgumentException("Nome de arquivo vazio.")
        }
        if (decoded.length > MAX_FILENAME_LENGTH) {
            throw IllegalArgumentException("Nome de arquivo excede $MAX_FILENAME_LENGTH caracteres.")
        }
        if (decoded == "." || decoded == ".." || decoded.contains("..")) {
            throw IllegalArgumentException("Nome de arquivo inválido.")
        }
        if (decoded.contains('/') || decoded.contains('\\') || decoded.contains('\u0000')) {
            throw IllegalArgumentException("Separadores de diretório não são permitidos.")
        }
        if (decoded.startsWith(TEMP_FILE_PREFIX)) {
            throw IllegalArgumentException("Prefixo reservado não permitido.")
        }
        if (decoded.any { ch -> ch.code < 0x20 || ch.code == 0x7F }) {
            throw IllegalArgumentException("Caracteres de controle não são permitidos.")
        }

        val dir = ensureRootDir()
        val candidate = File(dir, decoded)
        verifyInsideRoot(dir, candidate)
        return decoded
    }

    /**
     * Streams bytes to a temporary file inside the sandbox directory and atomically
     * moves it to the target filename so concurrent readers never observe partial files.
     */
    fun saveFile(rawName: String, input: InputStream): TransferFileMeta {
        val safeName = sanitizeFileName(rawName)
        val dir = ensureRootDir()
        val target = File(dir, safeName)
        verifyInsideRoot(dir, target)

        val tempFile = File(dir, "$TEMP_FILE_PREFIX${UUID.randomUUID()}.tmp")
        verifyInsideRoot(dir, tempFile)

        try {
            FileOutputStream(tempFile).use { out ->
                val buffer = ByteArray(BUFFER_SIZE_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                }
                out.flush()
            }

            if (target.exists() && !target.delete()) {
                throw IOException("Não foi possível substituir arquivo existente: $safeName")
            }
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
                tempFile.delete()
            }

            return TransferFileMeta(
                name = target.name,
                size = target.length(),
                modified = target.lastModified(),
            )
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    /**
     * Lists all completed files in the sandbox directory ordered by `modified DESC, name ASC`.
     */
    fun listFiles(): List<TransferFileMeta> {
        val dir = ensureRootDir()
        val children = dir.listFiles() ?: return emptyList()
        return children
            .asSequence()
            .filter { file ->
                file.isFile &&
                    !file.name.startsWith(TEMP_FILE_PREFIX) &&
                    isInsideRoot(dir, file)
            }
            .map { file ->
                TransferFileMeta(
                    name = file.name,
                    size = file.length(),
                    modified = file.lastModified(),
                )
            }
            .sortedWith(
                compareByDescending<TransferFileMeta> { it.modified }
                    .thenBy { it.name.lowercase() },
            )
            .toList()
    }

    /**
     * Resolves an existing readable file inside the sandbox, returning `null` if missing
     * or if the requested name fails path-traversal validation.
     */
    fun resolveReadableFile(rawName: String): File? {
        val safeName = runCatching { sanitizeFileName(rawName) }.getOrNull() ?: return null
        val dir = ensureRootDir()
        val target = File(dir, safeName)
        if (!isInsideRoot(dir, target)) return null
        return if (target.exists() && target.isFile && target.canRead()) target else null
    }

    /**
     * Deletes a file inside the sandbox. Returns `false` if missing or invalid.
     */
    fun deleteFile(rawName: String): Boolean {
        val safeName = runCatching { sanitizeFileName(rawName) }.getOrNull() ?: return false
        val dir = ensureRootDir()
        val target = File(dir, safeName)
        if (!isInsideRoot(dir, target)) return false
        return if (target.exists() && target.isFile) target.delete() else false
    }

    private fun verifyInsideRoot(dir: File, target: File) {
        if (!isInsideRoot(dir, target)) {
            throw SecurityException("Tentativa de acesso fora do diretório de transferência.")
        }
    }

    private fun isInsideRoot(dir: File, target: File): Boolean {
        val rootCanonical = dir.canonicalPath
        val targetCanonical = target.canonicalPath
        val expectedPrefix = if (rootCanonical.endsWith(File.separator)) {
            rootCanonical
        } else {
            rootCanonical + File.separator
        }
        return targetCanonical.startsWith(expectedPrefix)
    }

    private fun decodePercentSafe(raw: String): String {
        if (!raw.contains('%')) return raw
        return runCatching {
            // Preserve literal '+' characters when decoding RFC 3986 percent-encoding
            URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrElse { raw }
    }

    companion object {
        const val DIRECTORY_NAME = "atoll_transfers"
        private const val TEMP_FILE_PREFIX = ".atoll_tmp_"
        private const val MAX_FILENAME_LENGTH = 180
        private const val BUFFER_SIZE_BYTES = 16 * 1024
    }
}
