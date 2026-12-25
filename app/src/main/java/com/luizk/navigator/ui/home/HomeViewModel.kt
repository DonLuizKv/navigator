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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    /** Se llama al volver a la pantalla: los permisos se conceden fuera de la app. */
    fun refresh() {
        _permissions.value = container.permissions.current()
        viewModelScope.launch { _storage.value = container.storage.read() }
    }

    fun cancelScan() = container.scan.cancel()
}
