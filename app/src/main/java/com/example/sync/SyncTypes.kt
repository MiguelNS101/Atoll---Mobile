package com.example.sync

import com.example.core.E2eeMeta
import com.example.core.PairingDriver
import com.example.core.PairingPayload
import com.example.core.SyncRecord
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SyncDriverId(val wireValue: String) {
    @SerialName("none") NONE("none"),
    @SerialName("lan") LAN("lan"),
    @SerialName("supabase") SUPABASE("supabase"),
    @SerialName("firebase") FIREBASE("firebase"),
    @SerialName("gist") GIST("gist"),
    ;

    fun toPairingDriverOrNull(): PairingDriver? = when (this) {
        NONE -> null
        LAN -> PairingDriver.LAN
        SUPABASE -> PairingDriver.SUPABASE
        FIREBASE -> PairingDriver.FIREBASE
        GIST -> PairingDriver.GIST
    }

    companion object {
        fun fromPairingDriver(driver: PairingDriver): SyncDriverId = when (driver) {
            PairingDriver.LAN -> LAN
            PairingDriver.SUPABASE -> SUPABASE
            PairingDriver.FIREBASE -> FIREBASE
            PairingDriver.GIST -> GIST
        }

        fun fromWireValue(value: String?): SyncDriverId =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: NONE
    }
}

data class PullResult(
    val records: List<SyncRecord>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
)

data class ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long = 0L,
    val message: String = "",
)

data class ApplyRemoteReport(
    val appliedCount: Int = 0,
    val skippedOlderCount: Int = 0,
    val e2eeMetaCount: Int = 0,
)

data class SyncRunReport(
    val pushedCount: Int = 0,
    val pulledCount: Int = 0,
    val appliedCount: Int = 0,
    val skippedOlderCount: Int = 0,
    val completedAtMs: Long = 0L,
)

interface SyncAdapter {
    val driverId: SyncDriverId

    suspend fun configure(config: Map<String, String>)

    suspend fun testConnection(): ConnectionTestResult

    suspend fun pushDeltas(records: List<SyncRecord>)

    suspend fun pullDeltas(sinceCursor: String?): PullResult

    suspend fun fetchE2eeMeta(): E2eeMeta?

    suspend fun saveE2eeMeta(meta: E2eeMeta)

    fun subscribe(onRemoteChange: (List<SyncRecord>) -> Unit): () -> Unit = {}

    fun exportPairingConfig(): PairingPayload
}
