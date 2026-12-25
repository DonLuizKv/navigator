@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.R
import com.luizk.navigator.core.browse.BrowserItem
import com.luizk.navigator.core.browse.SortField
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.ListingFailure
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.fs.Protection
import com.luizk.navigator.ui.components.Badge
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BrowserScreen(viewModel: BrowserViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = when (message) {
                is BrowserMessage.Done -> if (message.count == 0) null else {
                    resources.getQuantityString(R.plurals.browser_done, message.count, message.count)
                }
                is BrowserMessage.Failed -> {
                    val first = message.failures.first()
                    resources.getString(
                        R.string.browser_failed,
                        message.failures.size,
                        File(first.path).name,
                        resources.getString(reasonText(first.reason)),
                    )
                }
                is BrowserMessage.Trashed -> resources.getQuantityString(R.plurals.browser_trashed, message.count, message.count)
                is BrowserMessage.Deleted -> resources.getQuantityString(R.plurals.trash_deleted, message.count, message.count)
                BrowserMessage.CannotOpen -> resources.getString(R.string.browser_cannot_open)
                BrowserMessage.ProtectedFile -> resources.getString(R.string.browser_protected_file)
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }

    BackHandler {
        when {
            state.search != null -> viewModel.closeSearch()
            state.selecting -> viewModel.clearSelection()
            !viewModel.up() -> onBack()
        }
    }

    Scaffold(
        topBar = {
            when {
                state.search != null -> SearchBar(state.search!!.query, viewModel::setQuery, viewModel::closeSearch)
                state.selecting -> SelectionBar(state, viewModel)
                else -> NormalBar(state, viewModel, onBack)
            }
        },
        bottomBar = {
            state.moving?.let { moving ->
                MoveBar(
                    moving.size,
                    onCancel = viewModel::cancelMove,
                    onMoveHere = viewModel::moveHere,
                    enabled = !state.busy,
                    canMoveHere = !state.readOnly,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.loading || state.busy || state.search?.running == true) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.navColors.accentSolid,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            SizeNotice(state)

            val search = state.search
            when {
                search != null -> SearchResults(search, state, viewModel)
                state.restricted -> CenterNote(stringResource(R.string.browser_restricted))
                state.listingError != null -> CenterNote(
                    stringResource(
                        if (state.listingError == ListingFailure.DENIED) R.string.browser_denied else R.string.browser_read_error,
                    ),
                )
                !state.loading && state.items.isEmpty() -> CenterNote(stringResource(R.string.results_empty))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.items, key = { it.entry.path }) { item ->
                        ItemRow(
                            item = item,
                            selected = item.entry.path in state.selection,
                            dimmed = state.moving?.contains(item.entry.path) == true,
                            subtitlePath = null,
                            onClick = { viewModel.open(item) },
                            onLongClick = { viewModel.toggle(item) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }

    when (val dialog = state.dialog) {
        is BrowserDialog.Rename -> RenameDialog(dialog, viewModel::confirmRename, viewModel::dismissDialog)
        is BrowserDialog.Warn -> WarnDialog(dialog, viewModel::confirmWarning, viewModel::dismissDialog)
        is BrowserDialog.ConfirmTrash -> ConfirmTrashDialog(dialog, state.root, viewModel::confirmTrash, viewModel::dismissDialog)
        null -> Unit
    }
}

// ---------- barras ----------

@Composable
private fun NormalBar(state: BrowserUiState, viewModel: BrowserViewModel, onBack: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Column {
                Text(
                    if (state.atRoot) stringResource(R.string.results_root) else File(state.path).name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    relativePath(state.path, state.root),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = { if (!viewModel.up()) onBack() }) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
            }
        },
        actions = {
            IconButton(onClick = viewModel::startSearch) {
                Icon(painterResource(R.drawable.ic_search), stringResource(R.string.browser_search))
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_sort), stringResource(R.string.browser_sort))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    listOf(
                        SortField.SIZE to R.string.sort_size,
                        SortField.NAME to R.string.sort_name,
                        SortField.DATE to R.string.sort_date,
                    ).forEach { (field, label) ->
                        val active = state.sort.field == field
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            onClick = { viewModel.setSort(field) },
                            trailingIcon = {
                                if (active) {
                                    Icon(
                                        painterResource(if (state.sort.descending) R.drawable.ic_arrow_downward else R.drawable.ic_arrow_upward),
                                        contentDescription = stringResource(
                                            if (state.sort.descending) R.string.sort_descending else R.string.sort_ascending,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_show_hidden)) },
                        onClick = viewModel::toggleHidden,
                        trailingIcon = { Checkbox(checked = state.showHidden, onCheckedChange = null) },
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun SelectionBar(state: BrowserUiState, viewModel: BrowserViewModel) {
    val selected = state.selectedItems
    val known = selected.mapNotNull { it.totalBytes }
    TopAppBar(
        title = {
            Column {
                Text(
                    pluralStringResource(R.plurals.browser_selected, state.selection.size, state.selection.size),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (known.isNotEmpty()) {
                    Text(
                        if (known.size == selected.size) {
                            formatBytes(known.sum())
                        } else {
                            stringResource(R.string.browser_at_least, formatBytes(known.sum()))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = viewModel::clearSelection) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_cancel))
            }
        },
        actions = {
            IconButton(onClick = viewModel::selectAll) {
                Icon(painterResource(R.drawable.ic_select_all), stringResource(R.string.browser_select_all))
            }
            if (state.selection.size == 1 && !state.readOnly) {
                IconButton(onClick = viewModel::startRename) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.browser_rename))
                }
            }
            if (!state.readOnly) {
                IconButton(onClick = viewModel::startMove) {
                    Icon(painterResource(R.drawable.ic_drive_file_move), stringResource(R.string.browser_move))
                }
            }
            if (state.canDelete) {
                IconButton(onClick = viewModel::startTrash) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.browser_trash))
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        title = {
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.browser_search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun MoveBar(count: Int, onCancel: () -> Unit, onMoveHere: () -> Unit, enabled: Boolean, canMoveHere: Boolean) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            Text(
                pluralStringResource(R.plurals.browser_moving, count, count),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onCancel, enabled = enabled) { Text(stringResource(R.string.action_cancel)) }
                PrimaryButton(stringResource(R.string.browser_move_here), onMoveHere, enabled = enabled && canMoveHere)
            }
        }
    }
}

// ---------- contenido ----------

@Composable
private fun SizeNotice(state: BrowserUiState) {
    val text = when {
        state.readOnly && state.search == null && state.canDelete -> stringResource(R.string.browser_zone_writable)
        state.readOnly && state.search == null -> stringResource(R.string.browser_read_only)
        state.search != null || state.restricted || state.listingError != null -> null
        state.scanStale -> stringResource(R.string.browser_sizes_stale)
        !state.hasScanSizes -> stringResource(R.string.browser_sizes_missing)
        else -> null
    } ?: return
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SearchResults(search: SearchUi, state: BrowserUiState, viewModel: BrowserViewModel) {
    when {
        search.query.isBlank() -> CenterNote(stringResource(R.string.browser_search_intro))
        !search.running && search.results.isEmpty() -> CenterNote(stringResource(R.string.browser_search_empty))
        else -> LazyColumn(Modifier.fillMaxSize()) {
            if (search.truncated) {
                item {
                    Text(
                        pluralStringResource(R.plurals.browser_search_truncated, search.results.size, search.results.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(search.results, key = { it.entry.path }) { item ->
                ItemRow(
                    item = item,
                    selected = false,
                    dimmed = false,
                    subtitlePath = relativePath(File(item.entry.path).parent ?: state.root, state.root),
                    onClick = {
                        if (item.isDirectory) viewModel.navigate(item.entry.path) else viewModel.open(item)
                    },
                    onLongClick = null,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(
    item: BrowserItem,
    selected: Boolean,
    dimmed: Boolean,
    subtitlePath: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val entry = item.entry
    val icon = when {
        selected -> R.drawable.ic_check_circle
        entry.type == EntryType.SYMLINK -> R.drawable.ic_link
        item.isDirectory -> R.drawable.ic_folder
        else -> R.drawable.ic_draft
    }
    val alpha = if (dimmed) 0.45f else 1f
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = (if (selected || item.isDirectory) MaterialTheme.navColors.accentText else MaterialTheme.colorScheme.onSurfaceVariant)
                .copy(alpha = alpha),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    subtitlePath ?: details(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.isHidden) Badge(stringResource(R.string.badge_hidden))
                if (entry.type == EntryType.SYMLINK) Badge(stringResource(R.string.badge_symlink))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(item.totalBytes?.let { formatBytes(it) } ?: "—", style = MaterialTheme.figures)
    }
}

@Composable
private fun details(item: BrowserItem): String {
    val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.forLanguageTag("es"))
        .format(Date(item.entry.lastModified))
    val count = item.fileCount
    return if (item.isDirectory && count != null) {
        val files = pluralStringResource(
            R.plurals.results_file_count,
            count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            formatCount(count),
        )
        "$date · $files"
    } else {
        date
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(24.dp),
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------- diálogos ----------

@Composable
private fun RenameDialog(dialog: BrowserDialog.Rename, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    val original = dialog.item.entry.name
    var value by remember(original) {
        // Selecciona el nombre sin la extensión, como hacen los exploradores de archivos.
        val dot = original.lastIndexOf('.').takeIf { it > 0 && !dialog.item.isDirectory } ?: original.length
        mutableStateOf(TextFieldValue(original, TextRange(0, dot)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_rename)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                isError = dialog.error != null,
                supportingText = dialog.error?.let { { Text(stringResource(reasonText(it))) } },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.text) }) { Text(stringResource(R.string.browser_rename)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun WarnDialog(dialog: BrowserDialog.Warn, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
        title = { Text(stringResource(R.string.warn_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dialog.protections.forEach { p ->
                    Text(
                        when (p) {
                            is Protection.AppFolder -> stringResource(R.string.warn_app_folder, p.label, p.packageName)
                            is Protection.SystemFolder -> stringResource(R.string.warn_system_folder, p.name)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    stringResource(R.string.warn_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.warn_continue), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun ConfirmTrashDialog(
    dialog: BrowserDialog.ConfirmTrash,
    root: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(painterResource(if (dialog.permanent) R.drawable.ic_delete_forever else R.drawable.ic_delete), contentDescription = null)
        },
        title = {
            Text(
                pluralStringResource(
                    if (dialog.permanent) R.plurals.trash_delete_title else R.plurals.trash_confirm_title,
                    dialog.paths.size,
                    dialog.paths.size,
                ),
            )
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    val usage = dialog.usage
                    Text(
                        if (usage == null) {
                            stringResource(R.string.trash_measuring)
                        } else {
                            stringResource(R.string.trash_total, formatBytes(usage.bytes), formatCount(usage.files))
                        },
                        style = MaterialTheme.figures,
                    )
                    if (usage != null && usage.unreadable > 0) {
                        Text(
                            pluralStringResource(R.plurals.trash_unreadable, usage.unreadable, usage.unreadable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                items(dialog.paths) { path ->
                    Text(
                        relativePath(path, root),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                items(dialog.protections) { p ->
                    Text(
                        when (p) {
                            is Protection.AppFolder -> stringResource(R.string.warn_app_folder, p.label, p.packageName)
                            is Protection.SystemFolder -> stringResource(R.string.warn_system_folder, p.name)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (dialog.inZone) {
                    item {
                        Text(
                            stringResource(R.string.zone_delete_warning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item {
                    Text(
                        stringResource(if (dialog.permanent) R.string.zone_permanent_body else R.string.trash_confirm_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (dialog.permanent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = dialog.usage != null) {
                if (dialog.permanent) {
                    Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.trash_confirm_action))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

// ---------- utilidades ----------

private fun relativePath(path: String, root: String): String =
    "/" + path.removePrefix(root).trimStart('/')

private fun reasonText(reason: OpFailureReason): Int = when (reason) {
    OpFailureReason.ALREADY_EXISTS -> R.string.reason_exists
    OpFailureReason.INVALID_NAME -> R.string.reason_invalid_name
    OpFailureReason.INTO_ITSELF -> R.string.reason_into_itself
    OpFailureReason.SAME_LOCATION -> R.string.reason_same_location
    OpFailureReason.NOT_FOUND -> R.string.reason_not_found
    OpFailureReason.DENIED -> R.string.reason_denied
    OpFailureReason.PROTECTED -> R.string.reason_protected
    OpFailureReason.CROSS_VOLUME -> R.string.reason_cross_volume
    OpFailureReason.IO_ERROR -> R.string.reason_io
}
