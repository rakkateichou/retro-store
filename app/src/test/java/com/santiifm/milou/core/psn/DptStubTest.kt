package com.santiifm.milou.core.psn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The `.dpt` stub Cocoon starts a PS Vita game from (research/vita.md 2.3-2.4): the owner's are 24 bytes, no newline. */
class DptStubTest {
    @Test
    fun `a stub is exactly the tag and the title id, ASCII, without a newline`() {
        val bytes = DptStub.bytesOf("PCSA00011")

        assertArrayEquals(byteArrayOf(*"[vita_game_id] PCSA00011".map { it.code.toByte() }.toByteArray()), bytes)
        assertEquals(24, bytes.size)
    }

    @Test
    fun `only a title id goes into a stub`() {
        assertThrows(IllegalArgumentException::class.java) { DptStub.bytesOf("PCSA0001") }
        assertThrows(IllegalArgumentException::class.java) { DptStub.bytesOf("PCSA00011\n[x] y") }
        assertThrows(IllegalArgumentException::class.java) { DptStub.bytesOf("pcsa00011") }
    }

    @Test
    fun `the title id is read as Cocoon reads it, newline and spaces or not`() {
        assertEquals("PCSA00011", DptStub.titleIdOf("[vita_game_id] PCSA00011"))
        assertEquals("PCSA00011", DptStub.titleIdOf("[vita_game_id] PCSA00011\n"))
        assertEquals("PCSA00011", DptStub.titleIdOf("[vita_game_id]PCSA00011\r\n"))
        assertEquals("PCSA00011", DptStub.titleIdOf("\uFEFF  [vita_game_id]   PCSA00011  "))
        assertEquals("PCSA00015", DptStub.titleIdOf("[name] WipEout 2048\n[vita_game_id] PCSA00015"))
    }

    @Test
    fun `a stub without a title id names no game`() {
        assertNull(DptStub.titleIdOf(""))
        assertNull(DptStub.titleIdOf("PCSA00011"))
        assertNull(DptStub.titleIdOf("[psp_game_id] ULUS10041"))
        assertNull(DptStub.titleIdOf("[vita_game_id] Gravity Rush"))
    }

    @Test
    fun `a stub is named after the catalog file, and gets the title id when that name is taken`() {
        assertEquals("Gravity Rush (USA).dpt", DptStub.fileNameFor("Gravity Rush (USA).pkg"))
        assertEquals("Gravity Rush (USA).dpt", DptStub.fileNameFor("PSV/Gravity Rush (USA).pkg"))
        assertEquals("Gravity Rush (USA) [PCSA00011].dpt", DptStub.fileNameWithId("Gravity Rush (USA).pkg", "PCSA00011"))
    }

    @Test
    fun `stubs are dpt files, not hidden ones`() {
        assertTrue(DptStub.isStub("GRAVITY RUSH.dpt"))
        assertTrue(DptStub.isStub("WipEout 2048.DPT"))
        assertFalse(DptStub.isStub(".GRAVITY RUSH.dpt"))
        assertFalse(DptStub.isStub("Gravity Rush (USA).pkg"))
        assertFalse(DptStub.isStub("systeminfo.txt"))
    }
}
