package com.luizk.navigator.core.fs

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * Mover y borrar de forma definitiva. Hay una versión local y otra que delega en el servicio
 * de Shizuku para Android/data y Android/obb.
 */
interface Mover {
    /**
     * Renombra [src] a [dst] creando las carpetas que falten. Nunca sobrescribe y nunca copia:
     * si origen y destino están en volúmenes distintos, falla con [OpFailureReason.CROSS_VOLUME].
     * @return null si salió bien.
     */
    fun move(src: Path, dst: Path): OpFailureReason?

    /** Borra [path] y su contenido sin seguir enlaces. @return null si salió bien. */
    fun deleteTree(path: Path): OpFailureReason?
}

object LocalMover : Mover {

    override fun move(src: Path, dst: Path): OpFailureReason? {
        if (!Files.exists(src, LinkOption.NOFOLLOW_LINKS)) return OpFailureReason.NOT_FOUND
        // ATOMIC_MOVE es un rename(): no copia entre volúmenes. Como rename() reemplaza un destino
        // existente, se comprueba antes que no exista.
        if (Files.exists(dst, LinkOption.NOFOLLOW_LINKS)) return OpFailureReason.ALREADY_EXISTS
        return try {
            dst.parent?.let { Files.createDirectories(it) }
            Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE)
            null
        } catch (e: IOException) {
            reasonOf(e)
        } catch (_: SecurityException) {
            OpFailureReason.DENIED
        }
    }

    override fun deleteTree(path: Path): OpFailureReason? {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return null
        return try {
            // Sin FOLLOW_LINKS, walkFileTree entrega los enlaces (también a carpetas) como archivos:
            // se borra el enlace y no su destino.
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.delete(file)
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    // Un enlace roto o un archivo ilegible: se intenta borrar la entrada en sí.
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            })
            null
        } catch (e: IOException) {
            reasonOf(e)
        } catch (_: SecurityException) {
            OpFailureReason.DENIED
        }
    }

    fun reasonOf(e: IOException): OpFailureReason = when (e) {
        is AtomicMoveNotSupportedException -> OpFailureReason.CROSS_VOLUME
        is FileAlreadyExistsException, is DirectoryNotEmptyException -> OpFailureReason.ALREADY_EXISTS
        is NoSuchFileException -> OpFailureReason.NOT_FOUND
        is AccessDeniedException -> OpFailureReason.DENIED
        else -> if (e.message?.contains("EXDEV") == true || e.message?.contains("cross-device", ignoreCase = true) == true) {
            OpFailureReason.CROSS_VOLUME
        } else {
            OpFailureReason.IO_ERROR
        }
    }
}

/** Para enviar un resultado por Binder: 0 = bien, n = ordinal + 1. */
object OpStatus {
    fun encode(reason: OpFailureReason?): Int = reason?.let { it.ordinal + 1 } ?: 0

    fun decode(code: Int): OpFailureReason? =
        if (code == 0) null else OpFailureReason.entries.getOrElse(code - 1) { OpFailureReason.IO_ERROR }
}

/** Cuando las zonas protegidas no están disponibles (Shizuku desconectado). */
object UnavailableMover : Mover {
    override fun move(src: Path, dst: Path) = OpFailureReason.DENIED
    override fun deleteTree(path: Path) = OpFailureReason.DENIED
}
