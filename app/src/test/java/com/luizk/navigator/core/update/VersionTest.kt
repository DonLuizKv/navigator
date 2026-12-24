package com.luizk.navigator.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun aceptaPrefijoV() {
        assertEquals(Version(1, 2, 3), Version.parse("v1.2.3"))
        assertEquals(Version(0, 10, 0), Version.parse("0.10.0"))
    }

    @Test
    fun rechazaFormatosInvalidos() {
        assertNull(Version.parse("1.2"))
        assertNull(Version.parse("v1.2.3-beta"))
        assertNull(Version.parse("latest"))
    }

    @Test
    fun comparaNumericamente() {
        assertTrue(Version(0, 10, 0) > Version(0, 9, 9))
        assertTrue(Version(1, 0, 0) > Version(0, 99, 99))
        assertTrue(Version(1, 0, 1) > Version(1, 0, 0))
    }
}
