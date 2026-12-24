package com.luizk.navigator.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.luizk.navigator.NavigatorApp

/** Recibe el resultado de la sesión de PackageInstaller. */
class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val updates = (context.applicationContext as NavigatorApp).container.updates
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    updates.onInstallFailed("El sistema no mostró la confirmación de instalación.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // El sistema reinicia la app con la versión nueva.
            else -> {
                val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val hint = if (status == PackageInstaller.STATUS_FAILURE_CONFLICT ||
                    status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                ) {
                    " Puede que el APK esté firmado con otra llave."
                } else {
                    ""
                }
                updates.onInstallFailed("Instalación cancelada o fallida (${detail ?: status}).$hint")
            }
        }
    }
}
