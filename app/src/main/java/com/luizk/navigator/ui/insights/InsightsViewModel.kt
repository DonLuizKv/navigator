package com.luizk.navigator.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luizk.navigator.AppContainer
import com.luizk.navigator.core.analysis.AnalysisResult
import com.luizk.navigator.core.analysis.Analyzer
import com.luizk.navigator.core.analysis.Breakdown
import com.luizk.navigator.core.analysis.DuplicateFinder
import com.luizk.navigator.core.analysis.DuplicateGroup
import com.luizk.navigator.core.analysis.DuplicateProgress
import com.luizk.navigator.core.analysis.DuplicateResult
import com.luizk.navigator.core.analysis.FileRef
import com.luizk.navigator.core.analysis.SpaceBreakdown
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.OpFailure
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.analysis.FolderRef
import com.luizk.navigator.shizuku.ShizukuStatus
import com.luizk.navigator.core.scan.ScanNode
import com.luizk.navigator.data.AppUsage
import com.luizk.navigator.data.StoragePaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DuplicatesUi {
    data class Idle(val minSize: Long = 1_000_000) : DuplicatesUi
    data class Running(val minSize: Long, val progress: DuplicateProgress?) : DuplicatesUi
    data class Done(val minSize: Long, val result: DuplicateResult, val selection: Set<String> = emptySet()) : DuplicatesUi {
        val selectedFiles: List<FileRef> get() = result.groups.flatMap { g -> g.files.filter { it.path in selection } }

        /** true si en algún grupo se marcaron todas las copias. */
        val removesAllCopies: Boolean get() = result.groups.any { g -> g.files.all { it.path in selection } }
    }
}

sealed interface AppsUi {
    data object NotLoaded : AppsUi
    data object Loading : AppsUi
    data object NoPermission : AppsUi
    data class Loaded(val apps: List<AppUsage>) : AppsUi
}

/** Limpieza de cachés de apps (Android/data/<paquete>/cache). Nada viene marcado. */
sealed interface CacheDialog {
    data class Pick(val selection: Set<String> = emptySet()) : CacheDialog
    data class Confirm(val caches: List<FolderRef>, val permanent: Boolean) : CacheDialog
}

sealed interface InsightsMessage {
    data class Deleted(val count: Int) : InsightsMessage
    data class Trashed(val count: Int) : InsightsMessage
    data class Failed(val failures: List<OpFailure>) : InsightsMessage
}

data class InsightsUiState(
    val hasScan: Boolean = false,
    val analyzing: Boolean = true,
    val analysis: AnalysisResult? = null,
    val usageAccess: Boolean = false,
    /** null sin acceso al uso o si Android no dio las cifras. */
    val breakdown: Breakdown? = null,
    val duplicates: DuplicatesUi = DuplicatesUi.Idle(),
    val confirmTrash: List<FileRef>? = null,
    val apps: AppsUi = AppsUi.NotLoaded,
    val stale: Boolean = false,
    /** Shizuku conectado: se puede limpiar en Android/data. */
    val zoneWritable: Boolean = false,
    val appLabels: Map<String, String> = emptyMap(),
    val cacheDialog: CacheDialog? = null,
    val cacheBusy: Boolean = false,
)

class InsightsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(InsightsUiState())
    val state: StateFlow<InsightsUiState> = _state.asStateFlow()

    private val _messages = Channel<InsightsMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var duplicatesJob: Job? = null

    init {
        viewModelScope.launch {
            container.scan.lastResult.collect { result ->
                if (result == null) {
                    _state.update { it.copy(hasScan = false, analyzing = false, analysis = null) }
                } else {
                    _state.update { it.copy(hasScan = true, analyzing = true) }
                    val analysis = withContext(Dispatchers.Default) { Analyzer.analyze(result.root) }
                    _state.update { it.copy(analyzing = false, analysis = analysis) }
                    refreshBreakdown()
                }
            }
        }
        viewModelScope.launch {
            container.scan.stale.collect { stale -> _state.update { it.copy(stale = stale) } }
        }
        viewModelScope.launch {
            container.shizuku.status.collect { s -> _state.update { it.copy(zoneWritable = s == ShizukuStatus.READY) } }
        }
        viewModelScope.launch {
            val labels = withContext(Dispatchers.IO) { runCatching { container.installedApps.labels() }.getOrDefault(emptyMap()) }
            _state.update { it.copy(appLabels = labels) }
        }
    }

    /** Se llama al volver a la pantalla: el acceso al uso se concede fuera de la app. */
    fun refreshPermissions() {
        val granted = container.permissions.current().usageAccess
        val changed = granted != _state.value.usageAccess
        _state.update { it.copy(usageAccess = granted, apps = if (changed) AppsUi.NotLoaded else it.apps) }
        if (changed) refreshBreakdown()
    }

    private fun refreshBreakdown() {
        val scanned = container.scan.lastResult.value?.allocatedBytes ?: return
        viewModelScope.launch {
            val stats = if (_state.value.usageAccess) container.appStorage.systemStats() else null
            val storage = container.storage.read()
            _state.update {
                it.copy(breakdown = stats?.let { s -> SpaceBreakdown.compute(storage.usedBytes, scanned, s) })
            }
        }
    }

    // ---------- apps ----------

    fun loadApps() {
        val s = _state.value
        if (s.apps is AppsUi.Loading || s.apps is AppsUi.Loaded) return
        if (!s.usageAccess) {
            _state.update { it.copy(apps = AppsUi.NoPermission) }
            return
        }
        _state.update { it.copy(apps = AppsUi.Loading) }
        viewModelScope.launch {
            val apps = container.appStorage.apps()
            _state.update { it.copy(apps = apps?.let { a -> AppsUi.Loaded(a) } ?: AppsUi.NoPermission) }
        }
    }

    // ---------- duplicados ----------

    fun setMinSize(bytes: Long) {
        if (_state.value.duplicates is DuplicatesUi.Running) return
        _state.update { it.copy(duplicates = DuplicatesUi.Idle(bytes)) }
    }

    fun findDuplicates() {
        val root = container.scan.lastResult.value?.root ?: return
        val minSize = when (val d = _state.value.duplicates) {
            is DuplicatesUi.Idle -> d.minSize
            is DuplicatesUi.Done -> d.minSize
            is DuplicatesUi.Running -> return
        }
        _state.update { it.copy(duplicates = DuplicatesUi.Running(minSize, null)) }
        duplicatesJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    DuplicateFinder().find(candidates(root), minSize) { p ->
                        // Limita las actualizaciones de la interfaz a una cada 25 archivos.
                        if (p.done == p.total || p.done % 25 == 0) {
                            _state.update { s -> s.copy(duplicates = DuplicatesUi.Running(minSize, p)) }
                        }
                    }
                }
                _state.update { it.copy(duplicates = DuplicatesUi.Done(minSize, result)) }
            } catch (e: CancellationException) {
                _state.update { it.copy(duplicates = DuplicatesUi.Idle(minSize)) }
                throw e
            }
        }
    }

    fun cancelDuplicates() {
        duplicatesJob?.cancel()
    }

    /**
     * Archivos que se pueden comparar: se excluyen Android/data y obb (Navigator no puede leer su
     * contenido ni modificarlo) y la papelera.
     */
    private fun candidates(root: ScanNode): List<FileRef> {
        val out = ArrayList<FileRef>()
        val pending = ArrayDeque<ScanNode>().apply { addLast(root) }
        while (pending.isNotEmpty()) {
            val dir = pending.removeLast()
            for (c in dir.children) {
                when (c.type) {
                    EntryType.DIRECTORY -> {
                        val p = c.path
                        if (!container.isReadOnly(p) && p != StoragePaths.trashPath) pending.addLast(c)
                    }
                    EntryType.FILE -> out += FileRef(c.path, c.size, c.allocated, c.lastModified)
                    else -> Unit
                }
            }
        }
        return out
    }

    fun toggleDuplicate(file: FileRef) = _state.update { s ->
        val d = s.duplicates as? DuplicatesUi.Done ?: return@update s
        val sel = if (file.path in d.selection) d.selection - file.path else d.selection + file.path
        s.copy(duplicates = d.copy(selection = sel))
    }

    fun askTrashDuplicates() {
        val d = _state.value.duplicates as? DuplicatesUi.Done ?: return
        if (d.selection.isEmpty() || d.removesAllCopies) return
        _state.update { it.copy(confirmTrash = d.selectedFiles) }
    }

    fun dismissTrash() = _state.update { it.copy(confirmTrash = null) }

    fun confirmTrash() {
        val files = _state.value.confirmTrash ?: return
        _state.update { it.copy(confirmTrash = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { container.trash.moveToTrash(files.map { it.path }) }
            if (r.trashed.isNotEmpty()) container.scan.markStale()
            val moved = r.trashed.mapNotNull { it.originalPath }.toSet()
            _state.update { s ->
                val d = s.duplicates as? DuplicatesUi.Done ?: return@update s
                val groups: List<DuplicateGroup> = d.result.groups
                    .map { g -> g.copy(files = g.files.filterNot { it.path in moved }) }
                    .filter { it.files.size > 1 }
                s.copy(duplicates = d.copy(result = d.result.copy(groups = groups), selection = d.selection - moved))
            }
            _messages.send(if (r.failures.isEmpty()) InsightsMessage.Trashed(r.trashed.size) else InsightsMessage.Failed(r.failures))
        }
    }

    // ---------- cachés de apps ----------

    fun openCacheCleaner() {
        if (!_state.value.zoneWritable) return
        _state.update { it.copy(cacheDialog = CacheDialog.Pick()) }
    }

    fun toggleCache(path: String) = _state.update { s ->
        val d = s.cacheDialog as? CacheDialog.Pick ?: return@update s
        s.copy(cacheDialog = d.copy(selection = if (path in d.selection) d.selection - path else d.selection + path))
    }

    fun selectAllCaches() = _state.update { s ->
        val d = s.cacheDialog as? CacheDialog.Pick ?: return@update s
        s.copy(cacheDialog = d.copy(selection = s.analysis?.appCaches.orEmpty().map { it.path }.toSet()))
    }

    fun reviewCaches() {
        val s = _state.value
        val d = s.cacheDialog as? CacheDialog.Pick ?: return
        val chosen = s.analysis?.appCaches.orEmpty().filter { it.path in d.selection }
        if (chosen.isNotEmpty()) _state.update { it.copy(cacheDialog = CacheDialog.Confirm(chosen, permanent = false)) }
    }

    fun dismissCacheDialog() = _state.update { it.copy(cacheDialog = null) }

    fun confirmCaches() {
        val d = _state.value.cacheDialog as? CacheDialog.Confirm ?: return
        _state.update { it.copy(cacheDialog = null, cacheBusy = true) }
        viewModelScope.launch {
            val paths = d.caches.map { it.path }
            val done: Set<String>
            var crossVolume: List<FolderRef> = emptyList()
            if (d.permanent) {
                val r = withContext(Dispatchers.IO) { container.deleteInZones(paths) }
                done = r.done.map { it.first }.toSet()
                _messages.send(if (r.allOk) InsightsMessage.Deleted(done.size) else InsightsMessage.Failed(r.failures))
            } else {
                val r = withContext(Dispatchers.IO) { container.trash.moveToTrash(paths) }
                done = r.trashed.mapNotNull { it.originalPath }.toSet()
                val cross = r.failures.filter { it.reason == OpFailureReason.CROSS_VOLUME }.map { it.path }.toSet()
                crossVolume = d.caches.filter { it.path in cross }
                val other = r.failures.filterNot { it.path in cross }
                when {
                    other.isNotEmpty() -> _messages.send(InsightsMessage.Failed(other))
                    done.isNotEmpty() -> _messages.send(InsightsMessage.Trashed(done.size))
                }
            }
            if (done.isNotEmpty()) container.scan.markStale()
            _state.update { s ->
                s.copy(
                    cacheBusy = false,
                    analysis = s.analysis?.copy(appCaches = s.analysis.appCaches.filterNot { it.path in done }),
                    cacheDialog = if (crossVolume.isNotEmpty()) CacheDialog.Confirm(crossVolume, permanent = true) else null,
                )
            }
        }
    }
}
