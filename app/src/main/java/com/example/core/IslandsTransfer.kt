package com.example.core

import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class IslandsExportV2(
    val format: String = IslandsTransfer.FORMAT_ATOLL_ISLANDS,
    val schemaVersion: Int = 2,
    val exportedAt: Long,
    val islands: List<Island>,
    val islandTabs: List<IslandTab>,
)

data class IslandsTransferImportResult(
    val sourceFormat: String,
    val islands: List<Island>,
    val islandTabs: List<IslandTab>,
    val skipped: Int,
)

/**
 * Pure Kotlin serializer/deserializer for standalone Atoll Islands JSON exports
 * (`format = "atoll-islands"`, `schemaVersion = 2`), with transparent import
 * compatibility for full `BackupExportV2` JSON files.
 *
 * Strictly zero `android.*` imports.
 */
object IslandsTransfer {
    const val FORMAT_ATOLL_ISLANDS = "atoll-islands"
    const val FORMAT_BACKUP_V2 = "atoll-backup-v2"

    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

    fun exportIslandsV2(
        islands: List<Island>,
        islandTabs: List<IslandTab>,
        exportedAt: Long,
        islandIdFilter: String? = null,
        includeDeleted: Boolean = false,
    ): IslandsExportV2 {
        val filteredIslands = islands
            .asSequence()
            .filter { includeDeleted || it.deletedAt == null }
            .filter { islandIdFilter == null || it.id == islandIdFilter }
            .sortedWith(compareBy<Island>({ it.sortOrder }, { it.createdAt }, { it.id }))
            .toList()

        val validIslandIds = filteredIslands.map { it.id }.toSet()

        val filteredTabs = islandTabs
            .asSequence()
            .filter { it.islandId in validIslandIds }
            .filter { includeDeleted || it.deletedAt == null }
            .sortedWith(
                compareBy<IslandTab>(
                    { it.islandId },
                    { it.sortOrder },
                    { it.createdAt },
                    { it.id },
                ),
            )
            .toList()

        return IslandsExportV2(
            format = FORMAT_ATOLL_ISLANDS,
            schemaVersion = 2,
            exportedAt = exportedAt,
            islands = filteredIslands,
            islandTabs = filteredTabs,
        )
    }

    fun encodeIslandsV2(export: IslandsExportV2): String =
        AtollJson.encodeToString(IslandsExportV2.serializer(), export)

    fun parseIslandsJson(
        jsonContent: String,
        rules: SmartRulesConfig,
        nowMs: Long,
    ): IslandsTransferImportResult {
        val trimmed = jsonContent.trim()
        require(trimmed.isNotEmpty()) { "O arquivo JSON está vazio." }

        val root: JsonObject = runCatching {
            AtollJson.parseToJsonElement(trimmed).jsonObject
        }.getOrElse {
            throw IllegalArgumentException("JSON inválido: esperado objeto na raiz.", it)
        }

        val format = root["format"]?.jsonPrimitive?.contentOrNull?.trim()
        val schemaVersion = root["schemaVersion"]?.jsonPrimitive?.intOrNull

        val (sourceFormat, rawIslands, rawTabs) = when {
            format == FORMAT_ATOLL_ISLANDS && (schemaVersion == null || schemaVersion == 2) -> {
                val decoded = AtollJson.decodeFromJsonElement(IslandsExportV2.serializer(), root)
                Triple(FORMAT_ATOLL_ISLANDS, decoded.islands, decoded.islandTabs)
            }
            schemaVersion == 2 && root.containsKey("islands") -> {
                val decoded = AtollJson.decodeFromJsonElement(BackupExportV2.serializer(), root)
                Triple(FORMAT_BACKUP_V2, decoded.islands, decoded.islandTabs)
            }
            else -> throw IllegalArgumentException(
                "Formato JSON de ilhas não suportado (format=$format, schemaVersion=$schemaVersion).",
            )
        }

        var skipped = 0
        val idRemap = LinkedHashMap<String, String>()
        val sanitizedIslands = mutableListOf<Island>()
        val validIslandIds = LinkedHashSet<String>()

        for (island in rawIslands) {
            val cleanedName = island.name.trim()
            if (cleanedName.isEmpty()) {
                skipped += 1
                continue
            }
            val safeCreatedAt = island.createdAt.takeIf { it >= 0L } ?: nowMs
            val safeUpdatedAt = island.updatedAt.takeIf { it >= 0L } ?: safeCreatedAt
            val normalizedId = if (isValidUuidV7(island.id)) {
                island.id
            } else {
                generateUuidV7(safeCreatedAt)
            }
            idRemap[island.id] = normalizedId
            validIslandIds += normalizedId
            sanitizedIslands += island.copy(
                id = normalizedId,
                name = cleanedName,
                icon = island.icon.trim().ifEmpty { "layers" },
                createdAt = safeCreatedAt,
                updatedAt = safeUpdatedAt,
            )
        }

        val sanitizedTabs = mutableListOf<IslandTab>()
        for (tab in rawTabs) {
            val mappedIslandId = idRemap[tab.islandId] ?: tab.islandId
            if (mappedIslandId !in validIslandIds) {
                skipped += 1
                continue
            }

            val normalizedUrl = runCatching {
                UrlNormalizer.normalizeUrl(tab.url, rules.trackingParams)
            }.getOrNull()
            if (normalizedUrl == null) {
                skipped += 1
                continue
            }

            val safeCreatedAt = tab.createdAt.takeIf { it >= 0L } ?: nowMs
            val safeUpdatedAt = tab.updatedAt.takeIf { it >= 0L } ?: safeCreatedAt
            val normalizedId = if (isValidUuidV7(tab.id)) {
                tab.id
            } else {
                generateUuidV7(safeCreatedAt)
            }
            val safeTitle = tab.title.trim().ifEmpty {
                UrlNormalizer.inferTitleFromUrl(normalizedUrl)
            }

            sanitizedTabs += tab.copy(
                id = normalizedId,
                islandId = mappedIslandId,
                url = normalizedUrl.url,
                canonicalUrl = normalizedUrl.canonicalUrl,
                title = safeTitle,
                domain = normalizedUrl.domain,
                faviconUrl = tab.faviconUrl?.trim()?.takeIf { it.isNotEmpty() },
                sourceDevice = tab.sourceDevice.trim().ifEmpty { "import" },
                createdAt = safeCreatedAt,
                updatedAt = safeUpdatedAt,
            )
        }

        return IslandsTransferImportResult(
            sourceFormat = sourceFormat,
            islands = sanitizedIslands,
            islandTabs = sanitizedTabs,
            skipped = skipped,
        )
    }

    fun slugifyIslandName(name: String): String {
        val decomposed = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "").lowercase()
        val slug = NON_ALNUM_REGEX.replace(ascii, "-").trim('-').take(48).trimEnd('-')
        return slug.ifEmpty { "ilha" }
    }
}
