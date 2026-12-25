package com.luizk.navigator.core.trash

import com.luizk.navigator.core.fs.LocalFileSystem
import com.luizk.navigator.core.fs.OpFailureReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class TrashManagerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var storage: File
    private lateinit var trash: TrashManager
    private var now = 1_000L

    @Before
    fun setUp() {
        storage = tmp.newFolder("almacenamiento")
        trash = TrashManager(
            trashRoot = File(storage, ".navigator_trash").path,
            storageRoot = storage.path,
            fs = LocalFileSystem(),
            clock = { now++ },
        )
    }

    private fun write(rel: String, bytes: Int): File =
        File(storage, rel).also { it.parentFile?.mkdirs(); it.writeBytes(ByteArray(bytes) { 7 }) }

    @Test
    fun moverALaPapeleraConservaElContenidoYRegistraLaFicha() = runTest {
        val foto = write("DCIM/foto.jpg", 1_000)
        write("Cache/a.bin", 300)
        write("Cache/sub/b.bin", 200)

        val r = trash.moveToTrash(listOf(foto.path, File(storage, "Cache").path))

        assertTrue(r.failures.isEmpty())
        assertFalse(foto.exists())
        assertFalse(File(storage, "Cache").exists())
        val entries = trash.list()
        assertEquals(2, entries.size)
        val cache = entries.first { it.name == "Cache" }
        assertTrue(cache.isDirectory)
        assertEquals(2L, cache.files)
        assertEquals(500L, cache.bytes)
        assertEquals(File(storage, "Cache").path, cache.originalPath)
        val inTrash = File(trash.path, "${entries.first { it.name == "foto.jpg" }.id}/item/foto.jpg")
        assertEquals(1_000L, inTrash.length())
        assertTrue(File(trash.path, ".nomedia").exists())
    }

    @Test
    fun restauraEnLaRutaOriginalAunqueLaCarpetaYaNoExista() = runTest {
        val f = write("Docs/viejo/nota.txt", 10)
        val id = trash.moveToTrash(listOf(f.path)).trashed.single().id
        File(storage, "Docs").deleteRecursively()

        val r = trash.restore(listOf(id))

        assertTrue(r.allOk)
        assertEquals(10L, f.length())
        assertTrue(trash.list().isEmpty())
        assertFalse(File(trash.path, id).exists())
    }

    @Test
    fun restaurarNuncaSobrescribe() = runTest {
        val f = write("nota.txt", 10)
        val id = trash.moveToTrash(listOf(f.path)).trashed.single().id
        f.writeText("nuevo")

        val r = trash.restore(listOf(id))

        assertEquals(OpFailureReason.ALREADY_EXISTS, r.failures.single().reason)
        assertEquals("nuevo", f.readText())
        assertEquals(1, trash.list().size)
    }

    @Test
    fun eliminarSoloBorraLoElegido() = runTest {
        val a = write("a.bin", 1)
        val b = write("b.bin", 1)
        val ids = trash.moveToTrash(listOf(a.path, b.path)).trashed.associate { it.name to it.id }

        val r = trash.delete(listOf(ids.getValue("a.bin")))

        assertTrue(r.allOk)
        assertEquals(listOf("b.bin"), trash.list().map { it.name })
    }

    @Test
    fun vaciarBorraTodoYConservaNomedia() = runTest {
        trash.moveToTrash(listOf(write("a.bin", 1).path, write("x/b.bin", 1).parentFile!!.path))

        val r = trash.empty()

        assertTrue(r.allOk)
        assertTrue(trash.list().isEmpty())
        assertEquals(listOf(".nomedia"), File(trash.path).list()!!.toList())
    }

    @Test
    fun borrarDefinitivamenteNoSigueEnlaces() = runTest {
        val fuera = tmp.newFolder("fuera").also { File(it, "importante.txt").writeText("no borrar") }
        val carpeta = File(storage, "carpeta").apply { mkdirs() }
        val created = runCatching {
            Files.createSymbolicLink(File(carpeta, "enlace").toPath(), fuera.toPath())
        }.isSuccess
        assumeTrue("El sistema no permite crear enlaces simbólicos", created)

        trash.moveToTrash(listOf(carpeta.path))
        trash.empty()

        assertEquals("no borrar", File(fuera, "importante.txt").readText())
    }

    @Test
    fun protegeLaPapeleraYLaRaiz() = runTest {
        trash.moveToTrash(listOf(write("a.bin", 1).path))

        val r = trash.moveToTrash(listOf(trash.path, storage.path, File(trash.path, ".nomedia").path))

        assertEquals(List(3) { OpFailureReason.PROTECTED }, r.failures.map { it.reason })
        assertEquals(1, trash.list().size)
    }

    @Test
    fun fichaDanadaPermiteEliminarPeroNoRestaurar() = runTest {
        val id = trash.moveToTrash(listOf(write("a.bin", 5).path)).trashed.single().id
        File(trash.path, "$id/info.json").writeText("{roto")

        val entry = trash.list().single()
        assertNull(entry.originalPath)
        assertEquals("a.bin", entry.name)
        assertEquals(OpFailureReason.NOT_FOUND, trash.restore(listOf(id)).failures.single().reason)
        assertTrue(trash.delete(listOf(id)).allOk)
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun rechazaIdsQueSalenDeLaPapelera() = runTest {
        val f = write("a.bin", 1)
        val r = trash.delete(listOf("..", "../a.bin", ".nomedia", ""))
        assertEquals(4, r.failures.size)
        assertTrue(f.exists())
    }

    @Test
    fun siElMoverNoPuedeEntreVolumenesNoQuedaNadaAMedias() = runTest {
        val f = write("Android/data/com.app/cache/a.bin", 50)
        val crossVolume = object : com.luizk.navigator.core.fs.Mover {
            override fun move(src: java.nio.file.Path, dst: java.nio.file.Path) = OpFailureReason.CROSS_VOLUME
            override fun deleteTree(path: java.nio.file.Path) = null
        }
        val zoned = TrashManager(
            trashRoot = trash.path,
            storageRoot = storage.path,
            fs = LocalFileSystem(),
            clock = { now++ },
            moverFor = { p -> if (p.toString().contains("Android")) crossVolume else com.luizk.navigator.core.fs.LocalMover },
        )

        val r = zoned.moveToTrash(listOf(f.path))

        assertEquals(OpFailureReason.CROSS_VOLUME, r.failures.single().reason)
        assertTrue(f.exists())
        assertTrue(zoned.list().isEmpty())
    }

    @Test
    fun usaElListadoDelPadreSiNoPuedeLeerLosAtributos() = runTest {
        val f = write("Android/data/com.app/x.bin", 70)
        val blind = com.luizk.navigator.core.fs.Lstat { throw java.io.IOException("EACCES") }
        val zoned = TrashManager(trash.path, storage.path, LocalFileSystem(), lstat = blind, clock = { now++ })

        val r = zoned.moveToTrash(listOf(f.path))

        assertTrue(r.failures.isEmpty())
        assertEquals(70L, r.trashed.single().bytes)
    }

    @Test
    fun siElServicioMueveYNoRespondeNoSeBorraNada() = runTest {
        val f = write("Android/data/com.app/cache/importante.bin", 80)
        // Mueve de verdad y después informa un error, como un Binder que muere tras el rename.
        val lostReply = object : com.luizk.navigator.core.fs.Mover {
            override fun move(src: java.nio.file.Path, dst: java.nio.file.Path): OpFailureReason {
                com.luizk.navigator.core.fs.LocalMover.move(src, dst)
                return OpFailureReason.IO_ERROR
            }
            override fun deleteTree(path: java.nio.file.Path) = null
        }
        val zoned = TrashManager(trash.path, storage.path, LocalFileSystem(), clock = { now++ }, moverFor = { lostReply })

        val r = zoned.moveToTrash(listOf(f.path))

        assertTrue(r.failures.isEmpty())
        val entry = zoned.list().single()
        assertEquals(80L, File(trash.path, "${entry.id}/item/importante.bin").length())
    }
}
