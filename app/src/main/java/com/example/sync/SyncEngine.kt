package com.example.sync

import androidx.room.withTransaction
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.CryptoEnvelope
import com.example.core.E2eeMeta
import com.example.core.Island
import com.example.core.IslandTab
import com.example.core.SyncEntityType
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.data.local.AtollDatabase
import com.example.data.local.SyncOutboxEntity
import com.example.data.local.SyncStateEntity
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import javax.crypto.SecretKey
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Core bidirectional synchronization engine implementing:
 * - Outbox batching with race-safe `deleteIfNotNewer` cleanup
 * - Optional AES-256-GCM payload encryption/decryption (always executed outside DB transactions)
 * - Deterministic LWW + Tombstone merge in strict referential order (`island` -> `island_tab` -> `bookmark`)
 * - Strict anti-loop guarantee: `applyRemoteRecords` NEVER writes to `sync_outbox`.
 */
class SyncEngine(
    private val database: AtollDatabase,
    private val adapter: SyncAdapter,
    private val secretKeyProvider: () -> SecretKey? = { null },
    private val requireEncryptionProvider: () -> Boolean = { false },
    private val onE2eeMetaRecord: (suspend (E2eeMeta) -> Unit)? = null,
    private val batchSize: Int = DEFAULT_BATCH_SIZE,
) {
    private val islandDao = database.islandDao()
    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()
    private val syncStateDao = database.syncStateDao()

    private val syncMutex = Mutex()

    suspend fun syncOnce(nowMs: Long = System.currentTimeMillis()): SyncRunReport =
        syncMutex.withLock {
            val pushed = pushPendingInternal(nowMs)
            val pullReport = pullChangesInternal(nowMs)
            SyncRunReport(
                pushedCount = pushed,
                pulledCount = pullReport.pulledCount,
                appliedCount = pullReport.applyReport.appliedCount,
                skippedOlderCount = pullReport.applyReport.skippedOlderCount,
                completedAtMs = nowMs,
            )
        }

    suspend fun pushPending(nowMs: Long = System.currentTimeMillis()): Int =
        syncMutex.withLock {
            pushPendingInternal(nowMs)
        }

    suspend fun pullChanges(nowMs: Long = System.currentTimeMillis()): ApplyRemoteReport =
        syncMutex.withLock {
            pullChangesInternal(nowMs).applyReport
        }

    /**
     * Applies remote records in strict referential order (`island` -> `island_tab` -> `bookmark`),
     * decrypting outside the Room transaction and NEVER writing to `sync_outbox` (anti-loop).
     */
    suspend fun applyRemoteRecords(records: List<SyncRecord>): ApplyRemoteReport {
        if (records.isEmpty()) return ApplyRemoteReport()

        val e2eeRecords = mutableListOf<SyncRecord>()
        val entityRecords = mutableListOf<SyncRecord>()

        for (record in records) {
            if (record.entityType == SyncRecordEntityType.E2EE_META ||
                record.id == CryptoVault.E2EE_META_RECORD_ID
            ) {
                e2eeRecords += record
            } else {
                entityRecords += record
            }
        }

        // 1. Intercept e2ee_meta records before DB transaction
        var e2eeHandled = 0
        for (metaRec in e2eeRecords) {
            val parsedMeta = runCatching {
                AtollJson.decodeFromString(E2eeMeta.serializer(), metaRec.payload)
            }.getOrNull()
            if (parsedMeta != null) {
                onE2eeMetaRecord?.invoke(parsedMeta)
                e2eeHandled++
            }
        }

        // 2. Decrypt ALL encrypted payloads outside the Room transaction
        val key = secretKeyProvider()
        val plaintextByRecord = LinkedHashMap<SyncRecord, String>(entityRecords.size)
        for (record in entityRecords) {
            val plain = if (record.encrypted) {
                if (key == null) {
                    throw E2eeKeyRequiredException()
                }
                val envelope = AtollJson.decodeFromString(
                    CryptoEnvelope.serializer(),
                    record.payload,
                )
                CryptoVault.decryptJsonPayload(envelope, key)
            } else {
                record.payload
            }
            plaintextByRecord[record] = plain
        }

        // 3. Apply atomically in referential order without touching sync_outbox
        val ordered = entityRecords.sortedWith(
            compareBy<SyncRecord> { referentialOrder(it.entityType) }
                .thenBy { it.updatedAt }
                .thenBy { it.id },
        )

        var appliedCount = 0
        var skippedOlderCount = 0

        database.withTransaction {
            for (record in ordered) {
                val plainJson = plaintextByRecord[record].orEmpty()
                val outcome = when (record.entityType) {
                    SyncRecordEntityType.ISLAND -> applyIsland(record, plainJson)
                    SyncRecordEntityType.ISLAND_TAB -> applyIslandTab(record, plainJson)
                    SyncRecordEntityType.BOOKMARK -> applyBookmark(record, plainJson)
                    SyncRecordEntityType.E2EE_META -> ApplyOutcome.SKIPPED_INVALID
                }
                when (outcome) {
                    ApplyOutcome.APPLIED -> appliedCount++
                    ApplyOutcome.SKIPPED_OLDER -> skippedOlderCount++
                    ApplyOutcome.SKIPPED_INVALID -> Unit
                }
            }
        }

        return ApplyRemoteReport(
            appliedCount = appliedCount,
            skippedOlderCount = skippedOlderCount,
            e2eeMetaCount = e2eeHandled,
        )
    }

    private suspend fun pushPendingInternal(nowMs: Long): Int {
        val requireEncryption = requireEncryptionProvider()
        val secretKey = secretKeyProvider()
        if (requireEncryption && secretKey == null) {
            throw E2eeKeyRequiredException()
        }

        var totalPushed = 0
        val attemptedVersions = HashSet<Triple<String, String, Long>>()

        while (true) {
            val batch = syncOutboxDao.getBatch(batchSize)
            if (batch.isEmpty()) break

            val toPush = mutableListOf<Pair<SyncOutboxEntity, SyncRecord>>()
            val orphanEntries = mutableListOf<SyncOutboxEntity>()

            for (entry in batch) {
                val versionKey = Triple(entry.entityType, entry.entityId, entry.updatedAt)
                if (!attemptedVersions.add(versionKey)) {
                    continue
                }
                val record = buildRecordForOutboxEntry(entry, secretKey)
                if (record != null) {
                    toPush += entry to record
                } else {
                    orphanEntries += entry
                }
            }

            // Clean up any orphan outbox entries whose entity row no longer exists
            for (orphan in orphanEntries) {
                syncOutboxDao.deleteIfNotNewer(orphan.entityType, orphan.entityId, orphan.updatedAt)
            }

            if (toPush.isEmpty()) {
                break
            }

            // Push parents before children so remote FK constraints (if any) stay valid
            val orderedPush = toPush.sortedWith(
                compareBy<Pair<SyncOutboxEntity, SyncRecord>> { referentialOrder(it.second.entityType) }
                    .thenBy { it.first.updatedAt },
            )

            adapter.pushDeltas(orderedPush.map { it.second })

            // Race-safe cleanup: keep any entry modified locally while pushDeltas was in flight
            for ((entry, record) in orderedPush) {
                val pushedUpdatedAt = maxOf(entry.updatedAt, record.updatedAt)
                syncOutboxDao.deleteIfNotNewer(
                    entityType = entry.entityType,
                    entityId = entry.entityId,
                    pushedUpdatedAt = pushedUpdatedAt,
                )
            }

            totalPushed += orderedPush.size

            // Stop if this batch had fewer items than batchSize and no remaining unattempted rows
            if (batch.size < batchSize) {
                val remaining = syncOutboxDao.getBatch(batchSize)
                val hasUnattempted = remaining.any {
                    Triple(it.entityType, it.entityId, it.updatedAt) !in attemptedVersions
                }
                if (!hasUnattempted) break
            }
        }

        val driverKey = adapter.driverId.wireValue
        val existingState = syncStateDao.getState(driverKey)
        syncStateDao.upsert(
            SyncStateEntity(
                driverId = driverKey,
                lastPullAt = existingState?.lastPullAt,
                lastPushAt = nowMs,
                cursorToken = existingState?.cursorToken,
            ),
        )

        return totalPushed
    }

    private data class PullInternalResult(
        val pulledCount: Int,
        val applyReport: ApplyRemoteReport,
    )

    private suspend fun pullChangesInternal(nowMs: Long): PullInternalResult {
        val driverKey = adapter.driverId.wireValue
        val initialState = syncStateDao.getState(driverKey)
        var cursor = initialState?.cursorToken

        var totalPulled = 0
        var totalApplied = 0
        var totalSkippedOlder = 0
        var totalE2eeMeta = 0

        var pageGuard = 0
        while (pageGuard < MAX_PULL_PAGES) {
            pageGuard++
            val result = adapter.pullDeltas(cursor)
            val records = result.records
            totalPulled += records.size

            if (records.isNotEmpty()) {
                val report = applyRemoteRecords(records)
                totalApplied += report.appliedCount
                totalSkippedOlder += report.skippedOlderCount
                totalE2eeMeta += report.e2eeMetaCount
            }

            val nextCursor = result.nextCursor ?: cursor
            val cursorChanged = nextCursor != cursor
            cursor = nextCursor

            val latestState = syncStateDao.getState(driverKey)
            syncStateDao.upsert(
                SyncStateEntity(
                    driverId = driverKey,
                    lastPullAt = nowMs,
                    lastPushAt = latestState?.lastPushAt,
                    cursorToken = cursor,
                ),
            )

            if (!result.hasMore || !cursorChanged) {
                break
            }
        }

        return PullInternalResult(
            pulledCount = totalPulled,
            applyReport = ApplyRemoteReport(
                appliedCount = totalApplied,
                skippedOlderCount = totalSkippedOlder,
                e2eeMetaCount = totalE2eeMeta,
            ),
        )
    }

    private suspend fun buildRecordForOutboxEntry(
        entry: SyncOutboxEntity,
        secretKey: SecretKey?,
    ): SyncRecord? {
        return when (entry.entityType) {
            SyncEntityType.ISLAND.wireValue -> {
                val entity = islandDao.getIslandById(entry.entityId) ?: return null
                val domain = entity.toDomain()
                val rawJson = AtollJson.encodeToString(Island.serializer(), domain)
                wrapPayload(
                    id = domain.id,
                    entityType = SyncRecordEntityType.ISLAND,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    rawJson = rawJson,
                    secretKey = secretKey,
                )
            }

            SyncEntityType.ISLAND_TAB.wireValue -> {
                val entity = islandDao.getTabById(entry.entityId) ?: return null
                val domain = entity.toDomain()
                val rawJson = AtollJson.encodeToString(IslandTab.serializer(), domain)
                wrapPayload(
                    id = domain.id,
                    entityType = SyncRecordEntityType.ISLAND_TAB,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    rawJson = rawJson,
                    secretKey = secretKey,
                )
            }

            SyncEntityType.BOOKMARK.wireValue -> {
                val entity = bookmarkDao.getById(entry.entityId) ?: return null
                val domain = entity.toDomain()
                val rawJson = AtollJson.encodeToString(Bookmark.serializer(), domain)
                wrapPayload(
                    id = domain.id,
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = domain.updatedAt,
                    deletedAt = domain.deletedAt,
                    rawJson = rawJson,
                    secretKey = secretKey,
                )
            }

            else -> null
        }
    }

    private fun wrapPayload(
        id: String,
        entityType: SyncRecordEntityType,
        updatedAt: Long,
        deletedAt: Long?,
        rawJson: String,
        secretKey: SecretKey?,
    ): SyncRecord {
        return if (secretKey != null) {
            val envelope = CryptoVault.encryptJsonPayload(rawJson, secretKey)
            SyncRecord(
                id = id,
                entityType = entityType,
                updatedAt = updatedAt,
                deletedAt = deletedAt,
                encrypted = true,
                payload = AtollJson.encodeToString(CryptoEnvelope.serializer(), envelope),
            )
        } else {
            SyncRecord(
                id = id,
                entityType = entityType,
                updatedAt = updatedAt,
                deletedAt = deletedAt,
                encrypted = false,
                payload = rawJson,
            )
        }
    }

    private enum class ApplyOutcome {
        APPLIED,
        SKIPPED_OLDER,
        SKIPPED_INVALID,
    }

    private suspend fun applyIsland(record: SyncRecord, payloadJson: String): ApplyOutcome {
        val local = islandDao.getIslandById(record.id)
        if (!shouldApplyRemote(local?.updatedAt, local?.deletedAt, record.updatedAt, record.deletedAt)) {
            return ApplyOutcome.SKIPPED_OLDER
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(Island.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            val merged = decoded.copy(
                id = record.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )
            islandDao.upsertIsland(merged.toEntity())
            return ApplyOutcome.APPLIED
        }

        if (local != null && record.deletedAt != null) {
            islandDao.upsertIsland(
                local.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return ApplyOutcome.APPLIED
        }

        return ApplyOutcome.SKIPPED_INVALID
    }

    private suspend fun applyIslandTab(record: SyncRecord, payloadJson: String): ApplyOutcome {
        val local = islandDao.getTabById(record.id)
        if (!shouldApplyRemote(local?.updatedAt, local?.deletedAt, record.updatedAt, record.deletedAt)) {
            return ApplyOutcome.SKIPPED_OLDER
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(IslandTab.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            val parent = islandDao.getIslandById(decoded.islandId) ?: return ApplyOutcome.SKIPPED_INVALID
            val merged = decoded.copy(
                id = record.id,
                islandId = parent.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )

            // Guard partial unique index (island_id, canonical_url) WHERE deleted_at IS NULL
            if (merged.deletedAt == null) {
                val conflicting = islandDao.findActiveTabByCanonicalUrl(merged.islandId, merged.canonicalUrl)
                if (conflicting != null && conflicting.id != merged.id) {
                    if (conflicting.updatedAt > merged.updatedAt) {
                        return ApplyOutcome.SKIPPED_OLDER
                    }
                    islandDao.upsertTab(
                        conflicting.copy(
                            updatedAt = maxOf(conflicting.updatedAt, merged.updatedAt),
                            deletedAt = merged.updatedAt,
                        ),
                    )
                }
            }

            islandDao.upsertTab(merged.toEntity())
            return ApplyOutcome.APPLIED
        }

        if (local != null && record.deletedAt != null) {
            islandDao.upsertTab(
                local.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return ApplyOutcome.APPLIED
        }

        return ApplyOutcome.SKIPPED_INVALID
    }

    private suspend fun applyBookmark(record: SyncRecord, payloadJson: String): ApplyOutcome {
        val local = bookmarkDao.getById(record.id)
        if (!shouldApplyRemote(local?.updatedAt, local?.deletedAt, record.updatedAt, record.deletedAt)) {
            return ApplyOutcome.SKIPPED_OLDER
        }

        val decoded = runCatching {
            AtollJson.decodeFromString(Bookmark.serializer(), payloadJson)
        }.getOrNull()

        if (decoded != null) {
            val merged = decoded.copy(
                id = record.id,
                updatedAt = maxOf(decoded.updatedAt, record.updatedAt),
                deletedAt = record.deletedAt ?: decoded.deletedAt,
            )

            // Guard partial unique index (canonical_url) WHERE deleted_at IS NULL
            if (merged.deletedAt == null) {
                val conflicting = bookmarkDao.findActiveByCanonicalUrl(merged.canonicalUrl)
                if (conflicting != null && conflicting.id != merged.id) {
                    if (conflicting.updatedAt > merged.updatedAt) {
                        return ApplyOutcome.SKIPPED_OLDER
                    }
                    bookmarkDao.upsert(
                        conflicting.copy(
                            updatedAt = maxOf(conflicting.updatedAt, merged.updatedAt),
                            deletedAt = merged.updatedAt,
                        ),
                    )
                }
            }

            bookmarkDao.upsert(merged.toEntity())
            return ApplyOutcome.APPLIED
        }

        if (local != null && record.deletedAt != null) {
            bookmarkDao.upsert(
                local.copy(
                    updatedAt = record.updatedAt,
                    deletedAt = record.deletedAt,
                ),
            )
            return ApplyOutcome.APPLIED
        }

        return ApplyOutcome.SKIPPED_INVALID
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 100
        private const val MAX_PULL_PAGES = 100

        /**
         * Exact LWW + Tombstone rule from ANDROID_HANDOFF.md Section 6.1.
         */
        fun shouldApplyRemote(
            localUpdatedAt: Long?,
            localDeletedAt: Long?,
            remoteUpdatedAt: Long,
            remoteDeletedAt: Long?,
        ): Boolean {
            if (localUpdatedAt == null) return true
            if (remoteUpdatedAt > localUpdatedAt) return true
            if (remoteUpdatedAt == localUpdatedAt) {
                return remoteDeletedAt != null && localDeletedAt == null
            }
            return false
        }

        internal fun referentialOrder(entityType: SyncRecordEntityType): Int = when (entityType) {
            SyncRecordEntityType.ISLAND -> 0
            SyncRecordEntityType.ISLAND_TAB -> 1
            SyncRecordEntityType.BOOKMARK -> 2
            SyncRecordEntityType.E2EE_META -> 3
        }
    }
}
