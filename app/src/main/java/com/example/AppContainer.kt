package com.example

import android.content.Context
import com.example.core.SmartRulesConfig
import com.example.data.local.AtollDatabase
import com.example.data.local.LocalSettingsRepository
import com.example.data.local.SmartRulesLoader
import com.example.data.repository.BookmarksUseCases
import com.example.data.repository.IslandBookmarkBridgeUseCases
import com.example.data.repository.IslandsUseCases
import com.example.data.repository.MaintenanceUseCases
import com.example.data.repository.OutboxRepository
import com.example.data.repository.SaveBookmarkUseCase
import com.example.lan.AtollLanServerManager
import com.example.lan.FileTransferStorage
import com.example.lan.LanSyncBridge
import com.example.sync.SyncConfigStorage
import com.example.sync.SyncManager
import com.example.ui.theme.ThemeRegistry
import com.example.update.GitHubReleaseUpdater
import com.example.widget.AtollWidgetProvider

class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val database: AtollDatabase by lazy {
        AtollDatabase.create(appContext)
    }

    val localSettings: LocalSettingsRepository by lazy {
        LocalSettingsRepository.create(appContext)
    }

    val themeRegistry: ThemeRegistry by lazy {
        ThemeRegistry
    }

    val smartRules: SmartRulesConfig by lazy {
        SmartRulesLoader.load(appContext)
    }

    val outboxRepository: OutboxRepository by lazy {
        OutboxRepository(
            database = database,
            onMutation = { AtollWidgetProvider.requestUpdate(appContext) },
            onEntitiesMutated = { refs -> lanServerManager.broadcastLocalMutations(refs) },
        )
    }

    val saveBookmarkUseCase: SaveBookmarkUseCase by lazy {
        SaveBookmarkUseCase(
            outboxRepository = outboxRepository,
            rules = smartRules,
        )
    }

    val islandsUseCases: IslandsUseCases by lazy {
        IslandsUseCases(
            database = database,
            outboxRepository = outboxRepository,
            rules = smartRules,
        )
    }

    val bookmarksUseCases: BookmarksUseCases by lazy {
        BookmarksUseCases(
            database = database,
            outboxRepository = outboxRepository,
            rules = smartRules,
        )
    }

    val islandBookmarkBridgeUseCases: IslandBookmarkBridgeUseCases by lazy {
        IslandBookmarkBridgeUseCases(
            database = database,
            islandsUseCases = islandsUseCases,
            bookmarksUseCases = bookmarksUseCases,
            saveBookmarkUseCase = saveBookmarkUseCase,
        )
    }

    val maintenanceUseCases: MaintenanceUseCases by lazy {
        MaintenanceUseCases(
            database = database,
            rules = smartRules,
            onEntitiesMutated = { refs -> outboxRepository.notifyMutatedEntities(refs) },
        )
    }

    val fileTransferStorage: FileTransferStorage by lazy {
        FileTransferStorage(appContext)
    }

    val syncConfigStorage: SyncConfigStorage by lazy {
        SyncConfigStorage.create(appContext)
    }

    val syncManager: SyncManager by lazy {
        SyncManager(
            database = database,
            configStorage = syncConfigStorage,
            onDataSyncedCallback = { AtollWidgetProvider.requestUpdate(appContext) },
        )
    }

    val lanSyncBridge: LanSyncBridge by lazy {
        LanSyncBridge(
            database = database,
            localSettings = localSettings,
            encryptedRecordHandler = { record ->
                syncManager.decryptIncomingLanRecord(record)
            },
        )
    }

    val lanServerManager: AtollLanServerManager by lazy {
        AtollLanServerManager(
            context = appContext,
            localSettings = localSettings,
            themeRegistry = themeRegistry,
            fileStorage = fileTransferStorage,
            syncBridge = lanSyncBridge,
            database = database,
            recordEncoder = { record -> syncManager.encodeOutgoingRecord(record) },
        )
    }

    val gitHubReleaseUpdater: GitHubReleaseUpdater by lazy {
        GitHubReleaseUpdater()
    }
}
