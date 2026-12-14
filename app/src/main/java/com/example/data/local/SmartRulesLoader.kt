package com.example.data.local

import android.content.Context
import com.example.core.AtollJson
import com.example.core.SmartRulesConfig

/**
 * Loads and caches the canonical `spec/smart-rules.json` asset.
 */
object SmartRulesLoader {
    private const val SMART_RULES_ASSET_PATH = "spec/smart-rules.json"

    @Volatile
    private var cached: SmartRulesConfig? = null

    fun load(context: Context): SmartRulesConfig {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val raw = context.applicationContext.assets
                .open(SMART_RULES_ASSET_PATH)
                .bufferedReader()
                .use { it.readText() }
            val parsed = AtollJson.decodeFromString(SmartRulesConfig.serializer(), raw)
            cached = parsed
            return parsed
        }
    }
}
