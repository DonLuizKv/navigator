package com.luizk.navigator.core.remote

import com.luizk.navigator.core.fs.EntryType
import com.luizk.navigator.core.fs.FileSystemGateway
import com.luizk.navigator.core.fs.FsEntry
import com.luizk.navigator.core.fs.ListingException
import com.luizk.navigator.core.fs.ListingFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class RemoteAccessTest {

    private val root = "/storage/emulated/0"

    private fun encode(block: (DataOutputStream) -> Unit): DataInputStream {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use(block)
        return DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
    }

    @Test
    fun codecIdaYVuelta() {
        val dir = "$root/Android/data"
        val entries = listOf(
            FsEntry("$dir/com.app", "com.app", EntryType.DIRECTORY, 0, 4096, 10),
            FsEntry("$dir/caché ñ 🎮.bin", "caché ñ 🎮.bin", EntryType.FILE, 123, 4096, 20),
            FsEntry("$dir/enlace", "enlace", EntryType.SYMLINK, 7, 0, 30),
        )

        val decoded = EntryCodec.read(encode { EntryCodec.writeSuccess(it, entries) }, dir)

        assertEquals(entries, decoded)
    }

    @Test
    fun codecTransmiteLosFallos() {
        for (failure in ListingFailure.entries) {
            try {
                EntryCodec.read(encode { EntryCodec.writeFailure(it, failure) }, "/x")
                fail("Debía fallar con $failure")
            } catch (e: ListingException) {
                assertEquals(failure, e.failure)
            }
        }
    }

    @Test
    fun codecTruncadoEsErrorDeLectura() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { EntryCodec.writeSuccess(it, listOf(FsEntry("/d/a", "a", EntryType.FILE, 1, 1, 1))) }
        val cut = bytes.toByteArray().copyOf(bytes.size() - 3)
        try {
            EntryCodec.read(DataInputStream(ByteArrayInputStream(cut)), "/d")
            fail("Debía fallar")
        } catch (e: ListingException) {
            assertEquals(ListingFailure.IO_ERROR, e.failure)
        }
    }

    @Test
    fun politicaDeRutas() {
        assertTrue(RemotePathPolicy.isAllowed("$root/Android/data"))
        assertTrue(RemotePathPolicy.isAllowed("$root/Android/data/com.app/cache"))
        assertFalse(RemotePathPolicy.isAllowed("/data/data/com.app"))
        assertFalse(RemotePathPolicy.isAllowed("$root/Android/data/../../../../data"))
        assertFalse(RemotePathPolicy.isAllowed("$root/./Android"))
        assertFalse(RemotePathPolicy.isAllowed("Android/data"))
        assertFalse(RemotePathPolicy.isAllowed("/storage/emulated"))
    }

    @Test
    fun politicaDeEscritura() {
        assertTrue(RemotePathPolicy.canDelete("$root/Android/data/com.app/cache"))
        assertTrue(RemotePathPolicy.canDelete("$root/Android/obb/com.juego"))
        assertFalse(RemotePathPolicy.canDelete("$root/Android/data"))
        assertFalse(RemotePathPolicy.canDelete("$root/Android/data/"))
        assertFalse(RemotePathPolicy.canDelete("$root/DCIM/foto.jpg"))
        assertFalse(RemotePathPolicy.canDelete("$root/.navigator_trash/1-a/item/x"))
        assertFalse(RemotePathPolicy.canDelete("$root/Android/data/com.app/../../../DCIM"))
        assertTrue(RemotePathPolicy.canMove("$root/.navigator_trash/1-a/item/cache"))
        assertTrue(RemotePathPolicy.canMove("$root/Android/data/com.app/cache"))
        assertFalse(RemotePathPolicy.canMove("$root/.navigator_trash"))
        assertFalse(RemotePathPolicy.canMove("$root/.navigator_trash/1-a"))
        assertFalse(RemotePathPolicy.canMove("$root/Download/x"))
    }

    @Test
    fun zonasProtegidas() {
        val zones = ProtectedZones { root }
        assertTrue(zones.isZoneRoot("$root/Android/data"))
        assertTrue(zones.isZoneRoot("$root/android/OBB"))
        assertFalse(zones.isZoneRoot("$root/Android/data/com.app"))
        assertTrue(zones.isInside("$root/Android/data/com.app/files"))
        assertFalse(zones.isInside("$root/Android/media/com.app"))
        assertFalse(zones.isInside("$root/Android/database"))
    }

    @Test
    fun enrutaSoloLasZonasProtegidas() {
        val calls = mutableListOf<String>()
        fun gateway(name: String) = object : FileSystemGateway {
            override fun list(dirPath: String): List<FsEntry> {
                calls += "$name:$dirPath"
                return emptyList()
            }
        }
        var remote: FileSystemGateway? = gateway("remoto")
        val fs = RoutingFileSystem(gateway("local"), { remote }, ProtectedZones { root })

        fs.list("$root/DCIM")
        fs.list("$root/Android/data/com.app")
        remote = null
        fs.list("$root/Android/obb")

        assertEquals(
            listOf("local:$root/DCIM", "remoto:$root/Android/data/com.app", "local:$root/Android/obb"),
            calls,
        )
    }
}
