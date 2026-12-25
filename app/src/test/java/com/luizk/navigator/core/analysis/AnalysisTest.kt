package com.luizk.navigator.core.analysis

import com.luizk.navigator.core.fs.LocalFileSystem
import com.luizk.navigator.core.scan.Scanner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.random.Random

class AnalysisTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun File.write(rel: String, bytes: ByteArray): File =
        File(this, rel).also { it.parentFile?.mkdirs(); it.writeBytes(bytes) }

    private fun File.write(rel: String, size: Int, seed: Int = 1): File = write(rel, Random(seed).nextBytes(size))

    // ---------- categorías ----------

    @Test
    fun categorizaPorRutaYExtension() {
        val c = Categorizer::categorize
        assertEquals(Category.IMAGES, c("DCIM/Camera/IMG_1.JPG"))
        assertEquals(Category.VIDEOS, c("Movies/clip.mp4"))
        assertEquals(Category.AUDIO, c("Music/a.opus"))
        assertEquals(Category.DOCUMENTS, c("Download/factura.pdf"))
        assertEquals(Category.ARCHIVES, c("Download/x.tar.gz"))
        assertEquals(Category.APKS, c("Download/app.apk"))
        assertEquals(Category.APP_DATA, c("Android/data/com.app/cache/x.jpg"))
        assertEquals(Category.APP_DATA, c("Android/obb/com.juego/main.obb"))
        assertEquals(Category.IMAGES, c("Android/media/com.whatsapp/foto.jpg"))
        assertEquals(Category.THUMBNAILS, c("DCIM/.thumbnails/123.jpg"))
        assertEquals(Category.TRASH, c(".navigator_trash/1-abc/item/foto.jpg"))
        assertEquals(Category.TRASH, c("Android/.Trash/com.sec.android.app.myfiles/x.mp4"))
        assertEquals(Category.OTHER, c("Download/sin_extension"))
        assertEquals(Category.OTHER, c(".config"))
        assertEquals(Category.OTHER, c("datos.bin"))
    }

    @Test
    fun resumeCategoriasGrandesYCarpetasDeOtros() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("DCIM/a.jpg", 3_000)
        root.write("DCIM/b.jpg", 1_000)
        root.write("Movies/v.mp4", 9_000)
        root.write("cache/x.bin", 5_000)
        root.write("cache/y.bin", 2_000)
        root.write("raro/z.dat", 500)

        val scan = Scanner(LocalFileSystem()).scan(root.path)
        val r = Analyzer.analyze(scan.root, topFiles = 3, topPerCategory = 1, topFolders = 5)

        val byCat = r.categories.associateBy { it.category }
        assertEquals(4_000L, byCat.getValue(Category.IMAGES).bytes)
        assertEquals(2L, byCat.getValue(Category.IMAGES).files)
        assertEquals(listOf("a.jpg"), byCat.getValue(Category.IMAGES).largest.map { File(it.path).name })
        assertEquals(7_500L, byCat.getValue(Category.OTHER).bytes)
        assertEquals(listOf(Category.VIDEOS, Category.OTHER, Category.IMAGES), r.categories.take(3).map { it.category })
        assertEquals(listOf("v.mp4", "x.bin", "a.jpg"), r.largest.map { File(it.path).name })
        assertEquals(listOf("cache", "raro"), r.otherFolders.map { File(it.path).name })
        assertEquals(7_000L, r.otherFolders.first().bytes)
        assertEquals(20_500L, r.totalBytes)
    }

    @Test
    fun listaLasCachesDeApps() = runTest {
        val root = tmp.newFolder("raiz")
        root.write("Android/data/com.a/cache/x.bin", 4_000)
        root.write("Android/data/com.a/files/keep.bin", 9_000)
        root.write("Android/data/com.b/cache/y.bin", 6_000)
        root.write("Android/data/com.c/files/z.bin", 1_000)

        val r = Analyzer.analyze(Scanner(LocalFileSystem()).scan(root.path).root)

        assertEquals(listOf("com.b", "com.a"), r.appCaches.map { File(it.path).parentFile!!.name })
        assertEquals(listOf(6_000L, 4_000L), r.appCaches.map { it.bytes })
    }

    // ---------- duplicados ----------

    private fun ref(f: File) = FileRef(f.path, f.length(), f.length(), 0)

    @Test
    fun encuentraDuplicadosExactosPequenosYGrandes() = runTest {
        val small = Random(7).nextBytes(10_000)
        val big = Random(8).nextBytes(300_000)
        val files = listOf(
            tmp.root.write("a/pequeno.bin", small),
            tmp.root.write("b/pequeno-copia.bin", small),
            tmp.root.write("a/grande.bin", big),
            tmp.root.write("b/grande-copia.bin", big),
            tmp.root.write("c/grande-otra.bin", big),
            tmp.root.write("unico.bin", 300_000, seed = 99),
        ).map(::ref)

        val r = DuplicateFinder().find(files, minSize = 1)

        assertEquals(2, r.groups.size)
        val bigGroup = r.groups.first()
        assertEquals(3, bigGroup.files.size)
        assertEquals(600_000L, bigGroup.wastedBytes)
        assertEquals(2, r.groups[1].files.size)
        assertEquals(610_000L, r.wastedBytes)
    }

    @Test
    fun mismoInicioYFinPeroDistintoEnMedioNoEsDuplicado() = runTest {
        val a = Random(1).nextBytes(500_000)
        val b = a.copyOf().also { it[250_000] = (it[250_000] + 1).toByte() }
        val files = listOf(tmp.root.write("a.bin", a), tmp.root.write("b.bin", b)).map(::ref)

        val r = DuplicateFinder().find(files, minSize = 1)

        assertTrue(r.groups.isEmpty())
    }

    @Test
    fun respetaElTamanoMinimoYOmiteVacios() = runTest {
        val files = listOf(
            tmp.root.write("a.bin", ByteArray(100)),
            tmp.root.write("b.bin", ByteArray(100)),
            tmp.root.write("v1", ByteArray(0)),
            tmp.root.write("v2", ByteArray(0)),
        ).map(::ref)

        assertTrue(DuplicateFinder().find(files, minSize = 1_000).groups.isEmpty())
        assertEquals(1, DuplicateFinder().find(files, minSize = 1).groups.size)
    }

    @Test
    fun cuentaLosIlegiblesSinRomper() = runTest {
        val bytes = ByteArray(1_000) { 3 }
        val ok = listOf(tmp.root.write("a.bin", bytes), tmp.root.write("b.bin", bytes)).map(::ref)
        val missing = FileRef(File(tmp.root, "borrado.bin").path, 1_000, 1_000, 0)

        val r = DuplicateFinder().find(ok + missing, minSize = 1)

        assertEquals(1, r.unreadable)
        assertEquals(1, r.groups.size)
    }

    @Test
    fun seCancela() = runTest {
        val bytes = ByteArray(1_000) { 1 }
        val files = (1..20).map { ref(tmp.root.write("f$it.bin", bytes)) }
        var calls = 0
        lateinit var job: Job
        val hasher = object : FileHasher {
            override val exactPartialLimit = 0L
            override suspend fun partial(path: String, size: Long): String {
                if (++calls == 3) job.cancel()
                return "p"
            }
            override suspend fun full(path: String): String = throw IOException("no debería llegar")
        }

        job = launch { DuplicateFinder(hasher).find(files, minSize = 1) }
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(3, calls)
    }

    // ---------- desglose ----------

    @Test
    fun desgloseSinDobleConteo() {
        val stats = SystemStats(
            appCodeBytes = 10_000,
            appDataBytes = 30_000, // incluye 8 000 de Android/data
            appCacheBytes = 4_000,
            sharedTotalBytes = 50_000,
            sharedAppBytes = 8_000,
        )

        val b = SpaceBreakdown.compute(usedBytes = 100_000, scannedBytes = 42_000, stats = stats)

        assertEquals(32_000L, b.appsPrivateBytes)
        assertEquals(8_000L, b.sharedNotScannedBytes)
        assertEquals(18_000L, b.systemBytes)
    }

    @Test
    fun desgloseNoMuestraCifrasQueNoCuadran() {
        val stats = SystemStats(1_000, 1_000, 0, sharedTotalBytes = 50_000, sharedAppBytes = 5_000)

        val b = SpaceBreakdown.compute(usedBytes = 40_000, scannedBytes = 60_000, stats = stats)

        assertNull(b.appsPrivateBytes)
        assertNull(b.sharedNotScannedBytes)
        assertNull(b.systemBytes)
    }
}
