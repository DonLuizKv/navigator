@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.insights

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.R
import com.luizk.navigator.core.analysis.Breakdown
import com.luizk.navigator.core.analysis.Category
import com.luizk.navigator.core.analysis.CategorySummary
import com.luizk.navigator.core.analysis.DuplicateStage
import com.luizk.navigator.core.analysis.FileRef
import com.luizk.navigator.data.AppUsage
import com.luizk.navigator.data.StoragePaths
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.SectionCard
import com.luizk.navigator.ui.components.UsageBar
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import java.io.File

@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel,
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }
    LaunchedEffect(tab, state.usageAccess) { if (tab == 3) viewModel.loadApps() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { m ->
            snackbar.showSnackbar(
                when (m) {
                    is InsightsMessage.Trashed -> resources.getQuantityString(R.plurals.browser_trashed, m.count, m.count)
                    is InsightsMessage.Deleted -> resources.getQuantityString(R.plurals.trash_deleted, m.count, m.count)
                    is InsightsMessage.Failed -> resources.getString(R.string.insights_trash_failed, m.failures.size)
                },
            )
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.insights_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                    listOf(R.string.tab_summary, R.string.tab_large, R.string.tab_duplicates, R.string.tab_apps)
                        .forEachIndexed { i, label ->
                            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label), maxLines = 1) })
                        }
                }
            }
        },
        bottomBar = {
            val d = state.duplicates
            if (tab == 2 && d is DuplicatesUi.Done && d.selection.isNotEmpty()) {
                DuplicateBar(d, onTrash = viewModel::askTrashDuplicates)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.stale && tab != 3) {
                Note(stringResource(R.string.browser_sizes_stale))
            }
            when {
                tab == 3 -> AppsTab(state.apps, onOpenPermissions)
                !state.hasScan -> Note(stringResource(R.string.insights_no_scan))
                state.analyzing || state.analysis == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                tab == 0 -> SummaryTab(state, viewModel, onOpenFolder, onOpenPermissions)
                tab == 1 -> LargeTab(state.analysis!!.largest, onOpenFolder)
                else -> DuplicatesTab(state.duplicates, viewModel, onOpenFolder)
            }
        }
    }

    when (val d = state.cacheDialog) {
        is CacheDialog.Pick -> CachePickDialog(state, d, viewModel)
        is CacheDialog.Confirm -> CacheConfirmDialog(d, state.appLabels, viewModel::confirmCaches, viewModel::dismissCacheDialog)
        null -> Unit
    }

    state.confirmTrash?.let { files ->
        ConfirmTrashDialog(files, onConfirm = viewModel::confirmTrash, onDismiss = viewModel::dismissTrash)
    }
}

// ---------- resumen ----------

@Composable
private fun SummaryTab(state: InsightsUiState, viewModel: InsightsViewModel, onOpenFolder: (String) -> Unit, onOpenPermissions: () -> Unit) {
    val analysis = state.analysis ?: return
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { CacheCard(state, onClean = viewModel::openCacheCleaner, onOpenPermissions = onOpenPermissions) }
        item { BreakdownCard(state.breakdown, state.usageAccess, onOpenPermissions) }
        item {
            Text(stringResource(R.string.insights_categories), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.insights_categories_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(analysis.categories.filter { it.files > 0 }, key = { it.category.name }) { summary ->
            CategoryCard(
                summary = summary,
                total = analysis.totalBytes,
                expanded = expanded == summary.category.name,
                otherFolders = if (summary.category == Category.OTHER) analysis.otherFolders else emptyList(),
                onToggle = { expanded = if (expanded == summary.category.name) null else summary.category.name },
                onOpenFolder = onOpenFolder,
            )
        }
    }
}

@Composable
private fun BreakdownCard(b: Breakdown?, usageAccess: Boolean, onOpenPermissions: () -> Unit) {
    SectionCard {
        Text(stringResource(R.string.insights_breakdown), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        if (b == null) {
            Text(
                stringResource(if (usageAccess) R.string.insights_breakdown_unavailable else R.string.insights_breakdown_needs_usage),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!usageAccess) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenPermissions) { Text(stringResource(R.string.action_review_permissions)) }
            }
            return@SectionCard
        }
        Text(stringResource(R.string.insights_used, formatBytes(b.usedBytes)), style = MaterialTheme.figures)
        Spacer(Modifier.height(12.dp))
        BreakdownRow(stringResource(R.string.insights_seg_scanned), b.scannedBytes, b.usedBytes)
        BreakdownRow(stringResource(R.string.insights_seg_apps), b.appsPrivateBytes, b.usedBytes)
        BreakdownRow(stringResource(R.string.insights_seg_not_scanned), b.sharedNotScannedBytes, b.usedBytes)
        BreakdownRow(stringResource(R.string.insights_seg_system), b.systemBytes, b.usedBytes)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.insights_cache_total, formatBytes(b.appCacheBytes)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.insights_breakdown_source),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BreakdownRow(label: String, bytes: Long?, total: Long) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                bytes?.let { formatBytes(it) } ?: stringResource(R.string.insights_not_available),
                style = MaterialTheme.figures,
            )
        }
        if (bytes != null && total > 0) {
            Spacer(Modifier.height(4.dp))
            UsageBar(bytes.toFloat() / total, height = 6.dp)
        }
    }
}

@Composable
private fun CategoryCard(
    summary: CategorySummary,
    total: Long,
    expanded: Boolean,
    otherFolders: List<com.luizk.navigator.core.analysis.FolderRef>,
    onToggle: () -> Unit,
    onOpenFolder: (String) -> Unit,
) {
    SectionCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(categoryLabel(summary.category)), style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(
                        R.plurals.results_file_count,
                        summary.files.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        formatCount(summary.files),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(formatBytes(summary.bytes), style = MaterialTheme.figures)
            Icon(
                painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        UsageBar(if (total > 0) summary.bytes.toFloat() / total else 0f, height = 6.dp)
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(categoryHint(summary.category)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (otherFolders.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.insights_other_folders), style = MaterialTheme.typography.labelLarge)
                otherFolders.forEach { f ->
                    PathRow(displayPath(f.path), formatBytes(f.bytes), onClick = { onOpenFolder(f.path) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.insights_largest_in_category), style = MaterialTheme.typography.labelLarge)
            summary.largest.forEach { f ->
                PathRow(displayPath(f.path), formatBytes(f.allocated), onClick = { onOpenFolder(parentOf(f.path)) })
            }
        }
    }
}

@Composable
private fun PathRow(path: String, size: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            path,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.MiddleEllipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(size, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------- cachés ----------

@Composable
private fun CacheCard(state: InsightsUiState, onClean: () -> Unit, onOpenPermissions: () -> Unit) {
    val caches = state.analysis?.appCaches.orEmpty()
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        color = MaterialTheme.navColors.accentSolid,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_cleaning_services),
                    contentDescription = null,
                    tint = MaterialTheme.navColors.onAccentSolid,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.cache_card_title).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.navColors.onAccentSolid,
                )
            }
            Spacer(Modifier.height(8.dp))
            val onCard = MaterialTheme.navColors.onAccentSolid
            if (caches.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.cache_card_value, caches.size, caches.size, formatBytes(caches.sumOf { it.bytes })),
                    style = MaterialTheme.typography.headlineMedium,
                    color = onCard,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.cache_card_body), style = MaterialTheme.typography.bodySmall, color = onCard)
            Spacer(Modifier.height(12.dp))
            when {
                !state.zoneWritable -> {
                    Text(stringResource(R.string.cache_card_needs_shizuku), style = MaterialTheme.typography.bodyMedium, color = onCard)
                    TextButton(onClick = onOpenPermissions) { Text(stringResource(R.string.action_review_permissions), color = onCard) }
                }
                caches.isEmpty() -> Text(stringResource(R.string.cache_card_rescan), style = MaterialTheme.typography.bodyMedium, color = onCard)
                else -> androidx.compose.material3.Button(
                    onClick = onClean,
                    enabled = !state.cacheBusy,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.navColors.onAccentSolid,
                        contentColor = MaterialTheme.navColors.accentSolid,
                    ),
                ) { Text(stringResource(R.string.cache_card_action)) }
            }
        }
    }
}

private fun cacheLabel(path: String, labels: Map<String, String>): String {
    val pkg = path.removeSuffix("/cache").substringAfterLast('/')
    return labels[pkg] ?: pkg
}

@Composable
private fun CachePickDialog(state: InsightsUiState, d: CacheDialog.Pick, viewModel: InsightsViewModel) {
    val caches = state.analysis?.appCaches.orEmpty()
    AlertDialog(
        onDismissRequest = viewModel::dismissCacheDialog,
        icon = { Icon(painterResource(R.drawable.ic_cleaning_services), contentDescription = null) },
        title = { Text(stringResource(R.string.cache_pick_title)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (d.selection.isEmpty()) {
                            stringResource(R.string.cache_pick_none)
                        } else {
                            formatBytes(caches.filter { it.path in d.selection }.sumOf { it.bytes })
                        },
                        style = MaterialTheme.figures,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::selectAllCaches) { Text(stringResource(R.string.cache_select_all)) }
                }
                LazyColumn {
                    items(caches, key = { it.path }) { c ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleCache(c.path) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = c.path in d.selection, onCheckedChange = { viewModel.toggleCache(c.path) })
                            Text(
                                cacheLabel(c.path, state.appLabels),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(formatBytes(c.bytes), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::reviewCaches, enabled = d.selection.isNotEmpty()) {
                Text(stringResource(R.string.cache_continue))
            }
        },
        dismissButton = { TextButton(onClick = viewModel::dismissCacheDialog) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun CacheConfirmDialog(d: CacheDialog.Confirm, labels: Map<String, String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(if (d.permanent) R.drawable.ic_delete_forever else R.drawable.ic_delete), contentDescription = null) },
        title = { Text(pluralStringResource(R.plurals.cache_confirm_title, d.caches.size, d.caches.size)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Text(
                        stringResource(R.string.trash_total, formatBytes(d.caches.sumOf { it.bytes }), formatCount(d.caches.sumOf { it.files })),
                        style = MaterialTheme.figures,
                    )
                }
                items(d.caches, key = { it.path }) { c ->
                    Column {
                        Text(cacheLabel(c.path, labels), style = MaterialTheme.typography.bodyMedium)
                        Text(displayPath(c.path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                    }
                }
                item {
                    Text(
                        stringResource(if (d.permanent) R.string.zone_permanent_body else R.string.cache_confirm_trash),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (d.permanent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                if (d.permanent) {
                    Text(stringResource(R.string.trash_delete_forever), color = MaterialTheme.colorScheme.error)
                } else {
                    Text(stringResource(R.string.cache_confirm_action))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

// ---------- grandes ----------

@Composable
private fun LargeTab(files: List<FileRef>, onOpenFolder: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Note(pluralStringResource(R.plurals.insights_large_note, files.size, files.size))
        }
        items(files, key = { it.path }) { f ->
            FileRow(f, onClick = { onOpenFolder(parentOf(f.path)) })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun FileRow(f: FileRef, onClick: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(File(f.path).name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                displayPath(parentOf(f.path)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(formatBytes(f.allocated), style = MaterialTheme.figures)
    }
}

// ---------- duplicados ----------

private val minSizes = listOf(100_000L, 1_000_000L, 10_000_000L)

@Composable
private fun DuplicatesTab(d: DuplicatesUi, viewModel: InsightsViewModel, onOpenFolder: (String) -> Unit) {
    when (d) {
        is DuplicatesUi.Idle -> Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.dup_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.dup_min_size), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                minSizes.forEach { size ->
                    FilterChip(
                        selected = d.minSize == size,
                        onClick = { viewModel.setMinSize(size) },
                        label = { Text(formatBytes(size)) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(stringResource(R.string.dup_find), viewModel::findDuplicates)
        }

        is DuplicatesUi.Running -> Column(Modifier.padding(16.dp)) {
            val p = d.progress
            Text(
                when (p?.stage) {
                    null, DuplicateStage.SIZE -> stringResource(R.string.dup_stage_size)
                    DuplicateStage.PARTIAL -> stringResource(R.string.dup_stage_partial, p.done, p.total)
                    DuplicateStage.FULL -> stringResource(R.string.dup_stage_full, p.done, p.total)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            if (p != null && p.total > 0 && p.stage != DuplicateStage.SIZE) {
                LinearProgressIndicator(
                    progress = { p.done.toFloat() / p.total },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.navColors.accentSolid,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = viewModel::cancelDuplicates) { Text(stringResource(R.string.action_cancel)) }
        }

        is DuplicatesUi.Done -> LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (d.result.groups.isEmpty()) {
                            stringResource(R.string.dup_none)
                        } else {
                            pluralStringResource(R.plurals.dup_summary, d.result.groups.size, d.result.groups.size, formatBytes(d.result.wastedBytes))
                        },
                        style = MaterialTheme.figures,
                    )
                    if (d.result.unreadable > 0) {
                        Text(
                            pluralStringResource(R.plurals.dup_unreadable, d.result.unreadable, d.result.unreadable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(R.string.dup_choose_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = viewModel::findDuplicates) { Text(stringResource(R.string.dup_find_again)) }
                }
            }
            duplicateGroups(d, viewModel, onOpenFolder)
        }
    }
}

private fun LazyListScope.duplicateGroups(d: DuplicatesUi.Done, viewModel: InsightsViewModel, onOpenFolder: (String) -> Unit) {
    d.result.groups.forEach { group ->
        item(key = "g-" + group.hash) {
            Text(
                pluralStringResource(R.plurals.dup_group_header, group.files.size, group.files.size, formatBytes(group.size)),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        items(group.files, key = { "f-" + group.hash + it.path }) { f ->
            FileRow(
                f,
                onClick = { viewModel.toggleDuplicate(f) },
                leading = { Checkbox(checked = f.path in d.selection, onCheckedChange = { viewModel.toggleDuplicate(f) }) },
            )
        }
    }
}

@Composable
private fun DuplicateBar(d: DuplicatesUi.Done, onTrash: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            val files = d.selectedFiles
            if (d.removesAllCopies) {
                Text(
                    stringResource(R.string.dup_keep_one),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
            }
            PrimaryButton(
                stringResource(R.string.dup_trash_selected, files.size, formatBytes(files.sumOf { it.allocated })),
                onClick = onTrash,
                enabled = !d.removesAllCopies,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ConfirmTrashDialog(files: List<FileRef>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        title = { Text(pluralStringResource(R.plurals.trash_confirm_title, files.size, files.size)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(
                        stringResource(R.string.trash_total, formatBytes(files.sumOf { it.allocated }), formatCount(files.size.toLong())),
                        style = MaterialTheme.figures,
                    )
                }
                items(files, key = { it.path }) { f ->
                    Text(displayPath(f.path), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
                }
                item {
                    Text(
                        stringResource(R.string.trash_confirm_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.trash_confirm_action)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

// ---------- apps ----------

@Composable
private fun AppsTab(apps: AppsUi, onOpenPermissions: () -> Unit) {
    val context = LocalContext.current
    when (apps) {
        AppsUi.NotLoaded, AppsUi.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        AppsUi.NoPermission -> Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.insights_breakdown_needs_usage),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenPermissions) { Text(stringResource(R.string.action_review_permissions)) }
        }
        is AppsUi.Loaded -> LazyColumn(Modifier.fillMaxSize()) {
            item {
                Note(
                    stringResource(
                        R.string.apps_note,
                        formatBytes(apps.apps.sumOf { it.totalBytes }),
                        formatBytes(apps.apps.sumOf { it.cacheBytes }),
                    ),
                )
            }
            items(apps.apps, key = { it.packageName }) { app ->
                AppRow(app) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(android.net.Uri.fromParts("package", app.packageName, null)),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun AppRow(app: AppUsage, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_apps),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(
                    R.string.apps_detail,
                    formatBytes(app.codeBytes),
                    formatBytes(app.dataBytes),
                    formatBytes(app.cacheBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (app.isSystem) {
                Text(
                    stringResource(R.string.apps_system),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(formatBytes(app.totalBytes), style = MaterialTheme.figures)
    }
}

// ---------- utilidades ----------

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

private fun parentOf(path: String): String = path.substringBeforeLast('/')

private fun displayPath(path: String): String = "/" + path.removePrefix(StoragePaths.primaryRoot).trimStart('/')

private fun categoryLabel(c: Category): Int = when (c) {
    Category.IMAGES -> R.string.cat_images
    Category.VIDEOS -> R.string.cat_videos
    Category.AUDIO -> R.string.cat_audio
    Category.DOCUMENTS -> R.string.cat_documents
    Category.ARCHIVES -> R.string.cat_archives
    Category.APKS -> R.string.cat_apks
    Category.APP_DATA -> R.string.cat_app_data
    Category.THUMBNAILS -> R.string.cat_thumbnails
    Category.TRASH -> R.string.cat_trash
    Category.OTHER -> R.string.cat_other
}

private fun categoryHint(c: Category): Int = when (c) {
    Category.IMAGES, Category.VIDEOS, Category.AUDIO, Category.DOCUMENTS -> R.string.cat_hint_media
    Category.ARCHIVES -> R.string.cat_hint_archives
    Category.APKS -> R.string.cat_hint_apks
    Category.APP_DATA -> R.string.cat_hint_app_data
    Category.THUMBNAILS -> R.string.cat_hint_thumbnails
    Category.TRASH -> R.string.cat_hint_trash
    Category.OTHER -> R.string.cat_hint_other
}
