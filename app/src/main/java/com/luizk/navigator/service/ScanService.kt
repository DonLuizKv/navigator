@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.luizk.navigator.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.luizk.navigator.MainActivity
import com.luizk.navigator.NavigatorApp
import com.luizk.navigator.R
import com.luizk.navigator.container
import com.luizk.navigator.data.ScanState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano (tipo dataSync) que mantiene vivo el proceso mientras dura
 * el escaneo y muestra el progreso en una notificación con botón para cancelar.
 */
class ScanService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val scan = container.scan
        if (intent?.action == ACTION_CANCEL) {
            scan.cancel()
            return START_NOT_STICKY
        }

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(getString(R.string.scan_starting)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        scan.start()

        if (!observing) {
            observing = true
            scope.launch {
                scan.state.sample(500).collectLatest { state ->
                    when (state) {
                        is ScanState.Running -> {
                            val p = state.progress
                            val text = getString(
                                R.string.scan_notification_progress,
                                p.files,
                                Formatter.formatShortFileSize(this@ScanService, p.bytes),
                            )
                            getSystemService(NotificationManager::class.java)
                                .notify(NOTIFICATION_ID, buildNotification(text))
                        }
                        ScanState.Idle -> Unit
                        else -> stopSelfNow()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+ limita el tiempo de los servicios dataSync; se cancela con limpieza. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        container.scan.cancel()
        stopSelfNow()
    }

    private fun stopSelfNow() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val cancel = PendingIntent.getService(
            this,
            1,
            Intent(this, ScanService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NavigatorApp.SCAN_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_compass)
            .setContentTitle(getString(R.string.scan_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.action_cancel), cancel)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_CANCEL = "com.luizk.navigator.CANCEL_SCAN"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ScanService::class.java))
        }
    }
}
