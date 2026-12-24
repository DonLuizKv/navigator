@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.luizk.navigator.ui.results

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.R
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.scan.ScanNode
import com.luizk.navigator.core.scan.ScanProblem
import com.luizk.navigator.ui.components.Badge
import com.luizk.navigator.ui.components.UsageBar
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.ui.components.formatCount
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors

@Composable
fun ResultsScreen(viewModel: ResultsViewModel, onBack: () -> Unit, onOpenInBrowser: (String) -> Unit) {
    val path by viewModel.path.collectAsStateWithLifecycle()
    val current = path.lastOrNull()

    BackHandler(enabled = path.size > 1) { viewModel.up() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (path.size <= 1) stringResource(R.string.results_root) else current?.name.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (current != null) {
                            Text(
                                stringResource(
                                    R.string.results_summary,
                                    formatBytes(current.allocated),
                                    formatCount(current.fileCount),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (!viewModel.up()) onBack() }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (current != null && current.problem == null) {
                        IconButton(onClick = { onOpenInBrowser(current.path) }) {
                            Icon(painterResource(R.drawable.ic_folder_open), stringResource(R.string.action_open_in_browser))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (current == null) {
                Text(
                    stringResource(R.string.results_no_scan),
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Column
            }

            Breadcrumbs(path, onSelect = viewModel::jumpTo)

            if (current.children.isEmpty()) {
                Text(
                    stringResource(R.string.results_empty),
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(current.children, key = { it.name }) { node ->
                        EntryRow(node, parentBytes = current.allocated, onClick = { viewModel.open(node) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(path: List<ScanNode>, onSelect: (Int) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        itemsIndexed(path) { index, node ->
            val last = index == path.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (index == 0) stringResource(R.string.results_root) else node.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.navColors.accentText,
                    modifier = Modifier
                        .clickable(enabled = !last) { onSelect(index) }
                        .padding(vertical = 4.dp),
                )
                if (!last) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryRow(node: ScanNode, parentBytes: Long, onClick: () -> Unit) {
    val openable = node.isDirectory && node.problem == null && node.children.isNotEmpty()
    val icon = when {
        node.problem != null -> R.drawable.ic_lock
        node.type == EntryType.SYMLINK -> R.drawable.ic_link
        node.isDirectory -> R.drawable.ic_folder
        else -> R.drawable.ic_draft
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = openable, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (node.isDirectory && node.problem == null) {
                    MaterialTheme.navColors.accentText
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    node.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                EntryDetails(node)
            }
            Spacer(Modifier.width(12.dp))
            Text(formatBytes(node.allocated), style = MaterialTheme.figures)
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (openable) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (parentBytes > 0 && node.allocated > 0) {
            Spacer(Modifier.height(8.dp))
            UsageBar(node.allocated.toFloat() / parentBytes, Modifier.padding(start = 40.dp, end = 24.dp), height = 4.dp)
        }
    }
}

@Composable
private fun EntryDetails(node: ScanNode) {
    val badges = buildList {
        if (node.isHidden) add(stringResource(R.string.badge_hidden) to false)
        if (node.type == EntryType.SYMLINK) add(stringResource(R.string.badge_symlink) to false)
        when (node.problem) {
            ScanProblem.DENIED -> add(stringResource(R.string.badge_denied) to true)
            ScanProblem.RESTRICTED -> add(stringResource(R.string.badge_restricted) to false)
            ScanProblem.IO_ERROR -> add(stringResource(R.string.badge_error) to true)
            null -> Unit
        }
    }
    val count = if (node.isDirectory && node.problem == null) {
        pluralStringResource(
            R.plurals.results_file_count,
            node.fileCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            formatCount(node.fileCount),
        )
    } else {
        null
    }
    if (badges.isEmpty() && count == null) return
    FlowRow(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        count?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        badges.forEach { (text, isError) ->
            Badge(text, if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
