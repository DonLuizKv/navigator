@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.R
import com.luizk.navigator.core.trash.TrashEntry
import com.luizk.navigator.data.StoragePaths
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TrashScreen(viewModel: TrashViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { m ->
            val text = when (m) {
                is TrashMessage.Restored -> resources.getQuantityString(R.plurals.trash_restored, m.count, m.count)
                is TrashMessage.Deleted -> resources.getQuantityString(R.plurals.trash_deleted, m.count, m.count)
                is TrashMessage.Failed -> resources.getString(
                    R.string.trash_failed,
                    m.failures.size,
                    resources.getString(
                        when (m.failures.first().reason) {
                            com.luizk.navigator.core.fs.OpFailureReason.ALREADY_EXISTS -> R.string.trash_reason_occupied
                            com.luizk.navigator.core.fs.OpFailureReason.NOT_FOUND -> R.string.trash_reason_no_origin
                            com.luizk.navigator.core.fs.OpFailureReason.DENIED -> R.string.trash_reason_denied
                            else -> R.string.reason_io
                        },
                    ),
                )
            }
            snackbar.showSnackbar(text)
        }
    }

    BackHandler(enabled = state.selection.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            val selecting = state.selection.isNotEmpty()
            TopAppBar(
                title = {
                    if (selecting) {
                        Text(pluralStringResource(R.plurals.browser_selected, state.selection.size, state.selection.size))
                    } else {
                        Text(stringResource(R.string.trash_title))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (selecting) viewModel.clearSelection() else onBack() }) {
                        Icon(
                            painterResource(if (selecting) R.drawable.ic_close else R.drawable.ic_arrow_back),
                            stringResource(if (selecting) R.string.action_cancel else R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (selecting) {
                        IconButton(onClick = viewModel::selectAll) {
                            Icon(painterResource(R.drawable.ic_select_all), stringResource(R.string.browser_select_all))
                        }
                        IconButton(onClick = viewModel::restoreSelected, enabled = !state.busy) {
                            Icon(painterResource(R.drawable.ic_restore_from_trash), stringResource(R.string.trash_restore))
                        }
                        IconButton(onClick = viewModel::askDeleteSelected, enabled = !state.busy) {
                            Icon(painterResource(R.drawable.ic_delete_forever), stringResource(R.string.trash_delete_forever))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (selecting) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.loading || state.busy) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.navColors.accentSolid,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(16.dp),
            ) {
                Text(stringResource(R.string.trash_occupies, formatBytes(state.totalBytes)), style = MaterialTheme.figures)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.trash_explainer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.entries.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = viewModel::askEmpty, enabled = !state.busy) {
                        Text(stringResource(R.string.trash_empty_action))
                    }
                }
            }

            if (!state.loading && state.entries.isEmpty()) {
                Text(
                    stringResource(R.string.trash_is_empty),
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.entries, key = { it.id }) { entry ->
                        TrashRow(entry, selected = entry.id in state.selection, onToggle = { viewModel.toggle(entry) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }

    state.dialog?.let { dialog ->
        ConfirmDialog(dialog, onConfirm = viewModel::confirmDialog, onDismiss = viewModel::dismissDialog)
    }
}

@Composable
private fun TrashRow(entry: TrashEntry, selected: Boolean, onToggle: () -> Unit) {
    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("es"))
        .format(Date(entry.deletedAt))
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = selected, onCheckedChange = { onToggle() })
        Icon(
            painterResource(if (entry.isDirectory) R.drawable.ic_folder else R.drawable.ic_draft),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                entry.originalPath?.let { displayPath(it) } ?: stringResource(R.string.trash_no_origin),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
            )
            Text(
                stringResource(R.string.trash_deleted_at, date),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(formatBytes(entry.bytes), style = MaterialTheme.figures, modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun ConfirmDialog(dialog: TrashDialog, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val entries = when (dialog) {
        is TrashDialog.DeleteForever -> dialog.entries
        is TrashDialog.Empty -> dialog.entries
    }
    val bytes = entries.sumOf { it.bytes }
    val files = entries.sumOf { it.files }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_delete_forever), contentDescription = null) },
        title = {
            Text(
                if (dialog is TrashDialog.Empty) {
                    stringResource(R.string.trash_empty_title)
                } else {
                    pluralStringResource(R.plurals.trash_delete_title, entries.size, entries.size)
                },
            )
        },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(
                        stringResource(R.string.trash_total, formatBytes(bytes), formatCount(files)),
                        style = MaterialTheme.figures,
                    )
                }
                items(entries, key = { it.id }) { e ->
                    Text(
                        e.originalPath?.let { displayPath(it) } ?: e.name,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                item {
                    Text(
                        stringResource(R.string.trash_forever_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun displayPath(path: String): String = "/" + path.removePrefix(StoragePaths.primaryRoot).trimStart('/')
