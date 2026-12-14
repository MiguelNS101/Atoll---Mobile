package com.example.ui.devices

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.LocalSettingsRepository
import com.example.lan.AtollLanServerManager
import com.example.lan.FileTransferStorage
import com.example.lan.LanServerState
import com.example.lan.TransferFileMeta
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class DevicesUiState(
    val serverState: LanServerState = LanServerState(),
    val savedPin: String = "",
    val files: List<TransferFileMeta> = emptyList(),
    val isBusy: Boolean = false,
    val feedbackMessage: String? = null,
    val feedbackIsError: Boolean = false,
)

class DevicesViewModel(
    private val localSettings: LocalSettingsRepository,
    private val fileStorage: FileTransferStorage,
    private val lanServerManager: AtollLanServerManager,
) : ViewModel() {

    private val filesFlow = MutableStateFlow<List<TransferFileMeta>>(emptyList())
    private val busyFlow = MutableStateFlow(false)
    private val feedbackFlow = MutableStateFlow<Pair<String, Boolean>?>(null)

    val uiState: StateFlow<DevicesUiState> = combine(
        lanServerManager.state,
        localSettings.lanPin,
        filesFlow,
        busyFlow,
        feedbackFlow,
    ) { serverState, savedPin, files, isBusy, feedback ->
        DevicesUiState(
            serverState = serverState,
            savedPin = savedPin,
            files = files,
            isBusy = isBusy,
            feedbackMessage = feedback?.first,
            feedbackIsError = feedback?.second ?: false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DevicesUiState(serverState = lanServerManager.state.value),
    )

    init {
        refreshFiles()
    }

    fun refreshFiles() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { fileStorage.listFiles() }.getOrDefault(emptyList())
            }
            filesFlow.value = loaded
        }
    }

    fun refreshAddresses() {
        viewModelScope.launch {
            lanServerManager.refreshAddresses()
        }
    }

    fun applyPin(rawPin: String) {
        val cleaned = rawPin.trim()
        viewModelScope.launch {
            lanServerManager.updatePin(cleaned)
            feedbackFlow.value = if (cleaned.isEmpty()) {
                "PIN removido. Acesso aberto na rede local." to false
            } else {
                "PIN atualizado imediatamente para novas conexões." to false
            }
        }
    }

    fun removePin() {
        applyPin("")
    }

    fun importFileFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyFlow.value = true
            try {
                val saved = withContext(Dispatchers.IO) {
                    val displayName = resolveSafeDisplayName(context, uri)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        fileStorage.saveFile(displayName, stream)
                    } ?: throw IOException("Não foi possível ler o arquivo selecionado.")
                }
                filesFlow.value = withContext(Dispatchers.IO) { fileStorage.listFiles() }
                lanServerManager.notifyFilesChanged()
                feedbackFlow.value = "Arquivo adicionado ao Hub: ${saved.name}" to false
            } catch (error: Throwable) {
                feedbackFlow.value = (error.message ?: "Falha ao adicionar arquivo.") to true
            } finally {
                busyFlow.value = false
            }
        }
    }

    fun exportFileToUri(context: Context, fileName: String, destinationUri: Uri) {
        viewModelScope.launch {
            busyFlow.value = true
            try {
                withContext(Dispatchers.IO) {
                    val source = fileStorage.resolveReadableFile(fileName)
                        ?: throw IOException("Arquivo não encontrado no Hub.")
                    context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                        source.inputStream().use { input ->
                            input.copyTo(out, bufferSize = 16 * 1024)
                        }
                        out.flush()
                    } ?: throw IOException("Não foi possível gravar no destino escolhido.")
                }
                feedbackFlow.value = "Cópia salva com sucesso: $fileName" to false
            } catch (error: Throwable) {
                feedbackFlow.value = (error.message ?: "Falha ao salvar cópia.") to true
            } finally {
                busyFlow.value = false
            }
        }
    }

    fun deleteFile(fileName: String) {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                fileStorage.deleteFile(fileName)
            }
            if (deleted) {
                filesFlow.value = withContext(Dispatchers.IO) { fileStorage.listFiles() }
                lanServerManager.notifyFilesChanged()
                feedbackFlow.value = "Arquivo excluído: $fileName" to false
            } else {
                feedbackFlow.value = "Não foi possível excluir $fileName." to true
            }
        }
    }

    fun showFeedback(message: String, isError: Boolean = false) {
        feedbackFlow.value = message to isError
    }

    fun dismissFeedback() {
        feedbackFlow.value = null
    }

    private fun resolveSafeDisplayName(context: Context, uri: Uri): String {
        var rawName: String? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        rawName = cursor.getString(index)
                    }
                }
            }
        }

        val candidate = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace("..", "_")
            ?.trim()
            ?.take(160)
            .orEmpty()

        return if (candidate.isNotBlank() && candidate != ".") {
            candidate
        } else {
            "arquivo-${System.currentTimeMillis()}.bin"
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return DevicesViewModel(
                        localSettings = container.localSettings,
                        fileStorage = container.fileTransferStorage,
                        lanServerManager = container.lanServerManager,
                    ) as T
                }
            }
    }
}
