package com.luizk.navigator.core.remote

import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry

/**
 * Qué rutas acepta el servicio privilegiado. Es una defensa adicional: el servicio solo
 * responde a Navigator, pero aun así solo lista dentro del almacenamiento compartido y
 * rechaza rutas relativas o con segmentos "." y "..".
 */
object RemotePathPolicy {
    private const val ALLOWED_PREFIX = "/storage/emulated/"

    fun isAllowed(path: String): Boolean {
        if (!path.startsWith(ALLOWED_PREFIX)) return false
        if (path.contains('\u0000') || path.contains('\\')) return false
        return path.split('/').none { it == "." || it == ".." }
    }

    private val insideZone = Regex("""^/storage/emulated/\d+/Android/(data|obb)/[^/]+(/.+)?$""", RegexOption.IGNORE_CASE)
    private val insideTrash = Regex("""^/storage/emulated/\d+/\.navigator_trash/[^/]+/.+$""")

    /**
     * Escrituras del servicio (mover): solo dentro de Android/data|obb (nunca la raíz de la zona)
     * o dentro de una entrada de la papelera de Navigator, para enviar y restaurar.
     */
    fun canMove(path: String): Boolean = isAllowed(path) && (insideZone.matches(path) || insideTrash.matches(path))

    /** Borrado definitivo del servicio: solo dentro de Android/data|obb, nunca la raíz de la zona. */
    fun canDelete(path: String): Boolean = isAllowed(path) && insideZone.matches(path)
}

/** Zonas que Android protege y que solo se leen a través del servicio privilegiado. */
class ProtectedZones(private val root: () -> String) {
    private val zones = listOf("Android/data", "Android/obb")

    /** La raíz de una zona protegida (Android/data o Android/obb). */
    fun isZoneRoot(path: String): Boolean = zones.any { path.equals("${root()}/$it", ignoreCase = true) }

    /** La zona o cualquier cosa dentro de ella. */
    fun isInside(path: String): Boolean = zones.any {
        val zone = "${root()}/$it"
        path.equals(zone, ignoreCase = true) || path.startsWith("$zone/", ignoreCase = true)
    }
}

/**
 * Envía a [remote] los listados de las zonas protegidas cuando está disponible y el resto a
 * [local]. Si no hay servicio remoto, las zonas protegidas se listan en local, y el escáner y
 * el explorador las marcan como restringidas antes de llegar aquí.
 */
class RoutingFileSystem(
    private val local: FileSystemGateway,
    private val remote: () -> FileSystemGateway?,
    private val zones: ProtectedZones,
) : FileSystemGateway {

    override fun list(dirPath: String): List<FsEntry> {
        val r = if (zones.isInside(dirPath)) remote() else null
        return (r ?: local).list(dirPath)
    }
}
