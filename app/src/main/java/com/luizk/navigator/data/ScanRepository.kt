package com.luizk.navigator.data

import com.luizk.navigator.core.scan.ScanProgress
import com.luizk.navigator.core.scan.ScanResult
import com.luizk.navigator.core.scan.Scanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val progress: ScanProgress) : ScanState
    data class Done(val result: ScanResult) : ScanState
    data object Cancelled : ScanState
    data class Failed(val message: String) : ScanState
}

/**
 * Dueño del escaneo en curso. Vive en el ámbito de la aplicación, así que el escaneo
 * sigue aunque se cierre la pantalla; [com.luizk.navigator.service.ScanService] mantiene
 * vivo el proceso mientras tanto.
 */
class ScanRepository(
    private val scope: CoroutineScope,
    private val scanner: Scanner,
    private val rootPath: () -> String,
) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    /** Último escaneo completo; se conserva aunque uno nuevo se cancele. */
    private val _lastResult = MutableStateFlow<ScanResult?>(null)
    val lastResult: StateFlow<ScanResult?> = _lastResult.asStateFlow()

    private var job: Job? = null

    /** true si se movió o renombró algo después del último escaneo completo. */
    private val _stale = MutableStateFlow(false)
    val stale: StateFlow<Boolean> = _stale.asStateFlow()

    fun markStale() {
        if (_lastResult.value != null) _stale.value = true
    }

    val isRunning: Boolean get() = job?.isActive == true

    fun start() {
        if (isRunning) return
        _state.value = ScanState.Running(ScanProgress.Empty)
        job = scope.launch(Dispatchers.IO) {
            try {
                val result = scanner.scan(rootPath()) { _state.value = ScanState.Running(it) }
                _lastResult.value = result
                _stale.value = false
                _state.value = ScanState.Done(result)
            } catch (e: CancellationException) {
                _state.value = ScanState.Cancelled
                throw e
            } catch (e: Exception) {
                _state.value = ScanState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}
