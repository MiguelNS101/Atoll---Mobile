package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.core.AtollJson
import com.example.core.Bookmark
import com.example.core.ColorToken
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

private val stringListSerializer = ListSerializer(String.serializer())

@Entity(
    tableName = "islands",
    indices = [
        Index(value = ["status"]),
        Index(value = ["sort_order"]),
        Index(value = ["updated_at"]),
        Index(value = ["deleted_at"]),
    ],
)
data class IslandEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "color_token")
    val colorToken: String,
    @ColumnInfo(name = "icon")
    val icon: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long?,
)

@Entity(
    tableName = "island_tabs",
    foreignKeys = [
        ForeignKey(
            entity = IslandEntity::class,
            parentColumns = ["id"],
            childColumns = ["island_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["island_id"]),
        Index(value = ["island_id", "sort_order"]),
        Index(value = ["canonical_url"]),
        Index(value = ["domain"]),
        Index(value = ["updated_at"]),
        Index(value = ["deleted_at"]),
    ],
)
data class IslandTabEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "island_id")
    val islandId: String,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "canonical_url")
    val canonicalUrl: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "domain")
    val domain: String,
    @ColumnInfo(name = "favicon_url")
    val faviconUrl: String?,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean,
    @ColumnInfo(name = "source_device")
    val sourceDevice: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long?,
)

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["canonical_url"]),
        Index(value = ["folder_path"]),
        Index(value = ["domain"]),
        Index(value = ["is_favorite"]),
        Index(value = ["updated_at"]),
        Index(value = ["deleted_at"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "url")
    val url: String,
    @ColumnInfo(name = "canonical_url")
    val canonicalUrl: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "domain")
    val domain: String,
    @ColumnInfo(name = "subdomain")
    val subdomain: String,
    @ColumnInfo(name = "folder_path")
    val folderPath: String,
    @ColumnInfo(name = "tags_json")
    val tagsJson: String,
    @ColumnInfo(name = "notes")
    val notes: String,
    @ColumnInfo(name = "favicon_url")
    val faviconUrl: String?,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean,
    @ColumnInfo(name = "ai_categorized")
    val aiCategorized: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long?,
)

@Entity(
    tableName = "sync_outbox",
    primaryKeys = ["entity_type", "entity_id"],
    indices = [
        Index(value = ["updated_at"]),
    ],
)
data class SyncOutboxEntity(
    @ColumnInfo(name = "entity_type")
    val entityType: String,
    @ColumnInfo(name = "entity_id")
    val entityId: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "driver_id")
    val driverId: String,
    @ColumnInfo(name = "last_pull_at")
    val lastPullAt: Long?,
    @ColumnInfo(name = "last_push_at")
    val lastPushAt: Long?,
    @ColumnInfo(name = "cursor_token")
    val cursorToken: String?,
)

fun IslandEntity.toDomain(): Island = Island(
    id = id,
    name = name,
    colorToken = ColorToken.entries.firstOrNull { it.wireValue == colorToken } ?: ColorToken.BLUE,
    icon = icon,
    status = IslandStatus.entries.firstOrNull { it.wireValue == status } ?: IslandStatus.ACTIVE,
    sortOrder = sortOrder,
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun Island.toEntity(): IslandEntity = IslandEntity(
    id = id,
    name = name,
    colorToken = colorToken.wireValue,
    icon = icon,
    status = status.wireValue,
    sortOrder = sortOrder,
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun IslandTabEntity.toDomain(): IslandTab = IslandTab(
    id = id,
    islandId = islandId,
    url = url,
    canonicalUrl = canonicalUrl,
    title = title,
    domain = domain,
    faviconUrl = faviconUrl,
    sortOrder = sortOrder,
    isPinned = isPinned,
    sourceDevice = sourceDevice,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun IslandTab.toEntity(): IslandTabEntity = IslandTabEntity(
    id = id,
    islandId = islandId,
    url = url,
    canonicalUrl = canonicalUrl,
    title = title,
    domain = domain,
    faviconUrl = faviconUrl,
    sortOrder = sortOrder,
    isPinned = isPinned,
    sourceDevice = sourceDevice,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    url = url,
    canonicalUrl = canonicalUrl,
    title = title,
    domain = domain,
    subdomain = subdomain,
    folderPath = folderPath,
    tags = runCatching { AtollJson.decodeFromString(stringListSerializer, tagsJson) }
        .getOrDefault(emptyList()),
    notes = notes,
    faviconUrl = faviconUrl,
    isFavorite = isFavorite,
    aiCategorized = aiCategorized,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
    id = id,
    url = url,
    canonicalUrl = canonicalUrl,
    title = title,
    domain = domain,
    subdomain = subdomain,
    folderPath = folderPath,
    tagsJson = AtollJson.encodeToString(stringListSerializer, tags),
    notes = notes,
    faviconUrl = faviconUrl,
    isFavorite = isFavorite,
    aiCategorized = aiCategorized,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)
