package com.luizk.navigator.core.fs

/** Por qué conviene pensarlo dos veces antes de tocar una ruta. */
sealed interface Protection {
    /** Dentro de Android/data|obb|media/<paquete> de una app instalada. */
    data class AppFolder(val packageName: String, val label: String) : Protection

    /** Carpeta estándar en la raíz del almacenamiento (DCIM, Download, Android…). */
    data class SystemFolder(val name: String) : Protection
}

/**
 * Clasifica rutas del almacenamiento compartido. [installedApps] relaciona nombre de paquete
 * con el nombre visible de la app.
 */
class PathProtection(
    private val root: String,
    private val installedApps: () -> Map<String, String>,
) {
    private val appContainers = setOf("data", "obb", "media")

    fun classify(path: String): Protection? {
        val rel = relative(path) ?: return null
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null

        if (parts.size == 1 && STANDARD_FOLDERS.any { it.equals(parts[0], ignoreCase = true) }) {
            return Protection.SystemFolder(parts[0])
        }
        if (parts[0].equals("Android", ignoreCase = true) && parts.size >= 2) {
            if (parts.size == 2) return Protection.SystemFolder("Android/${parts[1]}")
            if (parts[1].lowercase() in appContainers) {
                val pkg = parts[2]
                installedApps()[pkg]?.let { return Protection.AppFolder(pkg, it) }
            }
        }
        return null
    }

    /** Protecciones distintas que afectan a un lote de rutas (orígenes o destino). */
    fun classifyAll(paths: Collection<String>): List<Protection> = paths.mapNotNull(::classify).distinct()

    private fun relative(path: String): String? {
        val normalized = path.replace('\\', '/').trimEnd('/')
        val base = root.replace('\\', '/').trimEnd('/')
        return when {
            normalized.equals(base, ignoreCase = true) -> ""
            normalized.startsWith("$base/", ignoreCase = true) -> normalized.substring(base.length + 1)
            else -> null
        }
    }

    companion object {
        val STANDARD_FOLDERS = listOf(
            "Alarms", "Android", "Audiobooks", "DCIM", "Documents", "Download", "Movies", "Music",
            "Notifications", "Pictures", "Podcasts", "Recordings", "Ringtones",
        )
    }
}
