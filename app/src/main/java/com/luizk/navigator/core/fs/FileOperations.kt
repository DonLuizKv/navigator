package com.luizk.navigator.core.fs

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths

enum class OpFailureReason {
    /** Ya existe algo con ese nombre en el destino; nunca se sobrescribe. */
    ALREADY_EXISTS,
    INVALID_NAME,

    /** Mover una carpeta dentro de sí misma o de una subcarpeta suya. */
    INTO_ITSELF,

    /** El origen ya está en la carpeta de destino. */
    SAME_LOCATION,
    NOT_FOUND,
    DENIED,

    /** La papelera, una carpeta que la contiene o la raíz del almacenamiento. */
    PROTECTED,

    /** Mover una carpeta con contenido a otro volumen no está soportado. */
    CROSS_VOLUME,
    IO_ERROR,
}

data class OpFailure(val path: String, val reason: OpFailureReason)

/** Resultado de una operación por lotes: lo que se hizo y lo que no, sin abortar el resto. */
data class OpResult(val done: List<Pair<String, String>>, val failures: List<OpFailure>) {
    val allOk: Boolean get() = failures.isEmpty()
}

/**
 * Renombrar y mover. Reglas de seguridad:
 * - Nunca sobrescribe: si el destino existe, esa entrada falla con [OpFailureReason.ALREADY_EXISTS].
 * - No sigue enlaces simbólicos: se mueve o renombra el enlace, no su destino.
 * - Valida el lote completo por entrada; un fallo no detiene a las demás.
 */
class FileOperations {

    fun rename(path: String, newName: String): OpResult {
        val src = Paths.get(path)
        val name = newName.trim()
        nameProblem(name)?.let { return OpResult(emptyList(), listOf(OpFailure(path, it))) }
        if (name == src.fileName.toString()) return OpResult(emptyList(), emptyList())
        val dst = src.resolveSibling(name)
        val reason = if (name.equals(src.fileName.toString(), ignoreCase = true)) {
            // El almacenamiento compartido de Android no distingue mayúsculas: "foto" y "Foto"
            // son la misma entrada. Se pasa por un nombre temporal para cambiar solo la caja.
            val tmp = src.resolveSibling(".navigator-rename-" + System.nanoTime())
            moveOne(src, tmp) ?: moveOne(tmp, dst)?.also { moveOne(tmp, src) }
        } else {
            moveOne(src, dst)
        }
        return if (reason == null) {
            OpResult(listOf(path to dst.toString()), emptyList())
        } else {
            OpResult(emptyList(), listOf(OpFailure(path, reason)))
        }
    }

    fun move(paths: List<String>, targetDir: String): OpResult {
        val target = Paths.get(targetDir).toAbsolutePath().normalize()
        val done = ArrayList<Pair<String, String>>()
        val failures = ArrayList<OpFailure>()
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return OpResult(emptyList(), paths.map { OpFailure(it, OpFailureReason.NOT_FOUND) })
        }
        for (path in paths) {
            val src = Paths.get(path).toAbsolutePath().normalize()
            val reason = when {
                src.parent == target -> OpFailureReason.SAME_LOCATION
                target.startsWith(src) -> OpFailureReason.INTO_ITSELF
                else -> null
            }
            if (reason != null) {
                failures += OpFailure(path, reason)
                continue
            }
            val dst = target.resolve(src.fileName.toString())
            when (val r = moveOne(src, dst)) {
                null -> done += path to dst.toString()
                else -> failures += OpFailure(path, r)
            }
        }
        return OpResult(done, failures)
    }

    /** @return null si salió bien, o el motivo del fallo. */
    private fun moveOne(src: Path, dst: Path): OpFailureReason? {
        if (!Files.exists(src, LinkOption.NOFOLLOW_LINKS)) return OpFailureReason.NOT_FOUND
        if (Files.exists(dst, LinkOption.NOFOLLOW_LINKS)) return OpFailureReason.ALREADY_EXISTS
        return try {
            // Sin REPLACE_EXISTING: si aparece algo en dst entre la comprobación y el movimiento,
            // Files.move falla en vez de sobrescribir. NOFOLLOW_LINKS mueve el propio enlace.
            Files.move(src, dst, LinkOption.NOFOLLOW_LINKS)
            null
        } catch (_: FileAlreadyExistsException) {
            OpFailureReason.ALREADY_EXISTS
        } catch (_: NoSuchFileException) {
            OpFailureReason.NOT_FOUND
        } catch (_: AccessDeniedException) {
            OpFailureReason.DENIED
        } catch (_: SecurityException) {
            OpFailureReason.DENIED
        } catch (_: DirectoryNotEmptyException) {
            OpFailureReason.CROSS_VOLUME
        } catch (_: IOException) {
            OpFailureReason.IO_ERROR
        }
    }

    companion object {
        private val forbidden = Regex("""[/\\\u0000]""")

        /** Valida un nombre de archivo para el almacenamiento compartido (FAT/exFAT/FUSE). */
        fun nameProblem(name: String): OpFailureReason? = when {
            name.isEmpty() || name == "." || name == ".." -> OpFailureReason.INVALID_NAME
            forbidden.containsMatchIn(name) -> OpFailureReason.INVALID_NAME
            name.toByteArray(Charsets.UTF_8).size > 255 -> OpFailureReason.INVALID_NAME
            else -> null
        }
    }
}

