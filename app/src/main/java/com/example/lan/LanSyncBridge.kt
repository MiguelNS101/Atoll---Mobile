package com.example.lan

import androidx.room.withTransaction
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.E2eeMeta
import com.example.core.Island
import com.example.core.IslandTab
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.LocalSettingsRepository
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/**
 * Thrown when encrypted sync records are pushed while no unlocked decryption
 * handler is available on this device (mapped to HTTP 423 Locked).
 */
class VaultLockedException(message: String) : IllegalStateException(message)

@Serializable
data class LanPullResponse(
    val records: List<SyncRecord>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
)

data class LanPushApplyResult(
    val accepted: Int,
    val appliedRecords: List<SyncRecord>,
)

/**
 * Decoupled bridge between the LAN v2 HTTP/WebSocket layer and local Room + DataStore.
 *
 * Critical anti-loop invariant: incoming pushed records are written directly to Room DAOs
 * inside `database.withTransaction` and NEVER to `sync_outbox`.
 */
class LanSyncBridge(
    private val database: AtollDatabase,
    private val localSettings: LocalSettingsRepository,
    private val encryptedRecordHandler: (suspend (SyncRecord) -> String?)? = null,
) {
    private val islandDao = database.islandDao()
    private val bookmarkDao = database.bookmarkDao()

    suspend fun pullRecordsSince(sinceCursor: String?): LanPullResponse {
        val sinceMs = sinceCursor?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

        val islandRecords = islandDao.getAllIslands()
            .asSequence()
            .filter { it.updatedAt > sinceMs }
            .map { entity ->
                val domain = entity.toDomain()
                SyncRecord(
                    id = domain.id,
                    entityType = SyncRecordEntityType.ISLAND,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    encrypted = false,
                    payload = AtollJson.encodeToString(Island.serializer(), domain),
                )
            }
            .toList()

        val tabRecords = islandDao.getAllTabs()
            .asSequence()
            .filter { it.updatedAt > sinceMs }
            .map { entity ->
                val domain = entity.toDomain()
                SyncRecord(
                    id = domain.id,
                    entityType = SyncRecordEntityType.ISLAND_TAB,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    encrypted = false,
                    payload = AtollJson.encodeToString(IslandTab.serializer(), domain),
                )
            }
            .toList()

        val bookmarkRecords = bookmarkDao.getAll()
            .asSequence()
            .filter { it.updatedAt > sinceMs }
            .map { entity ->
                val domain = entity.toDomain()
                SyncRecord(
                    id = domain.id,
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    encrypted = false,
                    payload = AtollJson.encodeToString(Bookmark.serializer(), domain),
                )
            }
            .toList()

        // Order parents before children while preserving chronological cursor progression
        val allRecords = (islandRecords + tabRecords + bookmarkRecords).sortedWith(
            compareBy<SyncRecord> { entityOrder(it.entityType) }
                .thenBy { it.updatedAt }
                .thenBy { it.id },
        )

        val maxUpdatedAt = allRecords.maxOfOrNull { it.updatedAt }
        val nextCursor = when {
            maxUpdatedAt != null -> maxUpdatedAt.toString()
            sinceMs > 0L -> sinceMs.toString()
            else -> null
        }

        return LanPullResponse(
            records = allRecords,
            nextCursor = nextCursor,
            hasMore = false,
        )
    }

    /**
     * Applies incoming records using LWW (Last-Write-Wins) + soft-delete Tombstone rules
     * in strict referential order (`island` -> `island_tab` -> `bookmark`).
     * Never writes to `sync_outbox` (anti-loop).
     */
    suspend fun applyPushedRecords(records: List<SyncRecord>): LanPushApplyResult {
        if (records.isEmpty()) {
            return LanPushApplyResult(accepted = 0, appliedRecords = emptyList())
        }

        val e2eeRecords = mutableListOf<SyncRecord>()
        val entityRecords = mutableListOf<SyncRecord>()

        for (record in records) {
            if (record.entityType == SyncRecordEntityType.E2EE_META || record.id == E2EE_META_RECORD_ID) {
                e2eeRecords += record
            } else {
                entityRecords += record
            }
        }

        val applied = mutableListOf<SyncRecord>()

        // 1. Persist E2EE metadata records outside Room tables
        for (metaRecord in e2eeRecords) {
            if (metaRecord.payload.isNotBlank()) {
                saveE2eeMeta(metaRecord.payload)
                applied += metaRecord
            }
        }

        // 2. Decrypt or fail fast with 423 Locked before mutating Room
        val resolvedPayloads = LinkedHashMap<SyncRecord, String>(entityRecords.size)
        for (record in entityRecords) {
            val plainPayload = if (record.encrypted) {
                val handler = encryptedRecordHandler
                    ?: throw VaultLockedException(
                        "Registros criptografados recebidos enquanto o cofre E2EE está bloqueado.",
                    )
                handler(record) ?: throw VaultLockedException(
                    "Não foi possível descriptografar o registro ${record.id}; cofre bloqueado.",
                )
            } else {
                record.payload
            }
            resolvedPayloads[record] = plainPayload
        }

        // 3. Apply entities atomically in referential order without touching sync_outbox
        val ordered = entityRecords.sortedWith(
            compareBy<SyncRecord> { entityOrder(it.entityType) }
                .thenBy { it.updatedAt },
        )

        database.withTransaction {
            for (record in ordered) {
                val plainPayload = resolvedPayloads[record].orEmpty()
                val didApply = when (record.entityType) {
                    SyncRecordEntityType.ISLAND -> applyIslandRecord(record, plainPayload)
                    SyncRecordEntityType.ISLAND_TAB -> applyIslandTabRecord(record, plainPayload)
                    SyncRecordEntityType.BOOKMARK -> applyBookmarkRecord(record, plainPayload)
                    SyncRecordEntityType.E2EE_META -> false
                }
                if (didApply) {
                    applied += record
                }
            }
        }

        return LanPushApplyResult(
            accepted = applied.size,
            appliedRecords = applied,
        )
    }

    suspend fun getE2eeMeta(): E2eeMeta? {
        val raw = localSettings.lanE2eeMetaJson.first() ?: return null
        return runCatching {
            AtollJson.decodeFromString(E2eeMeta.serializer(), raw)
        }.getOrNull()
    }

    suspend fun saveE2eeMeta(metaJson: String) {
        val trimmed = metaJson.trim()
        if (trimmed.isEmpty()) {
            localSettings.setLanE2eeMetaJson(null)
            return
        }
        // Validate canonical E2eeMeta structure before saving
        val parsed = AtollJson.decodeFromString(E2eeMeta.serializer(), trimmed)
        val canonical = AtollJson.encodeToString(E2eeMeta.serializer(), parsed)
        localSettings.setLanE2eeMetaJson(canonical)
    }

    suspend fun saveE2eeMeta(meta: E2eeMeta) {
        val canonical = AtollJson.encodeToString(E2eeMeta.serializer(), meta)
        localSettings.setLanE2eeMetaJson(canonical)
    }

    private suspend fun applyIslandRecord(record: SyncRecord, payloadJson: String): Boolean {
        val existing = islandDao.getIslandById(record.id)
        if (existing != null && existing.updatedAt >= record.updatedAt) {
            return false
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(Island.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            val normalized = decoded.copy(
                id = record.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )
            islandDao.upsertIsland(normalized.toEntity())
            return true
        }

        if (existing != null && record.deletedAt != null) {
            islandDao.upsertIsland(
                existing.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return true
        }

        return false
    }

    private suspend fun applyIslandTabRecord(record: SyncRecord, payloadJson: String): Boolean {
        val existing = islandDao.getTabById(record.id)
        if (existing != null && existing.updatedAt >= record.updatedAt) {
            return false
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(IslandTab.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            // Protect FK constraint: parent island must exist locally
            val parentIsland = islandDao.getIslandById(decoded.islandId) ?: return false
            val normalized = decoded.copy(
                id = record.id,
                islandId = parentIsland.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )
            islandDao.upsertTab(normalized.toEntity())
            return true
        }

        if (existing != null && record.deletedAt != null) {
            islandDao.upsertTab(
                existing.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return true
        }

        return false
    }

    private suspend fun applyBookmarkRecord(record: SyncRecord, payloadJson: String): Boolean {
        val existing = bookmarkDao.getById(record.id)
        if (existing != null && existing.updatedAt >= record.updatedAt) {
            return false
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(Bookmark.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            val normalized = decoded.copy(
                id = record.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )
            bookmarkDao.upsert(normalized.toEntity())
            return true
        }

        if (existing != null && record.deletedAt != null) {
            bookmarkDao.upsert(
                existing.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return true
        }

        return false
    }

    private fun entityOrder(entityType: SyncRecordEntityType): Int = when (entityType) {
        SyncRecordEntityType.ISLAND -> 0
        SyncRecordEntityType.ISLAND_TAB -> 1
        SyncRecordEntityType.BOOKMARK -> 2
        SyncRecordEntityType.E2EE_META -> 3
    }

    companion object {
        const val E2EE_META_RECORD_ID = "_e2ee_meta"
    }
}
