package com.luizk.navigator.core.fs

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes

/** Atributos de una entrada leídos con lstat (sin seguir enlaces). */
data class RawStat(
    val type: EntryType,
    val size: Long,
    val allocated: Long,
    val lastModified: Long,
)

/** Estrategia para leer atributos sin seguir enlaces. */
fun interface Lstat {
    /** @throws IOException si la entrada desapareció o no se puede leer. */
    fun lstat(path: Path): RawStat
}

/**
 * Lstat portable basado en java.nio. No conoce los bloques asignados, así que usa el
 * tamaño lógico; los directorios cuentan 0. En Android se usa [com.luizk.navigator.data.AndroidLstat].
 */
object NioLstat : Lstat {
    override fun lstat(path: Path): RawStat {
        val a = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        val type = when {
            a.isSymbolicLink -> EntryType.SYMLINK
            a.isDirectory -> EntryType.DIRECTORY
            a.isRegularFile -> EntryType.FILE
            else -> EntryType.OTHER
        }
        val size = if (type == EntryType.DIRECTORY) 0L else a.size()
        return RawStat(type, size, size, a.lastModifiedTime().toMillis())
    }
}

class LocalFileSystem(private val lstat: Lstat = NioLstat) : FileSystemGateway {

    override fun list(dirPath: String): List<FsEntry> {
        val dir = Paths.get(dirPath)
        val out = ArrayList<FsEntry>()
        try {
            Files.newDirectoryStream(dir).use { stream ->
                for (child in stream) {
                    val stat = try {
                        lstat.lstat(child)
                    } catch (_: IOException) {
                        continue // La entrada desapareció durante el listado.
                    }
                    out += FsEntry(
                        path = child.toString(),
                        name = child.fileName.toString(),
                        type = stat.type,
                        size = stat.size,
                        allocated = stat.allocated,
                        lastModified = stat.lastModified,
                    )
                }
            }
        } catch (e: AccessDeniedException) {
            throw ListingException(dirPath, ListingFailure.DENIED, e)
        } catch (e: SecurityException) {
            throw ListingException(dirPath, ListingFailure.DENIED, e)
        } catch (e: NoSuchFileException) {
            throw ListingException(dirPath, ListingFailure.NOT_FOUND, e)
        } catch (e: NotDirectoryException) {
            throw ListingException(dirPath, ListingFailure.IO_ERROR, e)
        } catch (e: IOException) {
            throw ListingException(dirPath, ListingFailure.IO_ERROR, e)
        }
        return out
    }
}
