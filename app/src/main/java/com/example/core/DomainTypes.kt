package com.example.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val AtollJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

@Serializable
enum class ColorToken(val wireValue: String) {
    @SerialName("blue") BLUE("blue"),
    @SerialName("purple") PURPLE("purple"),
    @SerialName("green") GREEN("green"),
    @SerialName("orange") ORANGE("orange"),
    @SerialName("red") RED("red"),
    @SerialName("cyan") CYAN("cyan"),
    @SerialName("pink") PINK("pink"),
    @SerialName("yellow") YELLOW("yellow"),
}

@Serializable
enum class IslandStatus(val wireValue: String) {
    @SerialName("active") ACTIVE("active"),
    @SerialName("parked") PARKED("parked"),
}

@Serializable
enum class SyncEntityType(val wireValue: String) {
    @SerialName("island") ISLAND("island"),
    @SerialName("island_tab") ISLAND_TAB("island_tab"),
    @SerialName("bookmark") BOOKMARK("bookmark"),
}

@Serializable
enum class SyncRecordEntityType(val wireValue: String) {
    @SerialName("island") ISLAND("island"),
    @SerialName("island_tab") ISLAND_TAB("island_tab"),
    @SerialName("bookmark") BOOKMARK("bookmark"),
    @SerialName("e2ee_meta") E2EE_META("e2ee_meta"),
}

@Serializable
enum class PairingDriver(val wireValue: String) {
    @SerialName("lan") LAN("lan"),
    @SerialName("supabase") SUPABASE("supabase"),
    @SerialName("firebase") FIREBASE("firebase"),
    @SerialName("gist") GIST("gist"),
}

@Serializable
data class Island(
    val id: String,
    val name: String,
    val colorToken: ColorToken,
    val icon: String = "layers",
    val status: IslandStatus = IslandStatus.ACTIVE,
    val sortOrder: Int = 0,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class IslandTab(
    val id: String,
    val islandId: String,
    val url: String,
    val canonicalUrl: String,
    val title: String,
    val domain: String,
    val faviconUrl: String? = null,
    val sortOrder: Int = 0,
    val isPinned: Boolean = false,
    val sourceDevice: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class Bookmark(
    val id: String,
    val url: String,
    val canonicalUrl: String,
    val title: String,
    val domain: String,
    val subdomain: String = "@",
    val folderPath: String = "Geral",
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val faviconUrl: String? = null,
    val isFavorite: Boolean = false,
    val aiCategorized: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class SyncRecord(
    val id: String,
    val entityType: SyncRecordEntityType,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val encrypted: Boolean,
    val payload: String,
)

@Serializable
data class CryptoEnvelope(
    val v: Int = 1,
    val iv: String,
    val ct: String,
)

@Serializable
data class E2eeMeta(
    val v: Int = 1,
    val kdf: String = "PBKDF2-SHA256",
    val iterations: Int = 600_000,
    val salt: String,
    val verifier: CryptoEnvelope,
)

@Serializable
data class PairingPayload(
    val v: Int = 2,
    val driver: PairingDriver,
    val config: Map<String, String>,
)

@Serializable
data class BackupExportV2(
    val schemaVersion: Int = 2,
    val exportedAt: Long,
    val islands: List<Island>,
    val islandTabs: List<IslandTab>,
    val bookmarks: List<Bookmark>,
)

@Serializable
data class SmartRulesConfig(
    val schemaVersion: Int,
    val trackingParams: List<String>,
    val limits: SmartRulesLimits,
    val defaultFolder: String,
    val categories: List<SmartCategoryRule>,
    val stopWords: SmartStopWords,
)

@Serializable
data class SmartRulesLimits(
    val maxTagsPerBookmark: Int,
    val maxDynamicKeywords: Int,
    val minKeywordLength: Int,
    val maxKeywordLength: Int,
    val minFolderTagLength: Int,
    val maxFolderTagLength: Int,
)

@Serializable
data class SmartCategoryRule(
    val id: String,
    val folderName: String,
    val baseTags: List<String>,
    val domains: List<String>,
    val keywords: List<String>,
)

@Serializable
data class SmartStopWords(
    val pt: List<String>,
    val en: List<String>,
    val technical: List<String>,
)
