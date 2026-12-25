@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import com.luizk.navigator.data.ScanState
import com.luizk.navigator.data.StorageInfo
import com.luizk.navigator.data.StoragePaths
import com.luizk.navigator.service.ScanService
import com.luizk.navigator.shizuku.ShizukuStatus
import com.luizk.navigator.ui.components.CompassLogo
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.SectionCard
import com.luizk.navigator.ui.components.UsageBar
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.components.formatDuration
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import com.luizk.navigator.update.UpdateState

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

            if (!permissions.allFiles) {
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.home_permission_missing_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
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

            storage?.let { StorageCard(it) }

            ScanCard(
                state = scanState,
                lastResult = lastResult,
                canScan = permissions.allFiles,
                onScan = { ScanService.start(context) },
                onCancel = viewModel::cancelScan,
                onOpenResults = onOpenResults,
                onOpenInsights = onOpenInsights,
                stale = stale,
            )

            if (permissions.allFiles) {
                OutlinedButton(onClick = onOpenBrowser, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_folder_open), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_browse))
                }
                OutlinedButton(onClick = onOpenTrash, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_trash))
                }
            }

            val result = lastResult
            if (result != null && storage != null) {
                CoverageCard(result, storage!!, shizukuReady = shizuku == ShizukuStatus.READY, onOpenPermissions = onOpenPermissions)
            }

            if (permissions.allFiles) {
                TextButton(onClick = onOpenPermissions) { Text(stringResource(R.string.action_review_permissions)) }
            }
        }
    }
}

@Composable
private fun StorageCard(info: StorageInfo) {
    SectionCard {
        Text(stringResource(R.string.home_storage_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.home_storage_used, formatBytes(info.usedBytes), formatBytes(info.totalBytes)),
            style = MaterialTheme.figures,
        )
        Spacer(Modifier.height(8.dp))
        UsageBar(if (info.totalBytes > 0) info.usedBytes.toFloat() / info.totalBytes else 0f)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.home_storage_free, formatBytes(info.freeBytes)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScanCard(
    state: ScanState,
    lastResult: ScanResult?,
    canScan: Boolean,
    onScan: () -> Unit,
    onCancel: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenInsights: () -> Unit,
    stale: Boolean,
) {
    SectionCard {
        Text(stringResource(R.string.home_scan_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        when (state) {
            is ScanState.Running -> {
                val p = state.progress
                Text(stringResource(R.string.home_scan_running_bytes, formatBytes(p.bytes)), style = MaterialTheme.figures)
                Spacer(Modifier.height(4.dp))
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
                Text(
                    stringResource(R.string.home_scan_elapsed, formatDuration(p.elapsedMs)),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
            }

            else -> {
                when (state) {
                    is ScanState.Cancelled -> Text(stringResource(R.string.home_scan_cancelled), color = secondary)
                    is ScanState.Failed -> Text(
                        stringResource(R.string.home_scan_failed, state.message),
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Unit
                }
                if (lastResult != null) {
                    Text(
                        stringResource(
                            R.string.home_scan_done,
                            formatBytes(lastResult.allocatedBytes),
                            formatCount(lastResult.files),
                        ),
                        style = MaterialTheme.figures,
                    )
                    Text(
                        stringResource(R.string.home_scan_done_time, formatDuration(lastResult.durationMs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                    if (stale) {
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.browser_sizes_stale), style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PrimaryButton(stringResource(R.string.action_view_results), onOpenResults)
                        OutlinedButton(onClick = onOpenInsights) { Text(stringResource(R.string.action_insights)) }
                        OutlinedButton(onClick = onScan, enabled = canScan) {
                            Text(stringResource(R.string.action_rescan))
                        }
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

@Composable
private fun CoverageCard(result: ScanResult, storage: StorageInfo, shizukuReady: Boolean, onOpenPermissions: () -> Unit) {
    SectionCard {
        Text(stringResource(R.string.home_coverage_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        val uncovered = storage.usedBytes - result.allocatedBytes
        val secondary = MaterialTheme.colorScheme.onSurfaceVariant
        if (uncovered >= 0) {
            Text(stringResource(R.string.home_coverage_value, formatBytes(uncovered)), style = MaterialTheme.figures)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.home_coverage_body), style = MaterialTheme.typography.bodyMedium, color = secondary)
        } else {
            Text(stringResource(R.string.home_coverage_negative), style = MaterialTheme.typography.bodyMedium, color = secondary)
        }

        val restricted = result.issues.filter { it.problem == ScanProblem.RESTRICTED }
        val denied = result.issues.count { it.problem == ScanProblem.DENIED }
        val errors = result.issues.count { it.problem == ScanProblem.IO_ERROR }
        if (restricted.isNotEmpty() || denied > 0 || errors > 0) {
            Spacer(Modifier.height(12.dp))
        }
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
