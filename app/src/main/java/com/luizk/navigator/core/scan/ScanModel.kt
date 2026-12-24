package com.luizk.navigator.core.scan

import com.luizk.navigator.core.fs.EntryType

/** Motivo por el que un directorio no se pudo inspeccionar. */
enum class ScanProblem {
    /** El sistema negó la lectura. */
    DENIED,

    /** Zona protegida (Android/data, Android/obb) que requiere Shizuku. */
    RESTRICTED,

    /** Error de E/S o el directorio desapareció. */
    IO_ERROR,
}

/**
 * Nodo del árbol de escaneo. En los directorios, [size] y [allocated] son totales
 * (el propio directorio más todo su contenido) una vez terminado el escaneo.
 */
class ScanNode(
    val name: String,
    val parent: ScanNode?,
    val type: EntryType,
    size: Long,
    allocated: Long,
    val lastModified: Long,
) {
    var size: Long = size
        internal set
    var allocated: Long = allocated
        internal set

    /** Archivos (no directorios) contenidos, contando todos los niveles. */
    var fileCount: Long = 0
        internal set

    /** Hijos ordenados por [allocated] descendente. Vacío salvo en directorios. */
    var children: List<ScanNode> = emptyList()
        internal set

    var problem: ScanProblem? = null
        internal set

    val isDirectory: Boolean get() = type == EntryType.DIRECTORY
    val isHidden: Boolean get() = name.startsWith(".")

    /** Ruta absoluta. La raíz guarda su ruta completa como nombre. */
    val path: String
        get() = if (parent == null) name else parent.path.trimEnd('/') + "/" + name
}

data class ScanIssue(val path: String, val problem: ScanProblem)

/** Busca el nodo de [path] dentro de este subárbol, o null si no se escaneó. */
fun ScanNode.findDescendant(path: String): ScanNode? {
    val base = this.path.replace('\\', '/').trimEnd('/')
    val target = path.replace('\\', '/').trimEnd('/')
    if (target == base) return this
    if (!target.startsWith("$base/")) return null
    var node = this
    for (segment in target.substring(base.length + 1).split('/')) {
        if (segment.isEmpty()) continue
        node = node.children.firstOrNull { it.name == segment } ?: return null
    }
    return node
}

data class ScanProgress(
    val files: Long,
    val directories: Long,
    val bytes: Long,
    val currentPath: String,
    val elapsedMs: Long,
) {
    companion object {
        val Empty = ScanProgress(0, 0, 0, "", 0)
    }
}

data class ScanResult(
    val root: ScanNode,
    val issues: List<ScanIssue>,
    val files: Long,
    val directories: Long,
    val durationMs: Long,
    val finishedAt: Long,
) {
    /** Bytes en disco de todo lo inspeccionado. */
    val allocatedBytes: Long get() = root.allocated
}
