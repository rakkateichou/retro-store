package com.santiifm.milou.core.library

import com.santiifm.milou.core.platform.PlatformCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomExtensionsTest {
    @Test
    fun `every library platform has ES-DE's list`() {
        for (platform in PlatformCatalog.ALL) assertNotNull(platform.id, RomExtensions.of(platform.id))
        assertNotNull(RomExtensions.of("psvita"))
        assertNull("a folder of the owner's own", RomExtensions.of("my roms"))
    }

    @Test
    fun `ROM extensions are the platform's, in any case`() {
        assertTrue(RomExtensions.isRom("nds", "WarioWare - D.I.Y. (USA).nds"))
        assertTrue(RomExtensions.isRom("gc", "Game (USA).RVZ"))
        assertTrue(RomExtensions.isRom("gba", "Game (USA).zip"))
        assertFalse("an nds file in the gba folder", RomExtensions.isRom("gba", "Game (USA).nds"))
        assertFalse("PS2 games aren't zipped", RomExtensions.isRom("ps2", "Game (USA).zip"))
        assertFalse(RomExtensions.isRom("psx", "readme.html"))
        assertFalse("no extension", RomExtensions.isRom("psx", "Makefile"))
    }

    @Test
    fun `playlists everywhere, dpt stubs for psvita`() {
        assertTrue(RomExtensions.isRom("nds", "Game.m3u"))
        assertTrue(RomExtensions.isRom("psvita", "GRAVITY RUSH.dpt"))
        assertFalse(RomExtensions.isRom("psp", "GRAVITY RUSH.dpt"))
    }

    @Test
    fun `saves and save states win over every list`() {
        for (name in listOf(
            "Game.sav", "Game.SRM", "Game.ml1", "Game.ml9", "Game.ss0", "Game.ss9", "Game.state", "Game.state3",
            "Game.state.auto", "Game.dsv", "Game.dss", "Game.sps", "0004.01.cst", "ULUS10080_1.00_0.ppst", "Game.mcr",
            "Game.mcd", "Game.mc", "Game.gci", "Game.cht", "Game.ips", "Game.bps", "Game.ups", "Game.xdelta",
            // Cartridge saves of the consoles beyond the list (N64, Lynx, GB, Sega CD, arcade...).
            "Game.eep", "Game.sra", "Game.fla", "Game.mpk", "Game.rtc", "Game.nv", "Game.hi", "Game.brm", "Game.bkr",
        )) {
            assertTrue(name, RomExtensions.isSaveOrState(name))
            assertFalse(name, RomExtensions.isRom("my roms", name))
        }
        assertFalse(RomExtensions.isSaveOrState("Game (USA).nds"))
        assertFalse("ml0 isn't melonDS's", RomExtensions.isSaveOrState("Game.ml0"))
    }

    @Test
    fun `a folder of the owner's own takes what isn't plainly not a game`() {
        assertTrue(RomExtensions.isRom("my roms", "Game.xyz"))
        assertFalse(RomExtensions.isRom("my roms", "notes.txt"))
        assertFalse(RomExtensions.isRom("my roms", "cover.jpg"))
    }
}
