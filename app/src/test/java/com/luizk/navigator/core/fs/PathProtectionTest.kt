package com.luizk.navigator.core.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PathProtectionTest {

    private val root = "/storage/emulated/0"
    private val guard = PathProtection(root) { mapOf("com.whatsapp" to "WhatsApp") }

    @Test
    fun detectaCarpetasDeAppsInstaladas() {
        val expected = Protection.AppFolder("com.whatsapp", "WhatsApp")
        assertEquals(expected, guard.classify("$root/Android/media/com.whatsapp"))
        assertEquals(expected, guard.classify("$root/Android/data/com.whatsapp/files/x.db"))
        assertEquals(expected, guard.classify("$root/android/OBB/com.whatsapp"))
    }

    @Test
    fun ignoraPaquetesNoInstalados() {
        assertNull(guard.classify("$root/Android/data/com.desinstalada/cache"))
    }

    @Test
    fun detectaCarpetasEstandarSoloEnLaRaiz() {
        assertEquals(Protection.SystemFolder("DCIM"), guard.classify("$root/DCIM"))
        assertEquals(Protection.SystemFolder("Android/media"), guard.classify("$root/Android/media"))
        assertNull(guard.classify("$root/DCIM/Camera"))
        assertNull(guard.classify("$root/Mis cosas/DCIM"))
        assertNull(guard.classify("/otra/ruta/DCIM"))
    }

    @Test
    fun agrupaSinRepetir() {
        val all = guard.classifyAll(
            listOf("$root/Android/media/com.whatsapp/a", "$root/Android/media/com.whatsapp/b", "$root/Fotos"),
        )
        assertEquals(listOf(Protection.AppFolder("com.whatsapp", "WhatsApp")), all)
    }
}
