package com.luizk.navigator.core.analysis

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.scan.ScanNode
import com.luizk.navigator.core.scan.findDescendant
import java.util.PriorityQueue

enum class Category {
    IMAGES, VIDEOS, AUDIO, DOCUMENTS, ARCHIVES, APKS,

    /** Android/data y Android/obb: datos y cachés de apps en el almacenamiento compartido. */
    APP_DATA,

    /** Carpetas .thumbnails: miniaturas que la galería puede regenerar. */
    THUMBNAILS,

    /** Papeleras: la de Navigator y las ".Trash" de otras apps. */
    TRASH,
    OTHER,
}

/** Archivo del escaneo, ya aplanado. */
data class FileRef(val path: String, val size: Long, val allocated: Long, val lastModified: Long)

data class FolderRef(val path: String, val bytes: Long, val files: Long)

data class CategorySummary(
    val category: Category,
    val bytes: Long,
    val files: Long,
    /** Los archivos más grandes de la categoría. */
    val largest: List<FileRef>,
)

data class AnalysisResult(
    val categories: List<CategorySummary>,
    /** Los archivos más grandes de todo el escaneo. */
    val largest: List<FileRef>,
    /** Carpetas que más aportan a [Category.OTHER], agrupando por la carpeta que contiene cada archivo. */
    val otherFolders: List<FolderRef>,
    val totalBytes: Long,
    /** Carpetas Android/data/<paquete>/cache, de mayor a menor. Vacío si no se escaneó Android/data. */
    val appCaches: List<FolderRef> = emptyList(),
)

object Categorizer {
    private val byExtension: Map<String, Category> = buildMap {
        fun put(c: Category, vararg ext: String) = ext.forEach { put(it, c) }
        put(Category.IMAGES, "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng", "raw", "tif", "tiff", "svg", "avif")
        put(Category.VIDEOS, "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "wmv", "flv")
        put(Category.AUDIO, "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr", "mid", "midi", "wma")
        put(
            Category.DOCUMENTS,
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "csv", "epub", "md",
        )
        put(Category.ARCHIVES, "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")
        put(Category.APKS, "apk", "apks", "xapk", "apkm")
    }

    private val trashNames = setOf(".trash", ".navigator_trash")

    /** [relative] es la ruta respecto a la raíz del almacenamiento, separada por '/'. */
    fun categorize(relative: String): Category {
        val segments = relative.split('/').filter { it.isNotEmpty() }
        if (segments.dropLast(1).any { it.lowercase() in trashNames }) return Category.TRASH
        if (segments.size >= 3 && segments[0].equals("Android", ignoreCase = true) &&
            (segments[1].equals("data", ignoreCase = true) || segments[1].equals("obb", ignoreCase = true))
        ) {
            return Category.APP_DATA
        }
        if (segments.dropLast(1).any { it.equals(".thumbnails", ignoreCase = true) }) return Category.THUMBNAILS
        val name = segments.lastOrNull() ?: return Category.OTHER
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return Category.OTHER
        return byExtension[name.substring(dot + 1).lowercase()] ?: Category.OTHER
    }
}

object Analyzer {

    /** Recorre el árbol del escaneo una vez. Solo cuenta archivos (no directorios ni enlaces). */
    fun analyze(root: ScanNode, topFiles: Int = 100, topPerCategory: Int = 20, topFolders: Int = 15): AnalysisResult {
        val base = root.path.replace('\\', '/').trimEnd('/')
        val bytes = LongArray(Category.entries.size)
        val counts = LongArray(Category.entries.size)
        val perCategory = Category.entries.map { TopN<FileRef>(topPerCategory) { it.allocated } }
        val largest = TopN<FileRef>(topFiles) { it.allocated }
        val otherByFolder = HashMap<String, LongArray>()

        val pending = ArrayDeque<ScanNode>().apply { addLast(root) }
        while (pending.isNotEmpty()) {
            val dir = pending.removeLast()
            for (child in dir.children) {
                when (child.type) {
                    EntryType.DIRECTORY -> pending.addLast(child)
                    EntryType.FILE -> {
                        val path = child.path.replace('\\', '/')
                        val rel = path.removePrefix(base).trimStart('/')
                        val category = Categorizer.categorize(rel)
                        val ref = FileRef(path, child.size, child.allocated, child.lastModified)
                        bytes[category.ordinal] += child.allocated
                        counts[category.ordinal]++
                        perCategory[category.ordinal].offer(ref)
                        largest.offer(ref)
                        if (category == Category.OTHER) {
                            val folder = path.substringBeforeLast('/')
                            val acc = otherByFolder.getOrPut(folder) { LongArray(2) }
                            acc[0] += child.allocated
                            acc[1]++
                        }
                    }
                    else -> Unit // Enlaces y especiales: ni se siguen ni se cuentan como contenido.
                }
            }
        }

        val categories = Category.entries.map {
            CategorySummary(it, bytes[it.ordinal], counts[it.ordinal], perCategory[it.ordinal].sortedDescending())
        }.sortedByDescending { it.bytes }
        val folders = otherByFolder.entries
            .sortedByDescending { it.value[0] }
            .take(topFolders)
            .map { FolderRef(it.key, it.value[0], it.value[1]) }
        val caches = root.findDescendant("$base/Android/data")?.children.orEmpty()
            .filter { it.isDirectory && it.problem == null }
            .mapNotNull { pkg -> pkg.children.firstOrNull { it.isDirectory && it.name == "cache" && it.problem == null } }
            .filter { it.allocated > 0 }
            .sortedByDescending { it.allocated }
            .map { FolderRef(it.path.replace('\\', '/'), it.allocated, it.fileCount) }
        return AnalysisResult(categories, largest.sortedDescending(), folders, bytes.sum(), caches)
    }
}

/** Conserva los [limit] elementos con mayor [key] usando un montículo de mínimos. */
internal class TopN<T>(private val limit: Int, private val key: (T) -> Long) {
    private val heap = PriorityQueue<T>(compareBy(key))

    fun offer(item: T) {
        if (limit <= 0) return
        if (heap.size < limit) {
            heap.add(item)
        } else if (key(item) > key(heap.peek()!!)) {
            heap.poll()
            heap.add(item)
        }
    }

    fun sortedDescending(): List<T> = heap.sortedByDescending(key)
}
