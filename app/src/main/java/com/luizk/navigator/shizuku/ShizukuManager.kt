package com.luizk.navigator.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import com.luizk.navigator.BuildConfig
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.Mover
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    /** La app Shizuku no está instalada. */
    NOT_INSTALLED,

    /** Instalada, pero el servicio no está iniciado. */
    NOT_RUNNING,

    /** Versión anterior a la 11, sin UserService. */
    UNSUPPORTED,

    /** Falta conceder el permiso a Navigator. */
    NO_PERMISSION,

    /** El usuario lo denegó: hay que concederlo desde la app Shizuku. */
    DENIED,
    CONNECTING,
    READY,
}

/**
 * Conexión con Shizuku y con [FileService]. Todo es opcional: sin Shizuku la app funciona y
 * marca Android/data y Android/obb como zonas no inspeccionadas.
 */
class ShizukuManager(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    /** UID del servicio conectado (2000 = ADB, 0 = root), o null. */
    private val _uid = MutableStateFlow<Int?>(null)
    val uid: StateFlow<Int?> = _uid.asStateFlow()

    @Volatile
    private var service: IFileService? = null
    private var binding = false

    private val args = Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, FileService::class.java.name))
        .tag("navigator-file-service")
        .daemon(false)
        .processNameSuffix("archivos")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
            binding = false
            if (binder != null && binder.pingBinder()) {
                val s = IFileService.Stub.asInterface(binder)
                service = s
                _uid.value = runCatching { s.uid() }.getOrNull()
                _status.value = ShizukuStatus.READY
            } else {
                refresh()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            binding = false
            _uid.value = null
            refresh()
        }
    }

    fun start() {
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener {
            service = null
            binding = false
            _uid.value = null
            refresh()
        }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    /** Recalcula el estado y conecta el servicio si ya hay permiso. */
    fun refresh() {
        _status.value = when {
            !isInstalled() && !Shizuku.pingBinder() -> ShizukuStatus.NOT_INSTALLED
            !Shizuku.pingBinder() -> ShizukuStatus.NOT_RUNNING
            Shizuku.isPreV11() -> ShizukuStatus.UNSUPPORTED
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> {
                if (service != null) {
                    ShizukuStatus.READY
                } else {
                    bind()
                    ShizukuStatus.CONNECTING
                }
            }
            Shizuku.shouldShowRequestPermissionRationale() -> ShizukuStatus.DENIED
            else -> ShizukuStatus.NO_PERMISSION
        }
    }

    fun requestPermission() {
        if (Shizuku.pingBinder() && !Shizuku.isPreV11() && !Shizuku.shouldShowRequestPermissionRationale()) {
            Shizuku.requestPermission(REQUEST_CODE)
        }
        refresh()
    }

    /** Listado remoto si el servicio está conectado. */
    fun gateway(): FileSystemGateway? = service?.let { RemoteFileSystem(it) }

    /** Mover y borrar en las zonas protegidas si el servicio está conectado. */
    fun mover(): Mover? = service?.let { RemoteMover(it) }

    fun launchIntent(): Intent? = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)

    private fun bind() {
        if (binding) return
        binding = true
        try {
            Shizuku.bindUserService(args, connection)
        } catch (_: RuntimeException) {
            binding = false
        }
    }

    private fun isInstalled(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        }
    }.isSuccess

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        const val DOWNLOAD_URL = "https://shizuku.rikka.app/download/"
        private const val REQUEST_CODE = 4242
    }
}
