package com.luizk.navigator

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.luizk.navigator.core.fs.FileOperations
import com.luizk.navigator.core.fs.LocalFileSystem
import com.luizk.navigator.core.fs.PathProtection
import com.luizk.navigator.core.scan.Scanner
import com.luizk.navigator.core.trash.TrashManager
import com.luizk.navigator.data.AndroidLstat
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
    val fileSystem = LocalFileSystem(AndroidLstat)
    val fileOps = FileOperations()
    val installedApps = InstalledAppsResolver(context)
    val protection = PathProtection(StoragePaths.primaryRoot, installedApps::labels)
    val opener = FileOpener(context)
    val trash = TrashManager(
        trashRoot = StoragePaths.primaryRoot + "/" + StoragePaths.TRASH_DIR,
        storageRoot = StoragePaths.primaryRoot,
        fs = fileSystem,
        lstat = AndroidLstat,
    )
    val scan = ScanRepository(
        scope = appScope,
        scanner = Scanner(fileSystem, isRestricted = StoragePaths::isRestricted),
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
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(SCAN_CHANNEL, getString(R.string.channel_scan), NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        const val SCAN_CHANNEL = "escaneo"
    }
}

val Context.container: AppContainer get() = (applicationContext as NavigatorApp).container
