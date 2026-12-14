package com.example.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.Bookmark
import com.example.core.Island
import com.example.core.IslandStatus
import com.example.core.IslandTab
import com.example.core.IslandTabSearchHit
import com.example.core.VaultQueries
import com.example.ui.islands.atollTextFieldColors
import com.example.ui.theme.LocalAtollTokens
import com.example.ui.util.openUrlInCustomTab

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchSheet(
    islands: List<Island>,
    islandTabs: List<IslandTab>,
    bookmarks: List<Bookmark>,
    onSelectIsland: (islandId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }

    val results = remember(query, islands, islandTabs, bookmarks) {
        VaultQueries.searchAllEntities(
            query = query,
            islands = islands,
            islandTabs = islandTabs,
            bookmarks = bookmarks,
        )
    }
    val totalHits = results.islands.size + results.islandTabs.size + results.bookmarks.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = tokens.cardShape,
        containerColor = tokens.surface,
        contentColor = tokens.textPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(tokens.border),
            )
        },
        modifier = Modifier.testTag("global_search_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Sheet header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tokens.formatLabel(
                            if (tokens.terminalChrome && tokens.commandPrefix.isNotEmpty()) {
                                "${tokens.commandPrefix}${stringResource(R.string.global_search_title)}"
                            } else {
                                stringResource(R.string.global_search_title)
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    if (query.isNotBlank()) {
                        Surface(
                            shape = tokens.chipShape,
                            color = tokens.surfaceElevated,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Text(
                                text = "$totalHits",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("global_search_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_close_search),
                        tint = tokens.textMuted,
                    )
                }
            }

            // Search input
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_search_input"),
                singleLine = true,
                shape = tokens.inputShape,
                colors = atollTextFieldColors(),
                placeholder = {
                    Text(
                        text = tokens.searchPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = tokens.primary,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.testTag("global_search_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = tokens.textMuted,
                            )
                        }
                    }
                },
            )

            // Results area
            when {
                query.isBlank() -> {
                    SearchPromptBox(
                        islandsCount = islands.size,
                        tabsCount = islandTabs.size,
                        bookmarksCount = bookmarks.size,
                    )
                }

                totalHits == 0 -> {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                            .testTag("global_search_empty"),
                        shape = tokens.cardShape,
                        color = tokens.surfaceElevated,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = tokens.formatLabel(stringResource(R.string.global_search_empty_title)),
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.global_search_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                            .testTag("global_search_results_list"),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (results.islands.isNotEmpty()) {
                            item(key = "section_islands") {
                                SearchSectionHeader(
                                    icon = Icons.Filled.Layers,
                                    title = stringResource(R.string.global_search_section_islands),
                                    count = results.islands.size,
                                )
                            }
                            items(
                                items = results.islands,
                                key = { "island_${it.id}" },
                            ) { island ->
                                IslandSearchHitRow(
                                    island = island,
                                    accentColor = tokens.islandColor(island.colorToken.wireValue),
                                    onClick = { onSelectIsland(island.id) },
                                )
                            }
                        }

                        if (results.islandTabs.isNotEmpty()) {
                            item(key = "section_tabs") {
                                SearchSectionHeader(
                                    icon = Icons.Filled.Tab,
                                    title = stringResource(R.string.global_search_section_tabs),
                                    count = results.islandTabs.size,
                                )
                            }
                            items(
                                items = results.islandTabs,
                                key = { "tab_${it.tab.id}" },
                            ) { hit ->
                                IslandTabSearchHitRow(
                                    hit = hit,
                                    islandColor = tokens.islandColor(hit.islandColorToken.wireValue),
                                    onClick = {
                                        openUrlInCustomTab(
                                            context = context,
                                            url = hit.tab.url,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                        onDismiss()
                                    },
                                )
                            }
                        }

                        if (results.bookmarks.isNotEmpty()) {
                            item(key = "section_bookmarks") {
                                SearchSectionHeader(
                                    icon = Icons.Filled.Bookmarks,
                                    title = stringResource(R.string.global_search_section_bookmarks),
                                    count = results.bookmarks.size,
                                )
                            }
                            items(
                                items = results.bookmarks,
                                key = { "bookmark_${it.id}" },
                            ) { bookmark ->
                                BookmarkSearchHitRow(
                                    bookmark = bookmark,
                                    onClick = {
                                        openUrlInCustomTab(
                                            context = context,
                                            url = bookmark.url,
                                            toolbarColorArgb = tokens.surface.toArgb(),
                                        )
                                        onDismiss()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPromptBox(
    islandsCount: Int,
    tabsCount: Int,
    bookmarksCount: Int,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
            .testTag("global_search_prompt"),
        shape = tokens.cardShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.global_search_prompt),
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textMuted,
            )
            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IndexCountChip(
                    label = stringResource(R.string.global_search_section_islands),
                    count = islandsCount,
                )
                IndexCountChip(
                    label = stringResource(R.string.global_search_section_tabs_short),
                    count = tabsCount,
                )
                IndexCountChip(
                    label = stringResource(R.string.global_search_section_bookmarks),
                    count = bookmarksCount,
                )
            }
        }
    }
}

@Composable
private fun IndexCountChip(
    label: String,
    count: Int,
) {
    val tokens = LocalAtollTokens.current
    Surface(
        shape = tokens.chipShape,
        color = tokens.surface,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Text(
            text = tokens.formatLabel("$label: $count"),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SearchSectionHeader(
    icon: ImageVector,
    title: String,
    count: Int,
) {
    val tokens = LocalAtollTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.primary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = tokens.formatLabel("$title ($count)"),
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textMuted,
        )
    }
}

@Composable
private fun IslandSearchHitRow(
    island: Island,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current
    val statusText = if (island.status == IslandStatus.ACTIVE) {
        stringResource(R.string.island_status_active)
    } else {
        stringResource(R.string.island_status_parked)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("search_hit_island_${island.id}")
            .clip(tokens.buttonShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = island.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tokens.formatLabel(statusText),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = tokens.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun IslandTabSearchHitRow(
    hit: IslandTabSearchHit,
    islandColor: Color,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .testTag("search_hit_tab_${hit.tab.id}")
            .clip(tokens.buttonShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = hit.tab.title.ifBlank { hit.tab.domain },
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surface,
                        border = BorderStroke(tokens.borderWidth, islandColor),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(islandColor),
                            )
                            Text(
                                text = hit.islandName,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = hit.tab.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = tokens.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun BookmarkSearchHitRow(
    bookmark: Bookmark,
    onClick: () -> Unit,
) {
    val tokens = LocalAtollTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .testTag("search_hit_bookmark_${bookmark.id}")
            .clip(tokens.buttonShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = tokens.buttonShape,
        color = tokens.surfaceElevated,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (bookmark.isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = tokens.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = bookmark.title.ifBlank { bookmark.domain },
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = tokens.chipShape,
                        color = tokens.surface,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = tokens.primary,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = bookmark.folderPath,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = bookmark.domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = tokens.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
