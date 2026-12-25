package com.luizk.navigator.core.analysis

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Huellas SHA-256 de archivos. Lanza IOException si no se pueden leer. */
interface FileHasher {
    /** Hasta este tamaño la huella parcial lee el archivo entero y ya es exacta. */
    val exactPartialLimit: Long

    /** Huella del principio y el final del archivo (y su tamaño). */
    suspend fun partial(path: String, size: Long): String

    /** Huella de todo el contenido. */
    suspend fun full(path: String): String
}

class Sha256Hasher(private val chunk: Int = CHUNK) : FileHasher {

    override val exactPartialLimit: Long get() = 2L * chunk

    override suspend fun partial(path: String, size: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(size.toString().toByteArray())
        RandomAccessFile(path, "r").use { f ->
            // readFully: si el archivo cambió de tamaño, falla (EOFException) en vez de dar una huella falsa.
            val buf = ByteArray(chunk)
            val head = chunk.toLong().coerceAtMost(size).toInt()
            f.readFully(buf, 0, head)
            md.update(buf, 0, head)
            if (size > chunk) {
                val start = (size - chunk).coerceAtLeast(chunk.toLong())
                val tail = (size - start).toInt()
                f.seek(start)
                f.readFully(buf, 0, tail)
                md.update(buf, 0, tail)
            }
        }
        return md.digest().toHex()
    }

    override suspend fun full(path: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(path, "r").use { f ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = f.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    companion object {
        const val CHUNK = 64 * 1024
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

data class DuplicateGroup(val size: Long, val hash: String, val files: List<FileRef>) {
    /** Espacio que se recuperaría dejando una sola copia. */
    val wastedBytes: Long get() = files.drop(1).sumOf { it.allocated }
}

enum class DuplicateStage { SIZE, PARTIAL, FULL }

data class DuplicateProgress(val stage: DuplicateStage, val done: Int, val total: Int)

data class DuplicateResult(val groups: List<DuplicateGroup>, val unreadable: Int, val candidates: Int) {
    val wastedBytes: Long get() = groups.sumOf { it.wastedBytes }
}

/**
 * Busca duplicados en tres pasos: mismo tamaño → misma huella parcial → mismo SHA-256 completo.
 * Solo devuelve grupos; nunca decide qué copia conservar.
 */
class DuplicateFinder(private val hasher: FileHasher = Sha256Hasher()) {

    suspend fun find(
        files: List<FileRef>,
        minSize: Long,
        onProgress: (DuplicateProgress) -> Unit = {},
    ): DuplicateResult {
        val bySize = files.asSequence()
            .filter { it.size >= minSize && it.size > 0 }
            .groupBy { it.size }
            .values
            .filter { it.size > 1 }
        val candidates = bySize.sumOf { it.size }
        onProgress(DuplicateProgress(DuplicateStage.SIZE, candidates, candidates))

        var unreadable = 0
        var done = 0
        val groups = ArrayList<DuplicateGroup>()
        val toHashFully = ArrayList<List<FileRef>>()
        val exactByPartial = ArrayList<Pair<String, List<FileRef>>>()

        for (sameSize in bySize) {
            val byPartial = HashMap<String, MutableList<FileRef>>()
            for (f in sameSize) {
                currentCoroutineContext().ensureActive()
                try {
                    byPartial.getOrPut(hasher.partial(f.path, f.size)) { mutableListOf() } += f
                } catch (_: IOException) {
                    unreadable++
                }
                onProgress(DuplicateProgress(DuplicateStage.PARTIAL, ++done, candidates))
            }
            for ((partial, list) in byPartial) {
                if (list.size < 2) continue
                // Si la huella parcial cubrió el archivo entero, ya es exacta.
                if (list.first().size <= hasher.exactPartialLimit) exactByPartial += partial to list else toHashFully += list
            }
        }
        exactByPartial.forEach { (hash, list) -> groups += DuplicateGroup(list.first().size, hash, list) }

        val fullTotal = toHashFully.sumOf { it.size }
        var fullDone = 0
        for (list in toHashFully) {
            val byFull = HashMap<String, MutableList<FileRef>>()
            for (f in list) {
                currentCoroutineContext().ensureActive()
                try {
                    byFull.getOrPut(hasher.full(f.path)) { mutableListOf() } += f
                } catch (_: IOException) {
                    unreadable++
                }
                onProgress(DuplicateProgress(DuplicateStage.FULL, ++fullDone, fullTotal))
            }
            byFull.forEach { (hash, same) -> if (same.size > 1) groups += DuplicateGroup(same.first().size, hash, same) }
        }

        return DuplicateResult(
            groups = groups.map { g -> g.copy(files = g.files.sortedBy { it.path }) }.sortedByDescending { it.wastedBytes },
            unreadable = unreadable,
            candidates = candidates,
        )
    }
}
