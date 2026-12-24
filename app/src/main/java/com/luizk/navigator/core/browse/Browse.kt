package com.luizk.navigator.core.browse

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * Entrada del explorador. [totalBytes] y [fileCount] vienen del último escaneo para las
 * carpetas (null si no se escaneó); en archivos [totalBytes] es su tamaño en disco.
 */
data class BrowserItem(
    val entry: FsEntry,
    val totalBytes: Long?,
    val fileCount: Long?,
) {
    val isDirectory: Boolean get() = entry.type == EntryType.DIRECTORY
}

enum class SortField { SIZE, NAME, DATE }

data class SortOrder(val field: SortField = SortField.SIZE, val descending: Boolean = true)

object Sorting {
    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("es")).apply {
        strength = Collator.SECONDARY // Ignora mayúsculas, distingue acentos solo como desempate.
    }

    /** Carpetas primero; dentro de cada grupo, según [order]. Desempate por nombre. */
    fun sort(items: List<BrowserItem>, order: SortOrder): List<BrowserItem> {
        val byName = Comparator<BrowserItem> { a, b -> collator.compare(a.entry.name, b.entry.name) }
        val primary: Comparator<BrowserItem> = when (order.field) {
            SortField.NAME -> byName
            SortField.SIZE -> compareBy { it.totalBytes ?: -1L }
            SortField.DATE -> compareBy { it.entry.lastModified }
        }
        val directed = if (order.descending) primary.reversed() else primary
        return items.sortedWith(
            compareByDescending<BrowserItem> { it.isDirectory }
                .then(directed)
                .then(byName),
        )
    }
}

/** Búsqueda por nombre, sin distinguir mayúsculas ni acentos. */
object NameSearch {

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)

    /**
     * Recorre [root] (sin seguir enlaces) y devuelve las entradas cuyo nombre contiene
     * [query]. Se detiene al llegar a [limit]. Las carpetas ilegibles se saltan.
     */
    suspend fun search(
        fs: FileSystemGateway,
        root: String,
        query: String,
        limit: Int = 500,
        isRestricted: (String) -> Boolean = { false },
    ): SearchResult {
        val needle = normalize(query.trim())
        if (needle.isEmpty()) return SearchResult(emptyList(), truncated = false, skipped = 0)
        val matches = ArrayList<FsEntry>()
        val pending = ArrayDeque<String>().apply { addLast(root) }
        var skipped = 0
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = pending.removeFirst()
            if (dir != root && isRestricted(dir)) {
                skipped++
                continue
            }
            val entries = try {
                fs.list(dir)
            } catch (_: ListingException) {
                skipped++
                continue
            }
            for (e in entries) {
                if (normalize(e.name).contains(needle)) {
                    matches += e
                    if (matches.size >= limit) return SearchResult(matches, truncated = true, skipped = skipped)
                }
                if (e.type == EntryType.DIRECTORY) pending.addLast(e.path)
            }
        }
        return SearchResult(matches, truncated = false, skipped = skipped)
    }
}

data class SearchResult(val matches: List<FsEntry>, val truncated: Boolean, val skipped: Int)
