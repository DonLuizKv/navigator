package com.luizk.navigator.core.browse

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.LocalFileSystem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class BrowseTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun item(name: String, dir: Boolean, size: Long?, date: Long = 0) = BrowserItem(
        FsEntry("/r/$name", name, if (dir) EntryType.DIRECTORY else EntryType.FILE, size ?: 0, size ?: 0, date),
        totalBytes = size,
        fileCount = null,
    )

    @Test
    fun carpetasPrimeroYLuegoPorTamano() {
        val items = listOf(item("b.txt", false, 10), item("Zeta", true, 5), item("a.txt", false, 99), item("Alfa", true, 50))

        val sorted = Sorting.sort(items, SortOrder(SortField.SIZE, descending = true)).map { it.entry.name }

        assertEquals(listOf("Alfa", "Zeta", "a.txt", "b.txt"), sorted)
    }

    @Test
    fun tamanoDesconocidoVaAlFinal() {
        val items = listOf(item("sin", true, null), item("con", true, 1))
        assertEquals(listOf("con", "sin"), Sorting.sort(items, SortOrder(SortField.SIZE, true)).map { it.entry.name })
    }

    @Test
    fun ordenaPorNombreSinDistinguirMayusculasNiAcentos() {
        val items = listOf(item("Ñu", false, 1), item("árbol", false, 1), item("Banco", false, 1), item("nube", false, 1))
        assertEquals(
            listOf("árbol", "Banco", "nube", "Ñu"),
            Sorting.sort(items, SortOrder(SortField.NAME, descending = false)).map { it.entry.name },
        )
    }

    @Test
    fun ordenaPorFecha() {
        val items = listOf(item("viejo", false, 1, date = 1), item("nuevo", false, 1, date = 9))
        assertEquals(listOf("nuevo", "viejo"), Sorting.sort(items, SortOrder(SortField.DATE, true)).map { it.entry.name })
    }

    @Test
    fun buscaSinAcentosNiMayusculasIncluyendoOcultos() = runTest {
        File(tmp.root, "Música/Canción.mp3").apply { parentFile!!.mkdirs(); writeText("x") }
        File(tmp.root, ".oculta/cancion-2.mp3").apply { parentFile!!.mkdirs(); writeText("x") }
        File(tmp.root, "otro.txt").writeText("x")

        val r = NameSearch.search(LocalFileSystem(), tmp.root.path, "CANCION")

        assertEquals(setOf("Canción.mp3", "cancion-2.mp3"), r.matches.map { it.name }.toSet())
    }

    @Test
    fun respetaElLimite() = runTest {
        repeat(10) { File(tmp.root, "foto$it.jpg").writeText("x") }
        val r = NameSearch.search(LocalFileSystem(), tmp.root.path, "foto", limit = 3)
        assertEquals(3, r.matches.size)
        assertTrue(r.truncated)
    }

    @Test
    fun noEntraEnEnlaces() = runTest {
        val fuera = tmp.newFolder("fuera").also { File(it, "secreto.txt").writeText("x") }
        val raiz = tmp.newFolder("raiz")
        assumeTrue(runCatching { Files.createSymbolicLink(File(raiz, "enlace").toPath(), fuera.toPath()) }.isSuccess)

        val r = NameSearch.search(LocalFileSystem(), raiz.path, "secreto")

        assertTrue(r.matches.isEmpty())
    }
}
