package com.luizk.navigator.ui.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.core.fs.OpFailure
import com.luizk.navigator.core.trash.TrashEntry
import com.luizk.navigator.core.trash.TrashOpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface TrashDialog {
    /** Borrado definitivo de los elementos elegidos. */
    data class DeleteForever(val entries: List<TrashEntry>) : TrashDialog

    /** Vaciar todo. */
    data class Empty(val entries: List<TrashEntry>) : TrashDialog
}

sealed interface TrashMessage {
    data class Restored(val count: Int) : TrashMessage
    data class Deleted(val count: Int) : TrashMessage
    data class Failed(val failures: List<OpFailure>) : TrashMessage
}

data class TrashUiState(
    val entries: List<TrashEntry> = emptyList(),
    val loading: Boolean = true,
    val selection: Set<String> = emptySet(),
    val dialog: TrashDialog? = null,
    val busy: Boolean = false,
) {
    val totalBytes: Long get() = entries.sumOf { it.bytes }
    val selected: List<TrashEntry> get() = entries.filter { it.id in selection }
}

class TrashViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state.asStateFlow()

    private val _messages = Channel<TrashMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val entries = withContext(Dispatchers.IO) { runCatching { container.trash.list() }.getOrDefault(emptyList()) }
            _state.update { s ->
                s.copy(entries = entries, loading = false, selection = s.selection.filter { id -> entries.any { it.id == id } }.toSet())
            }
        }
    }

    fun toggle(entry: TrashEntry) = _state.update {
        it.copy(selection = if (entry.id in it.selection) it.selection - entry.id else it.selection + entry.id)
    }

    fun selectAll() = _state.update { s -> s.copy(selection = s.entries.map { it.id }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    /** Restaurar no destruye nada, así que no pide confirmación. */
    fun restoreSelected() {
        val ids = _state.value.selection.toList()
        if (ids.isEmpty()) return
        run({ container.trash.restore(ids) }) { TrashMessage.Restored(it.done.size) }
    }

    fun askDeleteSelected() {
        val selected = _state.value.selected
        if (selected.isNotEmpty()) _state.update { it.copy(dialog = TrashDialog.DeleteForever(selected)) }
    }

    fun askEmpty() {
        val entries = _state.value.entries
        if (entries.isNotEmpty()) _state.update { it.copy(dialog = TrashDialog.Empty(entries)) }
    }

    fun dismissDialog() = _state.update { it.copy(dialog = null) }

    fun confirmDialog() {
        when (val d = _state.value.dialog) {
            is TrashDialog.DeleteForever -> {
                val ids = d.entries.map { it.id }
                run({ container.trash.delete(ids) }) { TrashMessage.Deleted(it.done.size) }
            }
            is TrashDialog.Empty -> run({ container.trash.empty() }) { TrashMessage.Deleted(it.done.size) }
            null -> Unit
        }
        _state.update { it.copy(dialog = null) }
    }

    private fun run(op: suspend () -> TrashOpResult, success: (TrashOpResult) -> TrashMessage) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result = withContext(Dispatchers.IO) { op() }
            if (result.done.isNotEmpty()) container.scan.markStale()
            _state.update { it.copy(busy = false, selection = emptySet()) }
            _messages.send(if (result.allOk) success(result) else TrashMessage.Failed(result.failures))
            load()
        }
    }
}
