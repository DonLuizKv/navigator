@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.luizk.navigator.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.R
import com.luizk.navigator.core.scan.ScanProblem
import com.luizk.navigator.core.scan.ScanResult
import com.luizk.navigator.data.PermissionState
import com.luizk.navigator.data.ScanState
import com.luizk.navigator.data.StorageInfo
import com.luizk.navigator.data.StoragePaths
import com.luizk.navigator.service.ScanService
import com.luizk.navigator.shizuku.ShizukuStatus
import com.luizk.navigator.ui.components.ActionTile
import com.luizk.navigator.ui.components.CompassLogo
import com.luizk.navigator.ui.components.LegendSwatch
import com.luizk.navigator.ui.components.Overline
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.SectionCard
import com.luizk.navigator.ui.components.StorageDial
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.components.formatDuration
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import com.luizk.navigator.update.UpdateState
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenResults: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val context = LocalContext.current
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val lastResult by viewModel.lastResult.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val update by viewModel.updateState.collectAsStateWithLifecycle()
    val stale by viewModel.stale.collectAsStateWithLifecycle()
    val shizuku by viewModel.shizuku.collectAsStateWithLifecycle()
    val trashBytes by viewModel.trashBytes.collectAsStateWithLifecycle()

    LifecycleResumeEffect(scanState is ScanState.Done) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompassLogo(Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.action_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            (update as? UpdateState.Available)?.let {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_system_update), null, tint = MaterialTheme.navColors.accentText)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.home_update_available, it.update.version.toString()),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.action_view)) }
                    }
                }
            }

            Hero(storage, lastResult, scanState)

            if (!permissions.allFiles) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.home_permission_missing_title), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.home_permission_missing_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(stringResource(R.string.action_review_permissions), onOpenPermissions)
                }
            }

            ScanCard(
                state = scanState,
                lastResult = lastResult,
                canScan = permissions.allFiles,
                stale = stale,
                onScan = { ScanService.start(context) },
                onCancel = viewModel::cancelScan,
                onOpenResults = onOpenResults,
            )

            Tiles(
                permissions = permissions,
                shizuku = shizuku,
                hasScan = lastResult != null,
                trashBytes = trashBytes,
                onOpenBrowser = onOpenBrowser,
                onOpenInsights = onOpenInsights,
                onOpenTrash = onOpenTrash,
                onOpenPermissions = onOpenPermissions,
            )

            val result = lastResult
            if (result != null && storage != null) {
                CoverageCard(result, storage!!, shizukuReady = shizuku == ShizukuStatus.READY, onOpenPermissions = onOpenPermissions)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------- héroe ----------

@Composable
private fun Hero(storage: StorageInfo?, lastResult: ScanResult?, scanState: ScanState) {
    val info = storage ?: return
    val total = info.totalBytes.coerceAtLeast(1)
    val usedFraction = info.usedBytes.toFloat() / total
    val scannedFraction = lastResult?.let { it.allocatedBytes.toFloat() / total }
    val scanning = scanState is ScanState.Running
    val percent = (usedFraction * 100).roundToInt()

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Overline(stringResource(R.string.home_storage_title))
        Spacer(Modifier.height(8.dp))
        StorageDial(
            usedFraction = usedFraction,
            scannedFraction = scannedFraction,
            scanning = scanning,
            headline = "$percent %",
            caption = stringResource(R.string.hero_used),
            detail = stringResource(R.string.hero_of, formatBytes(info.usedBytes), formatBytes(info.totalBytes)),
            description = stringResource(R.string.home_storage_used, formatBytes(info.usedBytes), formatBytes(info.totalBytes)),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth(0.78f),
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val accent = MaterialTheme.navColors.accentSolid
            if (lastResult != null) {
                LegendItem(accent, stringResource(R.string.legend_scanned), formatBytes(lastResult.allocatedBytes))
                val rest = info.usedBytes - lastResult.allocatedBytes
                if (rest >= 0) LegendItem(accent.copy(alpha = 0.38f), stringResource(R.string.legend_uncovered), formatBytes(rest))
            } else {
                LegendItem(accent.copy(alpha = 0.38f), stringResource(R.string.legend_used), formatBytes(info.usedBytes))
            }
            LegendItem(MaterialTheme.colorScheme.surfaceContainerHighest, stringResource(R.string.legend_free), formatBytes(info.freeBytes))
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LegendSwatch(color)
        Spacer(Modifier.width(6.dp))
        Text("$label ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------- accesos ----------

@Composable
private fun Tiles(
    permissions: PermissionState,
    shizuku: ShizukuStatus,
    hasScan: Boolean,
    trashBytes: Long?,
    onOpenBrowser: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val gap = Arrangement.spacedBy(12.dp)
    Column(verticalArrangement = gap) {
        Row(horizontalArrangement = gap) {
            ActionTile(
                icon = R.drawable.ic_explore,
                title = stringResource(R.string.action_browse),
                subtitle = stringResource(R.string.tile_browse_sub),
                onClick = onOpenBrowser,
                enabled = permissions.allFiles,
                modifier = Modifier.weight(1f),
            )
            ActionTile(
                icon = R.drawable.ic_query_stats,
                title = stringResource(R.string.action_insights),
                subtitle = stringResource(if (hasScan) R.string.tile_insights_sub else R.string.tile_insights_needs_scan),
                onClick = onOpenInsights,
                enabled = hasScan,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = gap) {
            ActionTile(
                icon = R.drawable.ic_delete,
                title = stringResource(R.string.action_trash),
                subtitle = trashBytes?.let { stringResource(R.string.tile_trash_sub, formatBytes(it)) }
                    ?: stringResource(R.string.tile_trash_empty),
                onClick = onOpenTrash,
                modifier = Modifier.weight(1f),
            )
            val missing = !permissions.allFiles || !permissions.usageAccess || shizuku != ShizukuStatus.READY
            ActionTile(
                icon = R.drawable.ic_shield,
                title = stringResource(R.string.permissions_title),
                subtitle = stringResource(
                    when {
                        !permissions.allFiles -> R.string.tile_perm_files
                        shizuku != ShizukuStatus.READY -> R.string.tile_perm_shizuku
                        !permissions.usageAccess -> R.string.tile_perm_usage
                        else -> R.string.tile_perm_ok
                    },
                ),
                onClick = onOpenPermissions,
                attention = missing,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---------- escaneo ----------

@Composable
private fun ScanCard(
    state: ScanState,
    lastResult: ScanResult?,
    canScan: Boolean,
    stale: Boolean,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onOpenResults: () -> Unit,
) {
    SectionCard {
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Overline(stringResource(R.string.home_scan_title))
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        state is ScanState.Running -> stringResource(R.string.home_scan_running_title)
                        lastResult != null -> stringResource(R.string.home_scan_done, formatBytes(lastResult.allocatedBytes), formatCount(lastResult.files))
                        else -> stringResource(R.string.home_scan_never)
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            SearchingCompass(active = state is ScanState.Running)
        }
        Spacer(Modifier.height(12.dp))

        when (state) {
            is ScanState.Running -> {
                val p = state.progress
                Text(stringResource(R.string.home_scan_running_bytes, formatBytes(p.bytes)), style = MaterialTheme.figures)
                Text(
                    stringResource(R.string.home_scan_running_counts, formatCount(p.files), formatCount(p.directories)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                )
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.navColors.accentSolid,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    p.currentPath.removePrefix(StoragePaths.primaryRoot).ifEmpty { "/" },
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(stringResource(R.string.home_scan_elapsed, formatDuration(p.elapsedMs)), style = MaterialTheme.typography.bodySmall, color = secondary)
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }

            else -> {
                when (state) {
                    is ScanState.Cancelled -> Text(stringResource(R.string.home_scan_cancelled), color = secondary)
                    is ScanState.Failed -> Text(stringResource(R.string.home_scan_failed, state.message), color = MaterialTheme.colorScheme.error)
                    else -> Unit
                }
                if (lastResult != null) {
                    Text(
                        stringResource(R.string.home_scan_done_time, formatDuration(lastResult.durationMs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                    AnimatedVisibility(stale, enter = fadeIn() + slideInVertically()) {
                        Text(stringResource(R.string.browser_sizes_stale), style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                    Spacer(Modifier.height(16.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(stringResource(R.string.action_view_results), onOpenResults)
                        OutlinedButton(onClick = onScan, enabled = canScan) { Text(stringResource(R.string.action_rescan)) }
                    }
                } else {
                    if (state !is ScanState.Cancelled && state !is ScanState.Failed) {
                        Text(stringResource(R.string.home_scan_idle), style = MaterialTheme.typography.bodyMedium, color = secondary)
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(stringResource(R.string.action_scan), onScan, enabled = canScan)
                }
            }
        }
    }
}

/** Brújula cuya aguja "busca" mientras hay un escaneo en curso. */
@Composable
private fun SearchingCompass(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "busqueda")
    val wobble by transition.animateFloat(
        initialValue = -70f,
        targetValue = 110f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "aguja",
    )
    CompassLogo(Modifier.size(48.dp), needleDegrees = if (active) wobble else 35f)
}

// ---------- cobertura ----------

@Composable
private fun CoverageCard(result: ScanResult, storage: StorageInfo, shizukuReady: Boolean, onOpenPermissions: () -> Unit) {
    SectionCard {
        Overline(stringResource(R.string.home_coverage_title))
        Spacer(Modifier.height(8.dp))
        val uncovered = storage.usedBytes - result.allocatedBytes
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        if (uncovered >= 0) {
            Text(stringResource(R.string.home_coverage_value, formatBytes(uncovered)), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.home_coverage_body), style = MaterialTheme.typography.bodyMedium, color = secondary)
        } else {
            Text(stringResource(R.string.home_coverage_negative), style = MaterialTheme.typography.bodyMedium, color = secondary)
        }

        val restricted = result.issues.filter { it.problem == ScanProblem.RESTRICTED }
        val denied = result.issues.count { it.problem == ScanProblem.DENIED }
        val errors = result.issues.count { it.problem == ScanProblem.IO_ERROR }
        if (restricted.isNotEmpty() || denied > 0 || errors > 0) Spacer(Modifier.height(12.dp))
        restricted.forEach {
            IssueRow(stringResource(R.string.home_restricted_zone, it.path.removePrefix(StoragePaths.primaryRoot + "/")))
        }
        if (restricted.isNotEmpty()) {
            Text(
                stringResource(if (shizukuReady) R.string.home_restricted_rescan else R.string.home_restricted_hint),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
            if (!shizukuReady) {
                TextButton(onClick = onOpenPermissions) { Text(stringResource(R.string.action_review_permissions)) }
            }
        }
        if (denied > 0) IssueRow(pluralStringResource(R.plurals.home_denied_count, denied, denied))
        if (errors > 0) IssueRow(pluralStringResource(R.plurals.home_error_count, errors, errors))
    }
}

@Composable
private fun IssueRow(text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
