package com.luizk.navigator.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StorageInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
}

class StorageInfoRepository(private val context: Context) {

    /**
     * Capacidad y espacio libre del almacenamiento interno. StorageStatsManager da la
     * capacidad nominal (la misma que muestra Ajustes); si falla, se usa StatFs.
     */
    suspend fun read(): StorageInfo = withContext(Dispatchers.IO) {
        try {
            val ssm = context.getSystemService(StorageStatsManager::class.java)
            StorageInfo(
                totalBytes = ssm.getTotalBytes(StorageManager.UUID_DEFAULT),
                freeBytes = ssm.getFreeBytes(StorageManager.UUID_DEFAULT),
            )
        } catch (_: Exception) {
            val fs = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            StorageInfo(fs.totalBytes, fs.availableBytes)
        }
    }
}
