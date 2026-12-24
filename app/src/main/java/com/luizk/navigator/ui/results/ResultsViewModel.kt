package com.luizk.navigator.ui.results

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.core.scan.ScanNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Navega por el árbol del último escaneo. [path] va de la raíz a la carpeta actual. */
class ResultsViewModel(container: AppContainer) : ViewModel() {

    private val _path = MutableStateFlow<List<ScanNode>>(emptyList())
    val path: StateFlow<List<ScanNode>> = _path.asStateFlow()

    init {
        viewModelScope.launch {
            container.scan.lastResult.collect { result ->
                _path.value = result?.let { listOf(it.root) } ?: emptyList()
            }
        }
    }

    fun open(node: ScanNode) {
        if (node.isDirectory && node.problem == null && node.children.isNotEmpty()) {
            _path.value = _path.value + node
        }
    }

    /** @return false si ya está en la raíz. */
    fun up(): Boolean {
        val current = _path.value
        if (current.size <= 1) return false
        _path.value = current.dropLast(1)
        return true
    }

    fun jumpTo(index: Int) {
        val current = _path.value
        if (index in current.indices) _path.value = current.take(index + 1)
    }
}
