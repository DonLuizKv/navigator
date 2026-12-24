@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.BuildConfig
import com.luizk.navigator.R
import com.luizk.navigator.container
import com.luizk.navigator.data.ThemeMode
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.SectionCard
import com.luizk.navigator.ui.components.formatBytes
import com.luizk.navigator.update.UpdateState

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val theme by viewModel.themeMode.collectAsStateWithLifecycle()
    val update by viewModel.updateState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ThemeCard(theme, viewModel::setTheme)
            UpdateCard(update, viewModel)
            SectionCard {
                Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.settings_about_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThemeCard(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SectionCard {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.selectableGroup()) {
            listOf(
                Triple(ThemeMode.SISTEMA, R.string.theme_system, R.string.theme_system_desc),
                Triple(ThemeMode.NOCHE, R.string.theme_noche, R.string.theme_noche_desc),
                Triple(ThemeMode.PAPEL, R.string.theme_papel, R.string.theme_papel_desc),
            ).forEach { (mode, title, desc) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = mode == selected, role = Role.RadioButton, onClick = { onSelect(mode) })
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == selected, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(state: UpdateState, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    SectionCard {
        Text(stringResource(R.string.settings_updates), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))

        when (state) {
            UpdateState.Idle -> OutlinedButton(onClick = viewModel::checkUpdates) {
                Text(stringResource(R.string.action_check_updates))
            }

            UpdateState.Checking -> {
                Text(stringResource(R.string.update_checking), color = secondary)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            UpdateState.UpToDate -> {
                Text(stringResource(R.string.update_up_to_date), color = secondary)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = viewModel::checkUpdates) { Text(stringResource(R.string.action_check_updates)) }
            }

            is UpdateState.Available -> {
                val u = state.update
                Text(stringResource(R.string.update_available, u.version.toString()), style = MaterialTheme.typography.titleMedium)
                u.release.body?.takeIf { it.isNotBlank() }?.let { notes ->
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.update_release_notes), style = MaterialTheme.typography.labelLarge)
                    Text(notes.trim(), style = MaterialTheme.typography.bodySmall, color = secondary)
                }
                Spacer(Modifier.height(12.dp))
                if (viewModel.canInstall()) {
                    PrimaryButton(
                        stringResource(R.string.update_download_install, formatBytes(u.apk.size)),
                        onClick = { viewModel.install(u) },
                    )
                } else {
                    Text(stringResource(R.string.update_need_permission), color = secondary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { context.startActivity(context.container.permissions.installPackagesIntent()) }) {
                        Text(stringResource(R.string.perm_install_title))
                    }
                }
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, u.release.htmlUrl.toUri()))
                }) { Text(stringResource(R.string.action_view_on_github)) }
            }

            is UpdateState.Downloading -> {
                Text(
                    stringResource(R.string.update_downloading, formatBytes(state.downloaded), formatBytes(state.update.apk.size)),
                    color = secondary,
                )
                Spacer(Modifier.height(8.dp))
                val total = state.update.apk.size
                LinearProgressIndicator(
                    progress = { if (total > 0) (state.downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            is UpdateState.Installing -> Text(stringResource(R.string.update_installing), color = secondary)

            is UpdateState.Failed -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = viewModel::checkUpdates) { Text(stringResource(R.string.action_check_updates)) }
            }
        }
    }
}
