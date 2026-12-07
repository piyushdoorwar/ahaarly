package com.piyushdoorwar.ahaarly.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.piyushdoorwar.ahaarly.AhaarlyApp
import com.piyushdoorwar.ahaarly.data.backup.BackupPreview
import com.piyushdoorwar.ahaarly.data.backup.InvalidBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class BackupStartup { RESTORING, READY, FAILED }

data class BackupCounts(val entries: Int, val days: Int, val foods: Int, val chats: Int)

data class BackupUiState(
    val busy: Boolean = false,
    val counts: BackupCounts? = null,
    val message: String? = null,
    val failed: Boolean = false,
)

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as AhaarlyApp).container.backup
    private val _startup = MutableStateFlow(BackupStartup.RESTORING)
    val startup = _startup.asStateFlow()
    private val _state = MutableStateFlow(BackupUiState())
    val state = _state.asStateFlow()
    private var preview: BackupPreview? = null

    init { recover() }

    fun recover() {
        val retry = _startup.value == BackupStartup.FAILED
        _startup.value = BackupStartup.RESTORING
        viewModelScope.launch {
            _startup.value = try {
                repository.recover()
                if (retry) _state.value = BackupUiState(message = "Backup restored.")
                BackupStartup.READY
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupStartup.FAILED
            }
        }
    }

    fun export(uri: Uri) = runBackup("Couldn't export the backup.") {
        repository.export(uri)
        _state.value = BackupUiState(message = "Backup exported.")
    }

    fun inspect(uri: Uri) = runBackup("Couldn't read this backup file.") {
        val inspected = repository.inspect(uri)
        preview = inspected
        val data = inspected.data
        val days = (data.entries.map { it.date } + data.messages.map { it.date }).toSet().size
        _state.value = BackupUiState(counts = BackupCounts(data.entries.size, days, data.foods.size, data.conversations.size))
    }

    fun cancelImport() {
        val inspected = preview ?: return
        preview = null
        _state.value = BackupUiState()
        viewModelScope.launch { repository.discard(inspected) }
    }

    fun restore(onRestored: () -> Unit) {
        val inspected = preview ?: return
        runBackup("Couldn't restore the backup.") {
            preview = null
            try {
                repository.restore(inspected)
            } catch (e: Exception) {
                if (repository.hasPendingRestore()) {
                    _startup.value = BackupStartup.FAILED
                    return@runBackup
                }
                throw e
            }
            _state.value = BackupUiState(message = "Backup restored.")
            onRestored()
        }
    }

    private fun runBackup(error: String, work: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = BackupUiState(busy = true)
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidBackup) {
                _state.value = BackupUiState(message = e.message, failed = true)
            } catch (_: Exception) {
                _state.value = BackupUiState(message = error, failed = true)
            }
        }
    }
}
