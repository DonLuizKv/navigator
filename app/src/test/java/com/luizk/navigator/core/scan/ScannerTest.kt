package com.luizk.navigator.core.scan

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import com.luizk.navigator.core.fs.LocalFileSystem
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicInteger

class ScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun File.write(name: String, bytes: Int): File =
        File(this, name).also { it.parentFile?.mkdirs(); it.writeBytes(ByteArray(bytes)) }

    private fun ScanNode.child(name: String): ScanNode =
        children.firstOrNull { it.name == name } ?: error("No existe $name en $path")

    @Test
    fun sumaTamanosOrdenaDescendenteEIncluyeOcultos() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("pequeno.bin", 10)
        root.write("grande/a.bin", 3_000)
        root.write("grande/sub/b.bin", 2_000)
        root.write(".oculta/c.bin", 500)
        root.write(".nomedia", 1)

        val result = Scanner(LocalFileSystem()).scan(root.path)

        assertEquals(5_511L, result.root.allocated)
        assertEquals(5L, result.files)
        assertEquals(3L, result.directories)
        assertEquals(listOf("grande", ".oculta", "pequeno.bin", ".nomedia"), result.root.children.map { it.name })
        val grande = result.root.child("grande")
        assertEquals(5_000L, grande.allocated)
        assertEquals(2L, grande.fileCount)
        assertTrue(result.root.child(".oculta").isHidden)
        assertTrue(result.issues.isEmpty())
    }

    @Test
    fun noSigueEnlacesSimbolicos() = runTest {
        val outside = tmp.newFolder("fuera")
        outside.write("enorme.bin", 1_000_000)
        val root = tmp.newFolder("raiz")
        root.write("real.bin", 100)
        val link = Paths.get(root.path, "enlace")
        val created = runCatching { Files.createSymbolicLink(link, outside.toPath()) }.isSuccess
        assumeTrue("El sistema no permite crear enlaces simbólicos", created)

        val result = Scanner(LocalFileSystem()).scan(root.path)

        val node = result.root.child("enlace")
        assertEquals(EntryType.SYMLINK, node.type)
        assertTrue(node.children.isEmpty())
        assertTrue("No debe contar el destino del enlace", result.root.allocated < 1_000_000)
        assertEquals(2L, result.files) // real.bin y el propio enlace
    }

    @Test
    fun registraDirectoriosSinPermisoYSigueConElResto() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("bloqueada/secreto.bin", 9_999)
        root.write("libre/ok.bin", 50)
        val local = LocalFileSystem()
        val denied = File(root, "bloqueada").path
        val gateway = object : FileSystemGateway {
            override fun list(dirPath: String): List<FsEntry> {
                if (File(dirPath).path == denied) throw ListingException(dirPath, ListingFailure.DENIED)
                return local.list(dirPath)
            }
        }

        val result = Scanner(gateway).scan(root.path)

        assertEquals(ScanProblem.DENIED, result.root.child("bloqueada").problem)
        assertEquals(0L, result.root.child("bloqueada").allocated)
        assertEquals(50L, result.root.child("libre").allocated)
        assertEquals(1, result.issues.size)
        assertEquals(ScanProblem.DENIED, result.issues.single().problem)
    }

    @Test
    fun zonasRestringidasSeReportanSinContarse() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("Android/data/com.app/cache.bin", 7_000)
        root.write("Android/media/foto.jpg", 300)

        val result = Scanner(
            LocalFileSystem(),
            isRestricted = { File(it).name == "data" && File(it).parentFile?.name == "Android" },
        ).scan(root.path)

        val android = result.root.child("Android")
        val data = android.child("data")
        assertEquals(ScanProblem.RESTRICTED, data.problem)
        assertTrue(data.children.isEmpty())
        assertEquals(300L, android.allocated)
        assertNull(android.child("media").problem)
        assertEquals(listOf(ScanProblem.RESTRICTED), result.issues.map { it.problem })
    }

    @Test
    fun seCancelaEntreDirectorios() = runTest {
        val root = tmp.newFolder("raiz")
        repeat(20) { root.write("d$it/f.bin", 1) }
        val local = LocalFileSystem()
        val calls = AtomicInteger()
        lateinit var job: Job
        val gateway = object : FileSystemGateway {
            override fun list(dirPath: String): List<FsEntry> {
                if (calls.incrementAndGet() == 3) job.cancel()
                return local.list(dirPath)
            }
        }

        job = launch { Scanner(gateway).scan(root.path) }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(3, calls.get())
    }

    @Test
    fun informaProgresoFinalConLosTotales() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("a/1.bin", 10)
        root.write("b/2.bin", 20)
        val updates = mutableListOf<ScanProgress>()

        val result = Scanner(LocalFileSystem()).scan(root.path) { updates += it }

        val last = updates.lastOrNull()
        assertNotNull(last)
        assertEquals(result.files, last!!.files)
        assertEquals(result.directories, last.directories)
    }
}
