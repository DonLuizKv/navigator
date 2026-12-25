package com.luizk.navigator.core.analysis

/** Cifras que da Android (StorageStatsManager) para el usuario actual en el volumen interno. */
data class SystemStats(
    /** Código de las apps (APK, compilados, bibliotecas, OBB). */
    val appCodeBytes: Long,
    /** Datos de las apps, incluidos sus archivos en Android/data y su caché. */
    val appDataBytes: Long,
    val appCacheBytes: Long,
    /** Todo lo que ocupa el almacenamiento compartido (/storage/emulated/0). */
    val sharedTotalBytes: Long,
    /** La parte del almacenamiento compartido que pertenece a apps (Android/data, obb, media). */
    val sharedAppBytes: Long,
)

/**
 * Desglose del espacio usado. Un valor null significa que las cifras no cuadran para ese
 * segmento (por ejemplo, saldría negativo) y no se muestra: no se inventan números.
 */
data class Breakdown(
    val usedBytes: Long,
    val scannedBytes: Long,
    /** Apps fuera del almacenamiento compartido: código y datos privados. */
    val appsPrivateBytes: Long?,
    val appCacheBytes: Long,
    /** Almacenamiento compartido que el escaneo no pudo leer. */
    val sharedNotScannedBytes: Long?,
    /** Lo que queda: sistema operativo, archivos temporales y reservas. */
    val systemBytes: Long?,
)

object SpaceBreakdown {

    fun compute(usedBytes: Long, scannedBytes: Long, stats: SystemStats): Breakdown {
        // StorageStats.dataBytes ya incluye los archivos de cada app en el almacenamiento compartido,
        // que ExternalStorageStats.appBytes también cuenta: se restan para no contarlos dos veces.
        val appsPrivate = (stats.appCodeBytes + stats.appDataBytes - stats.sharedAppBytes).takeIf { it >= 0 }
        val sharedNotScanned = (stats.sharedTotalBytes - scannedBytes).takeIf { it >= 0 }
        val system = appsPrivate?.let { usedBytes - stats.sharedTotalBytes - it }?.takeIf { it >= 0 }
        return Breakdown(
            usedBytes = usedBytes,
            scannedBytes = scannedBytes,
            appsPrivateBytes = appsPrivate,
            appCacheBytes = stats.appCacheBytes,
            sharedNotScannedBytes = sharedNotScanned,
            systemBytes = system,
        )
    }
}
