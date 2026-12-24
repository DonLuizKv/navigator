package com.luizk.navigator.core.fs

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class Usage(val bytes: Long, val files: Long, val unreadable: Int)

object DiskUsage {

    /**
     * Bytes en disco y número de archivos de [entry] (si es carpeta, de todo su contenido).
     * No sigue enlaces simbólicos. Las carpetas ilegibles se cuentan en [Usage.unreadable].
     */
    suspend fun measure(fs: FileSystemGateway, entry: FsEntry): Usage {
        if (entry.type != EntryType.DIRECTORY) return Usage(entry.allocated, 1, 0)
        var bytes = entry.allocated
        var files = 0L
        var unreadable = 0
        val pending = ArrayDeque<String>().apply { addLast(entry.path) }
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = pending.removeLast()
            val children = try {
                fs.list(dir)
            } catch (_: ListingException) {
                unreadable++
                continue
            }
            for (c in children) {
                bytes += c.allocated
                if (c.type == EntryType.DIRECTORY) pending.addLast(c.path) else files++
            }
        }
        return Usage(bytes, files, unreadable)
    }
}
