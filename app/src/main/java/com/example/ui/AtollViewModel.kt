package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.AtollApp
import com.example.core.Bookmark
import com.example.core.Island
import com.example.core.IslandTab
import com.example.ui.theme.AtollThemePack
import com.example.ui.theme.ThemeRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AtollTab(val routeId: String) {
    ISLANDS("islands"),
    LIBRARY("library"),
    DEVICES("devices"),
    SETTINGS("settings"),
}

class AtollViewModel(application: Application) : AndroidViewModel(application) {
    private val container: AppContainer = (application as? AtollApp)?.container
        ?: AppContainer(application)

    private val settingsRepository = container.localSettings
    private val outboxRepository = container.outboxRepository

    val availableThemes: List<AtollThemePack> =
        container.themeRegistry.loadThemes(application)

    val selectedThemeId: StateFlow<String> = settingsRepository.selectedThemeId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ThemeRegistry.DEFAULT_THEME_ID,
    )

    val activeThemePack: StateFlow<AtollThemePack> = selectedThemeId
        .map { themeId -> container.themeRegistry.resolveTheme(availableThemes, themeId) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = container.themeRegistry.resolveTheme(
                availableThemes,
                ThemeRegistry.DEFAULT_THEME_ID,
            ),
        )

    val deviceId: StateFlow<String> = settingsRepository.deviceId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = "",
    )

    val activeIslands: StateFlow<List<Island>> = outboxRepository.observeActiveIslands().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val activeTabs: StateFlow<List<IslandTab>> = outboxRepository.observeAllActiveTabs().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val activeBookmarks: StateFlow<List<Bookmark>> = outboxRepository.observeActiveBookmarks().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val activeIslandsCount: StateFlow<Int> = outboxRepository.observeActiveIslandCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0,
    )

    val activeBookmarksCount: StateFlow<Int> = outboxRepository.observeActiveBookmarkCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0,
    )

    private val _selectedTab = MutableStateFlow(AtollTab.ISLANDS)
    val selectedTab: StateFlow<AtollTab> = _selectedTab.asStateFlow()

    fun selectTab(tab: AtollTab) {
        _selectedTab.value = tab
    }

    fun selectTheme(themeId: String) {
        viewModelScope.launch {
            settingsRepository.setSelectedThemeId(themeId)
        }
    }

    fun cycleTheme() {
        val nextId = container.themeRegistry.nextThemeId(availableThemes, selectedThemeId.value)
        selectTheme(nextId)
    }
}
