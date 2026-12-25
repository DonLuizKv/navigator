package com.luizk.navigator.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.core.scan.ScanResult
import com.luizk.navigator.data.PermissionState
import com.luizk.navigator.data.ScanState
import com.luizk.navigator.data.StorageInfo
import com.luizk.navigator.shizuku.ShizukuStatus
import com.luizk.navigator.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val scanState: StateFlow<ScanState> = container.scan.state
    val lastResult: StateFlow<ScanResult?> = container.scan.lastResult
    val updateState: StateFlow<UpdateState> = container.updates.state
    val stale: StateFlow<Boolean> = container.scan.stale
    val shizuku: StateFlow<ShizukuStatus> = container.shizuku.status

    private val _storage = MutableStateFlow<StorageInfo?>(null)
    val storage: StateFlow<StorageInfo?> = _storage.asStateFlow()

    private val _permissions = MutableStateFlow(container.permissions.current())
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    /** Lo que ocupa la papelera de Navigator, o null si aún no se leyó. */
    private val _trashBytes = MutableStateFlow<Long?>(null)
    val trashBytes: StateFlow<Long?> = _trashBytes.asStateFlow()

    /** Se llama al volver a la pantalla: los permisos se conceden fuera de la app. */
    fun refresh() {
        _permissions.value = container.permissions.current()
        container.shizuku.refresh()
        viewModelScope.launch { _storage.value = container.storage.read() }
        viewModelScope.launch {
            _trashBytes.value = withContext(Dispatchers.IO) {
                runCatching { container.trash.list().sumOf { it.bytes } }.getOrNull()
            }
        }
    }

    fun cancelScan() = container.scan.cancel()
}
