package com.luizk.navigator

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.luizk.navigator.core.fs.FileOperations
import com.luizk.navigator.core.fs.LocalMover
import com.luizk.navigator.core.fs.Mover
import com.luizk.navigator.core.fs.OpFailure
import com.luizk.navigator.core.fs.OpFailureReason
import com.luizk.navigator.core.fs.OpResult
import com.luizk.navigator.core.fs.UnavailableMover
import java.nio.file.Path
import java.nio.file.Paths
import com.luizk.navigator.core.fs.LocalFileSystem
import com.luizk.navigator.core.fs.PathProtection
import com.luizk.navigator.core.remote.ProtectedZones
import com.luizk.navigator.core.remote.RoutingFileSystem
import com.luizk.navigator.core.scan.Scanner
import com.luizk.navigator.shizuku.ShizukuManager
import com.luizk.navigator.core.trash.TrashManager
import com.luizk.navigator.data.AndroidLstat
import com.luizk.navigator.data.AppStorageRepository
import com.luizk.navigator.data.FileOpener
import com.luizk.navigator.data.InstalledAppsResolver
import com.luizk.navigator.data.PermissionChecker
import com.luizk.navigator.data.ScanRepository
import com.luizk.navigator.data.SettingsRepository
import com.luizk.navigator.data.StorageInfoRepository
import com.luizk.navigator.data.StoragePaths
import com.luizk.navigator.update.UpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Inyección de dependencias manual: un único contenedor por proceso. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(context)
    val storage = StorageInfoRepository(context)
    val permissions = PermissionChecker(context)
    val shizuku = ShizukuManager(context)
    val zones = ProtectedZones { StoragePaths.primaryRoot }

    /** Local, salvo Android/data y Android/obb, que van por Shizuku cuando está conectado. */
    val fileSystem = RoutingFileSystem(LocalFileSystem(AndroidLstat), shizuku::gateway, zones)

    /** Android/data y Android/obb no se pueden leer sin Shizuku: se marcan, no se cuentan como 0. */
    fun isRestricted(path: String): Boolean = zones.isZoneRoot(path) && shizuku.gateway() == null

    /** Dentro de Android/data u obb: ahí no se renombra ni se mueve entre carpetas. */
    fun isReadOnly(path: String): Boolean = zones.isInside(path)

    /** Se puede enviar a la papelera o borrar en [path]: fuera de las zonas, o dentro con Shizuku. */
    fun canDeleteIn(path: String): Boolean = !zones.isInside(path) || shizuku.mover() != null

    private fun moverFor(path: Path): Mover =
        if (zones.isInside(path.toString())) shizuku.mover() ?: UnavailableMover else LocalMover

    /** Borrado definitivo en Android/data u obb, a través de Shizuku. Solo tras confirmación. */
    fun deleteInZones(paths: List<String>): OpResult {
        val done = ArrayList<Pair<String, String>>()
        val failures = ArrayList<OpFailure>()
        for (p in paths) {
            val reason = if (zones.isInside(p)) moverFor(Paths.get(p)).deleteTree(Paths.get(p)) else OpFailureReason.DENIED
            if (reason == null) done += p to p else failures += OpFailure(p, reason)
        }
        return OpResult(done, failures)
    }

    val fileOps = FileOperations()
    val installedApps = InstalledAppsResolver(context)
    val protection = PathProtection(StoragePaths.primaryRoot, installedApps::labels)
    val opener = FileOpener(context)
    val appStorage = AppStorageRepository(context)
    val trash = TrashManager(
        trashRoot = StoragePaths.primaryRoot + "/" + StoragePaths.TRASH_DIR,
        storageRoot = StoragePaths.primaryRoot,
        fs = fileSystem,
        lstat = AndroidLstat,
        moverFor = ::moverFor,
    )
    val scan = ScanRepository(
        scope = appScope,
        scanner = Scanner(fileSystem, isRestricted = ::isRestricted),
        rootPath = { StoragePaths.primaryRoot },
    )
    val updates = UpdateRepository(context, appScope)
}

class NavigatorApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.shizuku.start()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(SCAN_CHANNEL, getString(R.string.channel_scan), NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        const val SCAN_CHANNEL = "escaneo"
    }
}

val Context.container: AppContainer get() = (applicationContext as NavigatorApp).container
