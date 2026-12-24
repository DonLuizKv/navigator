package com.luizk.navigator.core.scan

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Escáner recursivo e iterativo (pila explícita, sin riesgo de desbordar la pila).
 *
 * - Nunca sigue enlaces simbólicos: se listan como entradas, sin recorrerlas.
 * - Incluye los archivos ocultos.
 * - Los directorios que no se pueden leer, o los marcados por [isRestricted], se
 *   registran como [ScanIssue] y no aportan bytes: no se inventan cifras.
 * - Es cancelable: comprueba la cancelación de la corrutina antes de cada directorio.
 */
class Scanner(
    private val fs: FileSystemGateway,
    private val isRestricted: (String) -> Boolean = { false },
    private val progressIntervalMs: Long = 150,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wallClockMs: () -> Long = System::currentTimeMillis,
) {

    suspend fun scan(rootPath: String, onProgress: (ScanProgress) -> Unit = {}): ScanResult {
        val start = clockMs()
        val root = ScanNode(rootPath, null, EntryType.DIRECTORY, 0, 0, 0)
        val visited = ArrayList<ScanNode>()
        val pending = ArrayDeque<ScanNode>().apply { addLast(root) }
        val issues = ArrayList<ScanIssue>()
        var files = 0L
        var directories = 0L
        var bytes = 0L
        var lastEmit = Long.MIN_VALUE

        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = pending.removeLast()
            visited += dir
            val path = dir.path

            if (dir !== root && isRestricted(path)) {
                dir.problem = ScanProblem.RESTRICTED
                issues += ScanIssue(path, ScanProblem.RESTRICTED)
                continue
            }

            val entries = try {
                fs.list(path)
            } catch (e: ListingException) {
                val problem = when (e.failure) {
                    ListingFailure.DENIED -> ScanProblem.DENIED
                    ListingFailure.NOT_FOUND, ListingFailure.IO_ERROR -> ScanProblem.IO_ERROR
                }
                dir.problem = problem
                issues += ScanIssue(path, problem)
                continue
            }

            val kids = ArrayList<ScanNode>(entries.size)
            for (e in entries) {
                val node = ScanNode(e.name, dir, e.type, e.size, e.allocated, e.lastModified)
                kids += node
                if (e.type == EntryType.DIRECTORY) {
                    directories++
                    pending.addLast(node)
                } else {
                    files++
                }
                bytes += e.allocated
            }
            dir.children = kids

            val now = clockMs()
            if (lastEmit == Long.MIN_VALUE || now - lastEmit >= progressIntervalMs) {
                lastEmit = now
                onProgress(ScanProgress(files, directories, bytes, path, now - start))
            }
        }

        // Los hijos siempre se visitan después que su padre: recorriendo al revés,
        // cada directorio ya tiene los totales de sus subdirectorios.
        for (i in visited.indices.reversed()) {
            val dir = visited[i]
            var size = dir.size
            var allocated = dir.allocated
            var count = 0L
            for (child in dir.children) {
                size += child.size
                allocated += child.allocated
                count += if (child.isDirectory) child.fileCount else 1
            }
            dir.size = size
            dir.allocated = allocated
            dir.fileCount = count
            if (dir.children.size > 1) {
                dir.children = dir.children.sortedByDescending { it.allocated }
            }
        }

        val elapsed = clockMs() - start
        onProgress(ScanProgress(files, directories, bytes, rootPath, elapsed))
        return ScanResult(root, issues, files, directories, elapsed, wallClockMs())
    }
}
