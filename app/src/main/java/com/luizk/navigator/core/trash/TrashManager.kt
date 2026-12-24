package com.luizk.navigator.core.trash

import com.luizk.navigator.core.fs.DiskUsage
import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.Lstat
import com.luizk.navigator.core.fs.NioLstat
import com.luizk.navigator.core.fs.OpFailure
import com.luizk.navigator.core.fs.OpFailureReason
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.random.Random

/**
 * Un elemento en la papelera. [originalPath] es null si su `info.json` falta o está dañado:
 * entonces solo se puede eliminar, no restaurar.
 */
@Serializable
data class TrashEntry(
    val id: String,
    val name: String,
    val originalPath: String?,
    val deletedAt: Long,
    val bytes: Long,
    val files: Long,
    val isDirectory: Boolean,
)

data class TrashResult(val trashed: List<TrashEntry>, val failures: List<OpFailure>)

data class TrashOpResult(val done: List<String>, val failures: List<OpFailure>) {
    val allOk: Boolean get() = failures.isEmpty()
}

/**
 * Papelera propia dentro del mismo volumen, para que mover sea un simple rename.
 *
 * ```
 * <trashRoot>/
 *   .nomedia                 la galería no indexa lo que hay aquí
 *   <id>/info.json           ruta original, fecha y tamaño
 *   <id>/item/<nombre>       el archivo o la carpeta
 * ```
 *
 * Nada se borra de forma definitiva salvo con [delete] o [empty], que el usuario confirma.
 * Restaurar nunca sobrescribe: si la ruta original está ocupada, el elemento sigue en la papelera.
 * El borrado definitivo no sigue enlaces simbólicos: elimina el enlace, no su destino.
 */
class TrashManager(
    trashRoot: String,
    private val storageRoot: String,
    private val fs: FileSystemGateway,
    private val lstat: Lstat = NioLstat,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val root: Path = Paths.get(trashRoot).toAbsolutePath().normalize()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    val path: String get() = root.toString()

    /** true si [path] es la papelera o algo dentro de ella. */
    fun contains(path: String): Boolean = Paths.get(path).toAbsolutePath().normalize().startsWith(root)

    suspend fun moveToTrash(paths: List<String>): TrashResult {
        ensureRoot()
        val storage = Paths.get(storageRoot).toAbsolutePath().normalize()
        val trashed = ArrayList<TrashEntry>()
        val failures = ArrayList<OpFailure>()
        for (p in paths) {
            val src = Paths.get(p).toAbsolutePath().normalize()
            if (src.startsWith(root) || root.startsWith(src) || src == storage) {
                failures += OpFailure(p, OpFailureReason.PROTECTED)
                continue
            }
            val entry = try {
                fsEntry(src)
            } catch (_: IOException) {
                failures += OpFailure(p, OpFailureReason.NOT_FOUND)
                continue
            }
            val usage = DiskUsage.measure(fs, entry)
            val id = newId()
            val holder = root.resolve(id)
            val target = holder.resolve(ITEM_DIR).resolve(entry.name)
            val info = TrashEntry(
                id = id,
                name = entry.name,
                originalPath = src.toString(),
                deletedAt = clock(),
                bytes = usage.bytes,
                files = usage.files,
                isDirectory = entry.type == EntryType.DIRECTORY,
            )
            try {
                Files.createDirectories(target.parent)
                // Primero la ficha: si el proceso muere a mitad, el elemento sigue siendo restaurable.
                Files.write(holder.resolve(INFO_FILE), json.encodeToString(TrashEntry.serializer(), info).toByteArray())
                Files.move(src, target, LinkOption.NOFOLLOW_LINKS)
                trashed += info
            } catch (e: IOException) {
                deleteTree(holder)
                failures += OpFailure(p, reasonOf(e))
            } catch (_: SecurityException) {
                deleteTree(holder)
                failures += OpFailure(p, OpFailureReason.DENIED)
            }
        }
        return TrashResult(trashed, failures)
    }

    /** Contenido de la papelera, del más reciente al más antiguo. */
    suspend fun list(): List<TrashEntry> {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return emptyList()
        val out = ArrayList<TrashEntry>()
        Files.newDirectoryStream(root).use { stream ->
            for (holder in stream) {
                if (!Files.isDirectory(holder, LinkOption.NOFOLLOW_LINKS)) continue
                out += readEntry(holder)
            }
        }
        return out.sortedByDescending { it.deletedAt }
    }

    suspend fun restore(ids: List<String>): TrashOpResult {
        val done = ArrayList<String>()
        val failures = ArrayList<OpFailure>()
        for (id in ids) {
            val holder = holderOf(id)
            val entry = holder?.let { readEntry(it) }
            val original = entry?.originalPath?.let { Paths.get(it) }
            if (holder == null || entry == null || original == null) {
                failures += OpFailure(id, OpFailureReason.NOT_FOUND)
                continue
            }
            val item = holder.resolve(ITEM_DIR).resolve(entry.name)
            if (Files.exists(original, LinkOption.NOFOLLOW_LINKS)) {
                failures += OpFailure(id, OpFailureReason.ALREADY_EXISTS)
                continue
            }
            try {
                original.parent?.let { Files.createDirectories(it) }
                Files.move(item, original, LinkOption.NOFOLLOW_LINKS)
                deleteTree(holder)
                done += id
            } catch (e: IOException) {
                failures += OpFailure(id, reasonOf(e))
            }
        }
        return TrashOpResult(done, failures)
    }

    /** Borrado definitivo de elementos concretos de la papelera. */
    fun delete(ids: List<String>): TrashOpResult {
        val done = ArrayList<String>()
        val failures = ArrayList<OpFailure>()
        for (id in ids) {
            val holder = holderOf(id)
            if (holder == null) {
                failures += OpFailure(id, OpFailureReason.NOT_FOUND)
                continue
            }
            try {
                deleteTree(holder, strict = true)
                done += id
            } catch (e: IOException) {
                failures += OpFailure(id, reasonOf(e))
            }
        }
        return TrashOpResult(done, failures)
    }

    /** Vacía la papelera entera, incluidos los elementos sin ficha. Conserva `.nomedia`. */
    fun empty(): TrashOpResult {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return TrashOpResult(emptyList(), emptyList())
        val ids = Files.newDirectoryStream(root).use { s -> s.map { it.fileName.toString() } }
            .filter { it != NOMEDIA }
        return delete(ids)
    }

    // ---------- internos ----------

    private fun ensureRoot() {
        Files.createDirectories(root)
        val nomedia = root.resolve(NOMEDIA)
        if (!Files.exists(nomedia, LinkOption.NOFOLLOW_LINKS)) Files.createFile(nomedia)
    }

    private fun fsEntry(path: Path): FsEntry {
        val st = lstat.lstat(path)
        return FsEntry(path.toString(), path.fileName.toString(), st.type, st.size, st.allocated, st.lastModified)
    }

    private fun holderOf(id: String): Path? {
        if (id.isEmpty() || id.contains('/') || id.contains('\\') || id == "." || id == ".." || id == NOMEDIA) return null
        val holder = root.resolve(id)
        return holder.takeIf { Files.exists(it, LinkOption.NOFOLLOW_LINKS) }
    }

    private suspend fun readEntry(holder: Path): TrashEntry {
        val id = holder.fileName.toString()
        val info = holder.resolve(INFO_FILE)
        val parsed = runCatching {
            json.decodeFromString(TrashEntry.serializer(), String(Files.readAllBytes(info))).copy(id = id)
        }.getOrNull()
        if (parsed != null) return parsed

        // Sin ficha válida: se muestra lo que haya para poder eliminarlo.
        val item = runCatching {
            Files.newDirectoryStream(holder.resolve(ITEM_DIR)).use { it.firstOrNull() }
        }.getOrNull() ?: holder
        val entry = runCatching { fsEntry(item) }.getOrNull()
        val usage = entry?.let { DiskUsage.measure(fs, it) }
        return TrashEntry(
            id = id,
            name = item.fileName.toString(),
            originalPath = null,
            deletedAt = runCatching { Files.getLastModifiedTime(holder, LinkOption.NOFOLLOW_LINKS).toMillis() }.getOrDefault(0L),
            bytes = usage?.bytes ?: 0L,
            files = usage?.files ?: 0L,
            isDirectory = entry?.type == EntryType.DIRECTORY,
        )
    }

    private fun newId(): String = "${clock()}-${Random.nextInt(0x100000, 0xFFFFFF).toString(16)}"

    private fun reasonOf(e: IOException): OpFailureReason = when (e) {
        is FileAlreadyExistsException -> OpFailureReason.ALREADY_EXISTS
        is NoSuchFileException -> OpFailureReason.NOT_FOUND
        is AccessDeniedException -> OpFailureReason.DENIED
        else -> OpFailureReason.IO_ERROR
    }

    companion object {
        const val INFO_FILE = "info.json"
        const val ITEM_DIR = "item"
        const val NOMEDIA = ".nomedia"

        /**
         * Borra un árbol sin seguir enlaces: walkFileTree sin FOLLOW_LINKS entrega los enlaces
         * (también los de carpeta) como archivos, y se borra el enlace en sí.
         */
        fun deleteTree(path: Path, strict: Boolean = false) {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return
            try {
                Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        Files.delete(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                        if (exc != null) throw exc
                        Files.delete(dir)
                        return FileVisitResult.CONTINUE
                    }
                })
            } catch (e: IOException) {
                if (strict) throw e
            }
        }
    }
}
