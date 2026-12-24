package com.luizk.navigator.data

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings

data class PermissionState(
    val allFiles: Boolean,
    val usageAccess: Boolean,
    val notifications: Boolean,
    val installPackages: Boolean,
)

class PermissionChecker(private val context: Context) {

    fun current(): PermissionState = PermissionState(
        allFiles = Environment.isExternalStorageManager(),
        usageAccess = hasUsageAccess(),
        notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        installPackages = context.packageManager.canRequestPackageInstalls(),
    )

    private fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val op = AppOpsManager.OPSTR_GET_USAGE_STATS
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            appOps.checkOpNoThrow(op, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    private val packageUri: Uri get() = Uri.fromParts("package", context.packageName, null)

    fun allFilesIntent() = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)

    fun usageAccessIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri)

    fun appDetailsIntent() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)

    fun installPackagesIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri)
}
