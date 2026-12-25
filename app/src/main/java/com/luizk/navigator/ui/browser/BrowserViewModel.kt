@file:OptIn(FlowPreview::class)

package com.luizk.navigator.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.core.browse.BrowserItem
import com.luizk.navigator.core.browse.NameSearch
import com.luizk.navigator.core.browse.SortField
import com.luizk.navigator.core.browse.SortOrder
import com.luizk.navigator.core.browse.Sorting
import com.luizk.navigator.core.fs.DiskUsage
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileOperations
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import com.luizk.navigator.core.fs.OpFailure
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.fs.OpResult
import com.luizk.navigator.core.fs.Protection
import com.luizk.navigator.core.fs.Usage
import com.luizk.navigator.core.scan.ScanNode
import com.luizk.navigator.core.scan.findDescendant
import com.luizk.navigator.data.StoragePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Acción que espera confirmación tras una advertencia. */
sealed interface PendingAction {
    data class Rename(val path: String, val newName: String) : PendingAction
    data class Move(val paths: List<String>, val target: String) : PendingAction
    data class Trash(val paths: List<String>) : PendingAction
    data class Delete(val paths: List<String>) : PendingAction
}

sealed interface BrowserDialog {
    data class Rename(val item: BrowserItem, val error: OpFailureReason? = null) : BrowserDialog
    data class Warn(val protections: List<Protection>, val action: PendingAction) : BrowserDialog

    /** Confirmación de borrado: rutas, tamaño total medido y advertencias. [usage] es null mientras se mide. */
    data class ConfirmTrash(
        val paths: List<String>,
        val usage: Usage? = null,
        val protections: List<Protection> = emptyList(),
        /** Borrado definitivo: Android no permite llevar estos elementos a la papelera. */
        val permanent: Boolean = false,
        /** Alguna ruta está en Android/data u obb. */
        val inZone: Boolean = false,
    ) : BrowserDialog
}

sealed interface BrowserMessage {
    data class Done(val count: Int) : BrowserMessage
    data class Trashed(val count: Int) : BrowserMessage
    data class Deleted(val count: Int) : BrowserMessage
    data class Failed(val failures: List<OpFailure>) : BrowserMessage
    data object CannotOpen : BrowserMessage
    data object ProtectedFile : BrowserMessage
}

data class SearchUi(
    val query: String = "",
    val running: Boolean = false,
    val results: List<BrowserItem> = emptyList(),
    val truncated: Boolean = false,
)

data class BrowserUiState(
    val root: String,
    val path: String,
    val items: List<BrowserItem> = emptyList(),
    val loading: Boolean = true,
    val listingError: ListingFailure? = null,
    val restricted: Boolean = false,
    /** Android/data u obb: se explora con Shizuku, pero no se modifica. */
    val readOnly: Boolean = false,
    /** Se puede enviar a la papelera o borrar aquí (fuera de las zonas, o dentro con Shizuku). */
    val canDelete: Boolean = true,
    val sort: SortOrder = SortOrder(),
    val showHidden: Boolean = true,
    val selection: Set<String> = emptySet(),
    /** Rutas que se están moviendo: el usuario navega hasta el destino. */
    val moving: List<String>? = null,
    /** null cuando no se está buscando. */
    val search: SearchUi? = null,
    val dialog: BrowserDialog? = null,
    val busy: Boolean = false,
    val hasScanSizes: Boolean = false,
    val scanStale: Boolean = false,
) {
    val atRoot: Boolean get() = path == root
    val selecting: Boolean get() = selection.isNotEmpty()
    val selectedItems: List<BrowserItem> get() = items.filter { it.entry.path in selection }
}

class BrowserViewModel(private val container: AppContainer, startPath: String?) : ViewModel() {

    private val root = StoragePaths.primaryRoot
    private val _state = MutableStateFlow(
        BrowserUiState(root = root, path = startPath?.takeIf { it.startsWith(root) } ?: root),
    )
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    private val _messages = Channel<BrowserMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Entradas sin filtrar ni ordenar de la carpeta actual. */
    private var raw: List<BrowserItem> = emptyList()
    private var loadJob: Job? = null

    /** Entradas de la última confirmación de borrado, para volver a medirlas si hace falta. */
    private var pendingEntries: Map<String, FsEntry> = emptyMap()
    private var searchJob: Job? = null
    private val searchQuery = MutableStateFlow("")

    init {
        load()
        viewModelScope.launch {
            container.scan.stale.collect { stale -> _state.update { it.copy(scanStale = stale) } }
        }
        viewModelScope.launch {
            searchQuery.debounce(300).collect { runSearch(it) }
        }
    }

    // ---------- navegación ----------

    fun open(item: BrowserItem) {
        when {
            _state.value.selecting -> toggle(item)
            item.isDirectory -> navigate(item.entry.path)
            item.entry.type == EntryType.FILE && container.isReadOnly(item.entry.path) ->
                _messages.trySend(BrowserMessage.ProtectedFile)
            item.entry.type == EntryType.FILE -> {
                if (!container.opener.open(item.entry.path)) _messages.trySend(BrowserMessage.CannotOpen)
            }
            else -> Unit // Enlaces y especiales no se abren: no se siguen enlaces.
        }
    }

    fun navigate(path: String) {
        _state.update { it.copy(path = path, selection = emptySet(), search = null) }
        searchQuery.value = ""
        load()
    }

    /** @return false si ya está en la raíz. */
    fun up(): Boolean {
        val s = _state.value
        if (s.atRoot) return false
        navigate(File(s.path).parent ?: root)
        return true
    }

    fun refresh() = load()

    private fun load() {
        val path = _state.value.path
        loadJob?.cancel()
        _state.update {
            it.copy(
                loading = true,
                listingError = null,
                restricted = false,
                readOnly = container.isReadOnly(path),
                canDelete = container.canDeleteIn(path),
            )
        }
        loadJob = viewModelScope.launch {
            if (container.isRestricted(path)) {
                raw = emptyList()
                _state.update { it.copy(loading = false, restricted = true, items = emptyList()) }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching { container.fileSystem.list(path) }
            }
            result.onSuccess { entries ->
                val node = container.scan.lastResult.value?.root?.findDescendant(path)
                // La papelera se gestiona en su propia pantalla.
                raw = entries.filter { it.path != StoragePaths.trashPath }.map { toItem(it, node) }
                _state.update { it.copy(loading = false, hasScanSizes = node != null) }
                publish()
            }.onFailure { e ->
                raw = emptyList()
                val failure = (e as? ListingException)?.failure ?: ListingFailure.IO_ERROR
                _state.update { it.copy(loading = false, listingError = failure, items = emptyList()) }
            }
        }
    }

    private fun toItem(entry: FsEntry, parentNode: ScanNode?): BrowserItem {
        if (entry.type != EntryType.DIRECTORY) return BrowserItem(entry, entry.allocated, null)
        val child = parentNode?.children?.firstOrNull { it.name == entry.name }
        return BrowserItem(
            entry = entry,
            totalBytes = child?.takeIf { it.problem == null }?.allocated,
            fileCount = child?.takeIf { it.problem == null }?.fileCount,
        )
    }

    private fun publish() {
        val s = _state.value
        val visible = if (s.showHidden) raw else raw.filterNot { it.entry.isHidden }
        _state.update { it.copy(items = Sorting.sort(visible, s.sort)) }
    }

    // ---------- orden y filtros ----------

    fun setSort(field: SortField) {
        _state.update {
            val current = it.sort
            val sort = if (current.field == field) {
                current.copy(descending = !current.descending)
            } else {
                SortOrder(field, descending = field != SortField.NAME)
            }
            it.copy(sort = sort)
        }
        publish()
    }

    fun toggleHidden() {
        _state.update { it.copy(showHidden = !it.showHidden) }
        publish()
    }

    // ---------- selección ----------

    fun toggle(item: BrowserItem) {
        if (_state.value.moving != null) return
        _state.update {
            val path = item.entry.path
            it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path)
        }
    }

    fun selectAll() = _state.update { s -> s.copy(selection = s.items.map { it.entry.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    // ---------- búsqueda ----------

    fun startSearch() = _state.update { it.copy(search = SearchUi(), selection = emptySet()) }

    fun closeSearch() {
        searchJob?.cancel()
        searchQuery.value = ""
        _state.update { it.copy(search = null) }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(search = (it.search ?: SearchUi()).copy(query = query)) }
        searchQuery.value = query
    }

    private fun runSearch(query: String) {
        searchJob?.cancel()
        if (_state.value.search == null) return
        if (query.isBlank()) {
            _state.update { it.copy(search = it.search?.copy(running = false, results = emptyList(), truncated = false)) }
            return
        }
        val from = _state.value.path
        _state.update { it.copy(search = it.search?.copy(running = true)) }
        searchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                NameSearch.search(
                    container.fileSystem,
                    from,
                    query,
                    isRestricted = { container.isRestricted(it) || it == StoragePaths.trashPath },
                )
            }
            val scanRoot = container.scan.lastResult.value?.root
            val items = result.matches.filter { it.path != StoragePaths.trashPath }.map { entry ->
                val node = if (entry.type == EntryType.DIRECTORY) scanRoot?.findDescendant(entry.path) else null
                BrowserItem(entry, if (entry.type == EntryType.DIRECTORY) node?.allocated else entry.allocated, node?.fileCount)
            }
            _state.update {
                it.copy(search = it.search?.copy(running = false, results = Sorting.sort(items, it.sort), truncated = result.truncated))
            }
        }
    }

    // ---------- renombrar ----------

    fun startRename() {
        if (_state.value.readOnly) return
        val item = _state.value.selectedItems.singleOrNull() ?: return
        _state.update { it.copy(dialog = BrowserDialog.Rename(item)) }
    }

    fun confirmRename(newName: String) {
        val dialog = _state.value.dialog as? BrowserDialog.Rename ?: return
        FileOperations.nameProblem(newName.trim())?.let { reason ->
            _state.update { it.copy(dialog = dialog.copy(error = reason)) }
            return
        }
        guard(listOf(dialog.item.entry.path), PendingAction.Rename(dialog.item.entry.path, newName.trim()))
    }

    // ---------- mover ----------

    fun startMove() {
        if (_state.value.readOnly) return
        val paths = _state.value.selection.toList()
        if (paths.isEmpty()) return
        _state.update { it.copy(moving = paths, selection = emptySet()) }
    }

    fun cancelMove() = _state.update { it.copy(moving = null) }

    fun moveHere() {
        val s = _state.value
        val paths = s.moving ?: return
        if (s.readOnly) return
        guard(paths + s.path, PendingAction.Move(paths, s.path))
    }

    // ---------- papelera ----------

    /** Abre la confirmación y mide en segundo plano el tamaño real de lo seleccionado. */
    fun startTrash() {
        val s = _state.value
        if (!s.canDelete) return
        val selected = s.selectedItems.map { it.entry }
        if (selected.isEmpty()) return
        confirmFor(selected, permanent = false)
    }

    private fun confirmFor(selected: List<FsEntry>, permanent: Boolean) {
        pendingEntries = selected.associateBy { it.path }
        val paths = selected.map { it.path }
        val inZone = paths.any(container::isReadOnly)
        _state.update { it.copy(dialog = BrowserDialog.ConfirmTrash(paths, permanent = permanent, inZone = inZone)) }
        viewModelScope.launch {
            val (usage, protections) = withContext(Dispatchers.IO) {
                var bytes = 0L
                var files = 0L
                var unreadable = 0
                for (entry in selected) {
                    val u = DiskUsage.measure(container.fileSystem, entry)
                    bytes += u.bytes
                    files += u.files
                    unreadable += u.unreadable
                }
                Usage(bytes, files, unreadable) to container.protection.classifyAll(paths)
            }
            _state.update { s ->
                val d = s.dialog as? BrowserDialog.ConfirmTrash
                if (d?.paths == paths) s.copy(dialog = d.copy(usage = usage, protections = protections)) else s
            }
        }
    }

    fun confirmTrash() {
        val dialog = _state.value.dialog as? BrowserDialog.ConfirmTrash ?: return
        if (dialog.usage == null) return
        _state.update { it.copy(dialog = null) }
        execute(if (dialog.permanent) PendingAction.Delete(dialog.paths) else PendingAction.Trash(dialog.paths))
    }

    // ---------- confirmaciones ----------

    /** Si alguna ruta pertenece a una app o es una carpeta estándar, pide confirmación. */
    private fun guard(paths: List<String>, action: PendingAction) {
        viewModelScope.launch {
            val protections = withContext(Dispatchers.IO) { container.protection.classifyAll(paths) }
            if (protections.isEmpty()) {
                _state.update { it.copy(dialog = null) }
                execute(action)
            } else {
                _state.update { it.copy(dialog = BrowserDialog.Warn(protections, action)) }
            }
        }
    }

    fun confirmWarning() {
        val dialog = _state.value.dialog as? BrowserDialog.Warn ?: return
        _state.update { it.copy(dialog = null) }
        execute(dialog.action)
    }

    fun dismissDialog() = _state.update { it.copy(dialog = null) }

    private fun execute(action: PendingAction) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            val result: OpResult = withContext(Dispatchers.IO) {
                when (action) {
                    is PendingAction.Rename -> container.fileOps.rename(action.path, action.newName)
                    is PendingAction.Move -> container.fileOps.move(action.paths, action.target)
                    is PendingAction.Trash -> container.trash.moveToTrash(action.paths).let { r ->
                        OpResult(r.trashed.map { it.originalPath.orEmpty() to it.id }, r.failures)
                    }
                    is PendingAction.Delete -> container.deleteInZones(action.paths)
                }
            }
            // Android/data y obb pueden vivir en otro volumen interno: ahí la papelera no puede
            // recibirlos sin copiar. Se ofrece el borrado definitivo, con su propia confirmación.
            val crossVolume = if (action is PendingAction.Trash) {
                result.failures.filter { it.reason == OpFailureReason.CROSS_VOLUME && container.isReadOnly(it.path) }
            } else {
                emptyList()
            }
            val reported = result.copy(failures = result.failures - crossVolume.toSet())
            if (result.done.isNotEmpty()) container.scan.markStale()
            _state.update {
                it.copy(
                    busy = false,
                    selection = emptySet(),
                    moving = if (action is PendingAction.Move) null else it.moving,
                )
            }
            val message = when {
                !reported.allOk -> BrowserMessage.Failed(reported.failures)
                reported.done.isEmpty() -> null
                action is PendingAction.Trash -> BrowserMessage.Trashed(reported.done.size)
                action is PendingAction.Delete -> BrowserMessage.Deleted(reported.done.size)
                else -> BrowserMessage.Done(reported.done.size)
            }
            message?.let { _messages.send(it) }
            if (crossVolume.isNotEmpty()) {
                val entries = crossVolume.mapNotNull { pendingEntries[it.path] }
                if (entries.isNotEmpty()) confirmFor(entries, permanent = true)
            }
            load()
        }
    }
}
