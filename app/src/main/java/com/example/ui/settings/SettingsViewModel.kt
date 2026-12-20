package com.example.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.BuildConfig
import com.example.data.local.AtollDatabase
import com.example.data.local.LocalSettingsRepository
import com.example.data.repository.MaintenanceUseCases
import com.example.ui.theme.ThemeRegistry
import com.example.update.ApkDownloadProgress
import com.example.update.ApkInstaller
import com.example.update.GitHubReleaseUpdater
import com.example.update.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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

data class UpdateUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val lastCheckedAt: Long = 0L,
    val ignoredVersion: String = "",
    val isChecking: Boolean = false,
    val availableUpdate: UpdateCheckResult.UpdateAvailable? = null,
    val isUpToDate: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val downloadPercent: Int = 0,
    val downloadedApkFile: File? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null,
) {
    val shouldShowBanner: Boolean
        get() {
            val update = availableUpdate ?: return false
            return ignoredVersion != update.version && ignoredVersion != update.tagName
        }
}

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

private data class UpdateRuntimeSnapshot(
    val isChecking: Boolean = false,
    val availableUpdate: UpdateCheckResult.UpdateAvailable? = null,
    val isUpToDate: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val downloadPercent: Int = 0,
    val downloadedApkFile: File? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null,
)

class SettingsViewModel(
    private val localSettings: LocalSettingsRepository,
    database: AtollDatabase,
    private val maintenanceUseCases: MaintenanceUseCases,
    private val gitHubReleaseUpdater: GitHubReleaseUpdater? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val bookmarkDao = database.bookmarkDao()
    private val syncOutboxDao = database.syncOutboxDao()

    private val operationStatus = MutableStateFlow(OperationStatus())
    private val updateRuntime = MutableStateFlow(UpdateRuntimeSnapshot())
    private var autoCheckAttempted = false
    private var downloadJob: Job? = null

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

    val updateState: StateFlow<UpdateUiState> = combine(
        localSettings.updateGithubRepo,
        localSettings.lastUpdateCheckAt,
        localSettings.ignoredUpdateVersion,
        updateRuntime,
    ) { repo, lastChecked, ignored, runtime ->
        UpdateUiState(
            currentVersion = BuildConfig.VERSION_NAME,
            githubRepo = repo,
            lastCheckedAt = lastChecked,
            ignoredVersion = ignored,
            isChecking = runtime.isChecking,
            availableUpdate = runtime.availableUpdate,
            isUpToDate = runtime.isUpToDate,
            isDownloading = runtime.isDownloading,
            downloadedBytes = runtime.downloadedBytes,
            totalBytes = runtime.totalBytes,
            downloadPercent = runtime.downloadPercent,
            downloadedApkFile = runtime.downloadedApkFile,
            needsInstallPermission = runtime.needsInstallPermission,
            errorMessage = runtime.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UpdateUiState(),
    )

    fun selectTheme(themeId: String) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setSelectedThemeId(themeId)
            }
        }
    }

    fun maybeAutoCheckForUpdates(nowMs: Long = System.currentTimeMillis()) {
        val updater = gitHubReleaseUpdater ?: return
        if (autoCheckAttempted || updateRuntime.value.isChecking) return
        autoCheckAttempted = true

        viewModelScope.launch {
            val repo = withContext(ioDispatcher) { localSettings.updateGithubRepo.first() }
            if (repo.isBlank() || repo.contains(GitHubReleaseUpdater.PLACEHOLDER_OWNER, ignoreCase = true)) {
                return@launch
            }
            val lastCheck = withContext(ioDispatcher) { localSettings.lastUpdateCheckAt.first() }
            if (lastCheck > 0L && (nowMs - lastCheck) < GitHubReleaseUpdater.AUTO_CHECK_INTERVAL_MS) {
                return@launch
            }

            val result = withContext(ioDispatcher) {
                updater.checkForUpdate(
                    repoSlug = repo,
                    currentVersion = BuildConfig.VERSION_NAME,
                )
            }
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    withContext(ioDispatcher) { localSettings.setLastUpdateCheckAt(nowMs) }
                    updateRuntime.update {
                        it.copy(
                            availableUpdate = result,
                            isUpToDate = false,
                            errorMessage = null,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    withContext(ioDispatcher) { localSettings.setLastUpdateCheckAt(nowMs) }
                    updateRuntime.update {
                        it.copy(
                            availableUpdate = null,
                            isUpToDate = true,
                            errorMessage = null,
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    // Silent failure for background check when offline or rate-limited
                }
            }
        }
    }

    fun saveUpdateGithubRepo(repo: String) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setUpdateGithubRepo(repo)
            }
            updateRuntime.update {
                it.copy(
                    isUpToDate = false,
                    errorMessage = null,
                )
            }
        }
    }

    fun checkForUpdatesNow(repoOverride: String? = null) {
        val updater = gitHubReleaseUpdater ?: return
        if (updateRuntime.value.isChecking || updateRuntime.value.isDownloading) return

        viewModelScope.launch {
            updateRuntime.update {
                it.copy(
                    isChecking = true,
                    isUpToDate = false,
                    errorMessage = null,
                )
            }

            val repo = withContext(ioDispatcher) {
                if (repoOverride != null) {
                    localSettings.setUpdateGithubRepo(repoOverride)
                }
                localSettings.updateGithubRepo.first()
            }

            val result = withContext(ioDispatcher) {
                updater.checkForUpdate(
                    repoSlug = repo,
                    currentVersion = BuildConfig.VERSION_NAME,
                )
            }

            val nowMs = System.currentTimeMillis()
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    withContext(ioDispatcher) {
                        localSettings.setLastUpdateCheckAt(nowMs)
                        localSettings.setIgnoredUpdateVersion("")
                    }
                    updateRuntime.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = result,
                            isUpToDate = false,
                            downloadedApkFile = null,
                            needsInstallPermission = false,
                            errorMessage = null,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    withContext(ioDispatcher) {
                        localSettings.setLastUpdateCheckAt(nowMs)
                    }
                    updateRuntime.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = null,
                            isUpToDate = true,
                            errorMessage = null,
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    updateRuntime.update {
                        it.copy(
                            isChecking = false,
                            isUpToDate = false,
                            errorMessage = result.message,
                        )
                    }
                }
            }
        }
    }

    fun dismissUpdateBanner() {
        val version = updateRuntime.value.availableUpdate?.version ?: return
        viewModelScope.launch {
            withContext(ioDispatcher) {
                localSettings.setIgnoredUpdateVersion(version)
            }
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        ApkInstaller.openUnknownSourcesSettings(context)
    }

    fun onResumeCheckPendingInstall(context: Context) {
        val current = updateRuntime.value
        if (!current.needsInstallPermission) return
        if (!ApkInstaller.canInstallPackages(context)) return

        val file = current.downloadedApkFile
        updateRuntime.update { it.copy(needsInstallPermission = false, errorMessage = null) }
        if (file != null && file.exists()) {
            runCatching {
                ApkInstaller.launchApkInstall(context, file)
            }.onFailure { err ->
                updateRuntime.update {
                    it.copy(errorMessage = err.message ?: "Não foi possível abrir o instalador.")
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val updater = gitHubReleaseUpdater ?: return
        val runtime = updateRuntime.value
        val update = runtime.availableUpdate ?: return
        if (runtime.isDownloading) return

        // If APK is already downloaded, proceed straight to permission/install
        val existingFile = runtime.downloadedApkFile
        if (existingFile != null && existingFile.exists()) {
            triggerInstallOrPermission(context, existingFile)
            return
        }

        val targetDir = ApkInstaller.updatesDir(context)
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            updateRuntime.update {
                it.copy(
                    isDownloading = true,
                    downloadedBytes = 0L,
                    totalBytes = update.apkSizeBytes.takeIf { size -> size > 0L } ?: -1L,
                    downloadPercent = 0,
                    needsInstallPermission = false,
                    errorMessage = null,
                )
            }

            updater.downloadApk(apkUrl = update.apkUrl, targetDir = targetDir).collect { progress ->
                when (progress) {
                    is ApkDownloadProgress.Downloading -> {
                        updateRuntime.update {
                            it.copy(
                                isDownloading = true,
                                downloadedBytes = progress.downloadedBytes,
                                totalBytes = if (progress.totalBytes > 0L) progress.totalBytes else it.totalBytes,
                                downloadPercent = progress.percent,
                            )
                        }
                    }
                    is ApkDownloadProgress.Completed -> {
                        updateRuntime.update {
                            it.copy(
                                isDownloading = false,
                                downloadPercent = 100,
                                downloadedApkFile = progress.file,
                                errorMessage = null,
                            )
                        }
                        triggerInstallOrPermission(context, progress.file)
                    }
                    is ApkDownloadProgress.Failed -> {
                        updateRuntime.update {
                            it.copy(
                                isDownloading = false,
                                errorMessage = progress.message,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun triggerInstallOrPermission(context: Context, apkFile: File) {
        if (!ApkInstaller.canInstallPackages(context)) {
            updateRuntime.update {
                it.copy(
                    needsInstallPermission = true,
                    errorMessage = null,
                )
            }
            ApkInstaller.openUnknownSourcesSettings(context)
            return
        }

        updateRuntime.update { it.copy(needsInstallPermission = false, errorMessage = null) }
        runCatching {
            ApkInstaller.launchApkInstall(context, apkFile)
        }.onFailure { err ->
            updateRuntime.update {
                it.copy(errorMessage = err.message ?: "Não foi possível iniciar o instalador de APK.")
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
                        gitHubReleaseUpdater = container.gitHubReleaseUpdater,
                    ) as T
                }
            }
    }
}
