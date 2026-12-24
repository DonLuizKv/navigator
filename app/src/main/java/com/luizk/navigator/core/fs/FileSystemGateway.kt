package com.luizk.navigator.core.fs

/** Tipo de una entrada, leído siempre sin seguir enlaces simbólicos. */
enum class EntryType { FILE, DIRECTORY, SYMLINK, OTHER }

/**
 * Una entrada de un directorio.
 *
 * @property size tamaño lógico en bytes (lo que reporta el archivo).
 * @property allocated bytes que ocupa realmente en disco (bloques asignados).
 */
data class FsEntry(
    val path: String,
    val name: String,
    val type: EntryType,
    val size: Long,
    val allocated: Long,
    val lastModified: Long,
) {
    val isHidden: Boolean get() = name.startsWith(".")
}

enum class ListingFailure { DENIED, NOT_FOUND, IO_ERROR }

class ListingException(
    val path: String,
    val failure: ListingFailure,
    cause: Throwable? = null,
) : Exception("$failure: $path", cause)

/**
 * Acceso de solo lectura a un sistema de archivos. Hay una implementación local y,
 * en la fase 4, otra remota a través de Shizuku.
 */
interface FileSystemGateway {
    /**
     * Devuelve los hijos directos de [dirPath] sin seguir enlaces simbólicos.
     * @throws ListingException si el directorio no se puede leer.
     */
    fun list(dirPath: String): List<FsEntry>
}
