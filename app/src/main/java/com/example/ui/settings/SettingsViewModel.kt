package com.example.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.AtollDatabase
import com.example.data.local.LocalSettingsRepository
import com.example.data.repository.MaintenanceUseCases
import com.example.ui.theme.ThemeRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val selectedThemeId: String = ThemeRegistry.DEFAULT_THEME_ID,
    val deviceId: String = "",
    val onboardingCompleted: Boolean? = null,
    val totalBookmarksCount: Int = 0,
    val pendingCategorizationCount: Int = 0,
    val pendingSyncOutboxCount: Int = 0,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
)

private data class OperationStatus(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
)

private data class SettingsPrefsSnapshot(
    val selectedThemeId: String,
    val deviceId: String,
    val onboardingCompleted: Boolean,
)

private data class SettingsCountsSnapshot(
    val totalBookmarksCount: Int,
    val pendingCategorizationCount: Int,
    val pendingSyncOutboxCount: Int,
)

class SettingsViewModel(
    private val localSettings: LocalSettingsRepository,
    database: AtollDatabase,
    private val maintenanceUseCases: MaintenanceUseCases,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()

    private val operationStatus = MutableStateFlow(OperationStatus())

    val onboardingCompletedFlow: Flow<Boolean> = localSettings.onboardingCompleted

    private val prefsFlow = combine(
        localSettings.selectedThemeId,
        localSettings.deviceId,
        localSettings.onboardingCompleted,
    ) { themeId, deviceId, onboardingCompleted ->
        SettingsPrefsSnapshot(
            selectedThemeId = themeId,
            deviceId = deviceId,
            onboardingCompleted = onboardingCompleted,
        )
    }

    private val countsFlow = combine(
        bookmarkDao.observeActiveCount(),
        bookmarkDao.observePendingCategorizationCount(),
        syncOutboxDao.observeCount(),
    ) { totalBookmarks, pendingCategorization, pendingOutbox ->
        SettingsCountsSnapshot(
            totalBookmarksCount = totalBookmarks,
            pendingCategorizationCount = pendingCategorization,
            pendingSyncOutboxCount = pendingOutbox,
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        prefsFlow,
        countsFlow,
        operationStatus,
    ) { prefs, counts, op ->
        SettingsUiState(
            selectedThemeId = prefs.selectedThemeId,
            deviceId = prefs.deviceId,
            onboardingCompleted = prefs.onboardingCompleted,
            totalBookmarksCount = counts.totalBookmarksCount,
            pendingCategorizationCount = counts.pendingCategorizationCount,
            pendingSyncOutboxCount = counts.pendingSyncOutboxCount,
            isBusy = op.isBusy,
            statusMessage = op.statusMessage,
            isError = op.isError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun selectTheme(themeId: String) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setSelectedThemeId(themeId)
            }
        }
    }

    fun runSmartOrganizer(onlyPending: Boolean) {
        launchOperation(busyMessage = "Organizando favoritos offline...") {
            val report = maintenanceUseCases.runSmartOrganizer(onlyPending = onlyPending)
            val unchanged = (report.analyzedCount - report.updatedCount).coerceAtLeast(0)
            "Organizados: ${report.updatedCount} de ${report.analyzedCount} analisados • $unchanged inalterados"
        }
    }

    fun exportNetscapeHtmlToUri(context: Context, uri: Uri) {
        val resolver = context.applicationContext.contentResolver
        launchOperation(busyMessage = "Exportando favoritos em Netscape HTML...") {
            val payload = maintenanceUseCases.exportNetscapeHtml()
            val outputStream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Não foi possível gravar no destino selecionado.")
            outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(payload.content)
            }
            "HTML exportado com sucesso (${payload.itemCount} favoritos)"
        }
    }

    fun exportBackupJsonToUri(context: Context, uri: Uri) {
        val resolver = context.applicationContext.contentResolver
        launchOperation(busyMessage = "Exportando backup JSON v2...") {
            val payload = maintenanceUseCases.exportBackupJsonV2()
            val outputStream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Não foi possível gravar no destino selecionado.")
            outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(payload.content)
            }
            "Backup JSON v2 exportado (${payload.itemCount} itens)"
        }
    }

    fun importNetscapeHtmlFromUri(context: Context, uri: Uri) {
        val resolver = context.applicationContext.contentResolver
        launchOperation(busyMessage = "Importando arquivo HTML...") {
            val inputStream = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado.")
            val content = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val report = maintenanceUseCases.importNetscapeHtml(content)
            "HTML importado: ${report.addedCount} adicionados • ${report.mergedCount} mesclados • ${report.skippedInvalid} ignorados"
        }
    }

    fun importBackupJsonFromUri(context: Context, uri: Uri) {
        val resolver = context.applicationContext.contentResolver
        launchOperation(busyMessage = "Importando backup JSON...") {
            val inputStream = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado.")
            val content = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val report = maintenanceUseCases.importBackupJson(content)
            val versionTag = if (report.sourceVersion == 1) {
                "Backup v1 migrado"
            } else {
                "Backup JSON v2 importado"
            }
            "$versionTag: ${report.bookmarksAdded} favoritos novos, ${report.bookmarksMerged} mesclados • ${report.islandsImported} ilhas, ${report.tabsImported} abas"
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setOnboardingCompleted(true)
            }
        }
    }

    fun reopenOnboarding() {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setOnboardingCompleted(false)
            }
        }
    }

    fun clearStatus() {
        operationStatus.update { it.copy(statusMessage = null, isError = false) }
    }

    private fun launchOperation(
        busyMessage: String,
        block: suspend () -> String,
    ) {
        if (operationStatus.value.isBusy) return
        viewModelScope.launch {
            operationStatus.value = OperationStatus(
                isBusy = true,
                statusMessage = busyMessage,
                isError = false,
            )
            try {
                val successMessage = withContext(ioDispatcher) { block() }
                operationStatus.value = OperationStatus(
                    isBusy = false,
                    statusMessage = successMessage,
                    isError = false,
                )
            } catch (e: Exception) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: "tente novamente"
                operationStatus.value = OperationStatus(
                    isBusy = false,
                    statusMessage = "Falha na operação: $detail",
                    isError = true,
                )
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(
                        localSettings = container.localSettings,
                        database = container.database,
                        maintenanceUseCases = container.maintenanceUseCases,
                    ) as T
                }
            }
    }
}
