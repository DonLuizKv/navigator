package com.luizk.navigator.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.luizk.navigator.core.analysis.SystemStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class AppUsage(
    val packageName: String,
    val label: String,
    val codeBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val isSystem: Boolean,
) {
    val totalBytes: Long get() = codeBytes + dataBytes
}

/** Cifras de StorageStatsManager. Necesitan el acceso al uso; sin él devuelven null. */
class AppStorageRepository(private val context: Context) {

    private val ssm get() = context.getSystemService(StorageStatsManager::class.java)

    suspend fun systemStats(): SystemStats? = withContext(Dispatchers.IO) {
        try {
            val user = Process.myUserHandle()
            val stats = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, user)
            val external = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, user)
            SystemStats(
                appCodeBytes = stats.appBytes,
                appDataBytes = stats.dataBytes,
                appCacheBytes = stats.cacheBytes,
                sharedTotalBytes = external.totalBytes,
                sharedAppBytes = external.appBytes,
            )
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun apps(): List<AppUsage>? = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val user = Process.myUserHandle()
        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
        val out = ArrayList<AppUsage>(installed.size)
        for (info in installed) {
            currentCoroutineContext().ensureActive()
            val stats = try {
                ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, info.packageName, user)
            } catch (_: SecurityException) {
                return@withContext null
            } catch (_: Exception) {
                continue
            }
            out += AppUsage(
                packageName = info.packageName,
                label = pm.getApplicationLabel(info).toString(),
                codeBytes = stats.appBytes,
                dataBytes = stats.dataBytes,
                cacheBytes = stats.cacheBytes,
                isSystem = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            )
        }
        out.sortedByDescending { it.totalBytes }
    }
}
