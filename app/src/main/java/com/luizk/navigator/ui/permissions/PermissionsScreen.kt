@file:OptIn(ExperimentalMaterial3Api::class)

package com.luizk.navigator.ui.permissions

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.luizk.navigator.R
import com.luizk.navigator.container
import com.luizk.navigator.shizuku.ShizukuManager
import com.luizk.navigator.shizuku.ShizukuStatus
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luizk.navigator.ui.components.PrimaryButton
import com.luizk.navigator.ui.components.SectionCard
import com.luizk.navigator.ui.theme.navColors

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val checker = context.container.permissions
    var state by remember { mutableStateOf(checker.current()) }
    val shizuku = context.container.shizuku
    val shizukuStatus by shizuku.status.collectAsStateWithLifecycle()
    val shizukuUid by shizuku.uid.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        state = checker.current()
        shizuku.refresh()
        onPauseOrDispose { }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        state = checker.current()
    }

    fun open(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(checker.appDetailsIntent())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.permissions_title)) },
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
            Text(
                stringResource(R.string.permissions_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PermissionCard(
                title = stringResource(R.string.perm_all_files_title),
                body = stringResource(R.string.perm_all_files_body),
                granted = state.allFiles,
                primary = true,
                onGrant = { open(checker.allFilesIntent()) },
            )

            PermissionCard(
                title = stringResource(R.string.perm_usage_title),
                body = stringResource(R.string.perm_usage_body),
                granted = state.usageAccess,
                onGrant = { open(checker.usageAccessIntent()) },
                note = stringResource(R.string.perm_usage_restricted),
                extraAction = stringResource(R.string.action_app_info) to { open(checker.appDetailsIntent()) },
            )

            PermissionCard(
                title = stringResource(R.string.perm_notifications_title),
                body = stringResource(R.string.perm_notifications_body),
                granted = state.notifications,
                onGrant = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )

            ShizukuCard(
                status = shizukuStatus,
                uid = shizukuUid,
                onRequest = shizuku::requestPermission,
                onOpenShizuku = { shizuku.launchIntent()?.let { open(it) } },
                onDownload = { open(Intent(Intent.ACTION_VIEW, ShizukuManager.DOWNLOAD_URL.toUri())) },
            )

            PermissionCard(
                title = stringResource(R.string.perm_install_title),
                body = stringResource(R.string.perm_install_body),
                granted = state.installPackages,
                onGrant = { open(checker.installPackagesIntent()) },
            )
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    body: String,
    granted: Boolean,
    onGrant: () -> Unit,
    primary: Boolean = false,
    note: String? = null,
    extraAction: Pair<String, () -> Unit>? = null,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(if (granted) R.drawable.ic_check_circle else R.drawable.ic_info),
                contentDescription = null,
                tint = if (granted) MaterialTheme.navColors.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(if (granted) R.string.perm_granted else R.string.perm_pending),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!granted) {
            if (note != null) {
                Spacer(Modifier.height(8.dp))
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (primary) {
                    PrimaryButton(stringResource(R.string.action_grant), onGrant)
                } else {
                    OutlinedButton(onClick = onGrant) { Text(stringResource(R.string.action_grant)) }
                }
                extraAction?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
            }
        }
    }
}

@Composable
private fun ShizukuCard(
    status: ShizukuStatus,
    uid: Int?,
    onRequest: () -> Unit,
    onOpenShizuku: () -> Unit,
    onDownload: () -> Unit,
) {
    val ready = status == ShizukuStatus.READY
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.perm_shizuku_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(if (ready) R.drawable.ic_check_circle else R.drawable.ic_info),
                contentDescription = null,
                tint = if (ready) MaterialTheme.navColors.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(if (ready) R.string.perm_granted else R.string.perm_pending),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.perm_shizuku_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val detail = when (status) {
            ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.shizuku_not_installed)
            ShizukuStatus.NOT_RUNNING -> stringResource(R.string.shizuku_not_running)
            ShizukuStatus.UNSUPPORTED -> stringResource(R.string.shizuku_unsupported)
            ShizukuStatus.NO_PERMISSION -> stringResource(R.string.shizuku_no_permission)
            ShizukuStatus.DENIED -> stringResource(R.string.shizuku_denied)
            ShizukuStatus.CONNECTING -> stringResource(R.string.shizuku_connecting)
            ShizukuStatus.READY -> stringResource(
                R.string.shizuku_ready,
                when (uid) {
                    0 -> "root"
                    2000 -> "ADB"
                    null -> "?"
                    else -> "UID $uid"
                },
            )
        }
        Text(detail, style = MaterialTheme.typography.bodySmall)
        val action: Pair<Int, () -> Unit>? = when (status) {
            ShizukuStatus.NOT_INSTALLED -> R.string.shizuku_download to onDownload
            ShizukuStatus.NOT_RUNNING, ShizukuStatus.DENIED, ShizukuStatus.UNSUPPORTED -> R.string.shizuku_open to onOpenShizuku
            ShizukuStatus.NO_PERMISSION -> R.string.action_grant to onRequest
            ShizukuStatus.CONNECTING, ShizukuStatus.READY -> null
        }
        action?.let { (label, onClick) ->
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onClick) { Text(stringResource(label)) }
        }
    }
}
