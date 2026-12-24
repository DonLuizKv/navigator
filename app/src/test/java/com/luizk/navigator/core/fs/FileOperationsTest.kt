package com.luizk.navigator.core.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class FileOperationsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val ops = FileOperations()

    private fun File.write(name: String, text: String = "x"): File =
        File(this, name).also { it.parentFile?.mkdirs(); it.writeText(text) }

    @Test
    fun renombraArchivo() {
        val f = tmp.root.write("viejo.txt", "hola")

        val r = ops.rename(f.path, "nuevo.txt")

        assertTrue(r.allOk)
        assertFalse(f.exists())
        assertEquals("hola", File(tmp.root, "nuevo.txt").readText())
    }

    @Test
    fun renombrarNuncaSobrescribe() {
        val a = tmp.root.write("a.txt", "A")
        tmp.root.write("b.txt", "B")

        val r = ops.rename(a.path, "b.txt")

        assertEquals(OpFailureReason.ALREADY_EXISTS, r.failures.single().reason)
        assertEquals("A", a.readText())
        assertEquals("B", File(tmp.root, "b.txt").readText())
    }

    @Test
    fun cambiaSoloMayusculas() {
        val f = tmp.root.write("foto.jpg")

        val r = ops.rename(f.path, "Foto.jpg")

        assertTrue(r.allOk)
        assertEquals(listOf("Foto.jpg"), tmp.root.list()!!.toList())
    }

    @Test
    fun rechazaNombresInvalidos() {
        val f = tmp.root.write("a.txt")
        for (bad in listOf("", "  ", ".", "..", "a/b", "a\\b", "x".repeat(256))) {
            assertEquals(bad, OpFailureReason.INVALID_NAME, ops.rename(f.path, bad).failures.single().reason)
        }
        assertTrue(f.exists())
    }

    @Test
    fun mueveVariosYReportaConflictosSinSobrescribir() {
        val src = tmp.newFolder("origen")
        val dst = tmp.newFolder("destino")
        val a = src.write("a.txt", "A")
        val b = src.write("b.txt", "B-origen")
        val carpeta = File(src, "carpeta").also { it.write("dentro.txt") }
        dst.write("b.txt", "B-destino")

        val r = ops.move(listOf(a.path, b.path, carpeta.path), dst.path)

        assertEquals(2, r.done.size)
        assertEquals(OpFailureReason.ALREADY_EXISTS, r.failures.single().reason)
        assertEquals("A", File(dst, "a.txt").readText())
        assertTrue(File(dst, "carpeta/dentro.txt").exists())
        assertEquals("B-destino", File(dst, "b.txt").readText())
        assertEquals("B-origen", b.readText())
    }

    @Test
    fun noMueveUnaCarpetaDentroDeSiMisma() {
        val padre = tmp.newFolder("padre")
        val hija = File(padre, "hija").apply { mkdirs() }

        assertEquals(OpFailureReason.INTO_ITSELF, ops.move(listOf(padre.path), hija.path).failures.single().reason)
        assertEquals(OpFailureReason.INTO_ITSELF, ops.move(listOf(padre.path), padre.path).failures.single().reason)
        assertEquals(OpFailureReason.SAME_LOCATION, ops.move(listOf(hija.path), padre.path).failures.single().reason)
        assertTrue(hija.exists())
    }

    @Test
    fun mueveElEnlaceYNoSuDestino() {
        val real = tmp.newFolder("real").also { it.write("dato.bin") }
        val link = File(tmp.root, "enlace")
        assumeTrue(runCatching { Files.createSymbolicLink(link.toPath(), real.toPath()) }.isSuccess)
        val dst = tmp.newFolder("destino")

        val r = ops.move(listOf(link.path), dst.path)

        assertTrue(r.allOk)
        assertTrue(Files.isSymbolicLink(File(dst, "enlace").toPath()))
        assertTrue(File(real, "dato.bin").exists())
    }
}
