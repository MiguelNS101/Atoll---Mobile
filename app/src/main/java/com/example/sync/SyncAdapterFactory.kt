package com.example.sync

import com.example.sync.adapters.FirebaseAdapter
import com.example.sync.adapters.GistAdapter
import com.example.sync.adapters.LanSyncClientAdapter
import com.example.sync.adapters.SupabaseAdapter
import io.ktor.client.engine.HttpClientEngine

/**
 * Instantiates and configures the matching BYOB [SyncAdapter] for a given [SyncDriverId].
 */
class SyncAdapterFactory(
    private val engineProvider: (SyncDriverId) -> HttpClientEngine? = { null },
    private val customAdapterProvider: ((SyncDriverId) -> SyncAdapter?)? = null,
) {
    suspend fun createConfigured(
        driverId: SyncDriverId,
        config: Map<String, String>,
    ): SyncAdapter? {
        if (driverId == SyncDriverId.NONE) return null

        val adapter = customAdapterProvider?.invoke(driverId) ?: when (driverId) {
            SyncDriverId.NONE -> return null
            SyncDriverId.LAN -> LanSyncClientAdapter(engine = engineProvider(driverId))
            SyncDriverId.SUPABASE -> SupabaseAdapter(engine = engineProvider(driverId))
            SyncDriverId.FIREBASE -> FirebaseAdapter(engine = engineProvider(driverId))
            SyncDriverId.GIST -> GistAdapter(engine = engineProvider(driverId))
        }
        adapter.configure(config)
        return adapter
    }

    fun createGistHelper(): GistAdapter = GistAdapter(engine = engineProvider(SyncDriverId.GIST))
}
