package com.santiifm.milou.core.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformCatalogTest {
    /** Every console milou ships (assets/consoles.json) and the ES-DE folder its games belong in. */
    private val shipped = mapOf(
        "nintendo_gameboy_advance" to "gba",
        "nintendo_gameboy_color" to "gbc",
        "nintendo_gameboy" to "gb",
        "nintendo_super_nintendo_entertainment_system" to "snes",
        "nintendo_nintendo_64" to "n64",
        "nintendo_nintendo_entertainment_system" to "nes",
        "nintendo_nintendo_ds" to "nds",
        "nintendo_nintendo_3ds" to "n3ds",
        "nintendo_gamecube" to "gc",
        "sony_playstation_portable" to "psp",
        "sony_playstation_2" to "ps2",
        "sony_playstation" to "psx",
        "sega_master_system" to "mastersystem",
        "sega_genesis" to "genesis",
        "sega_dreamcast" to "dreamcast",
        "sega_cd" to "segacd",
        // The fork's (consoles_r.json).
        "sony_playstation_vita" to "psvita",
        "nintendo_wii" to "wii",
        "sega_saturn" to "saturn",
        "sega_game_gear" to "gamegear",
        "nec_pc_engine" to "pcengine",
        "nec_pc_engine_cd" to "pcenginecd",
        "nintendo_switch" to "switch",
    )

    @Test
    fun `shipped consoles map to ES-DE folders, not milou's display names`() {
        // Upstream saved to folders like "Gameboy Advance" and "Playstation Portable", which no frontend scans.
        for ((consoleId, folder) in shipped) {
            assertEquals(consoleId, folder, PlatformCatalog.forConsole(consoleId)?.id)
        }
    }

    @Test
    fun `rom packs have no library folder`() {
        assertNull(PlatformCatalog.forConsole("rompacks_proper_romsets", "Proper Romsets"))
    }

    @Test
    fun `consoles added by hand are matched by name`() {
        assertEquals("genesis", PlatformCatalog.forConsole("sega_mega_drive", "Mega Drive")?.id)
        assertEquals("psx", PlatformCatalog.forConsole("custom_1", "PS1")?.id)
        assertEquals("wii", PlatformCatalog.forConsole("nintendo_wii")?.id)
        assertEquals("n3ds", PlatformCatalog.forConsole("x", "Nintendo 3DS")?.id)
        assertNull(PlatformCatalog.forConsole("acme_toaster", "Toaster"))
    }

    @Test
    fun `a folder picked by the user wins`() {
        assertEquals("megadrive", PlatformCatalog.forConsole("sega_genesis", override = "megadrive").let { it?.id })
        assertEquals("gba", PlatformCatalog.forConsole("sega_genesis", override = "GBA")?.id)
    }

    @Test
    fun `archive policy`() {
        assertEquals(ArchivePolicy.KEEP_ZIP, PlatformCatalog.GBA.archivePolicy)
        assertEquals(ArchivePolicy.EXTRACT, PlatformCatalog.N3DS.archivePolicy)
        assertEquals(ArchivePolicy.EXTRACT, PlatformCatalog.PSX.archivePolicy)
    }

    @Test
    fun `every shipped console's platform has its LaunchBox platform, PSP minis with the PSP`() {
        for (consoleId in shipped.keys) {
            val names = PlatformCatalog.launchBoxNames(PlatformCatalog.forConsole(consoleId)!!)
            assertTrue(consoleId, names.isNotEmpty())
        }
        assertEquals(listOf("Sony PSP", "Sony PSP Minis"), PlatformCatalog.launchBoxNames(PlatformCatalog.PSP))
        assertEquals(listOf("Sony Playstation Vita"), PlatformCatalog.LAUNCHBOX["psvita"])
        val vita = PlatformCatalog.forConsole("sony_playstation_vita", "Playstation Vita")!!
        assertEquals(listOf("Sony Playstation Vita"), PlatformCatalog.launchBoxNames(vita))
        // The app fetches a console's index file by its platform's id: every file is a catalog platform's.
        for (id in PlatformCatalog.LAUNCHBOX.keys) assertNotNull(id, PlatformCatalog.byId(id))
        assertEquals(listOf("Nintendo Switch"), PlatformCatalog.launchBoxNames(PlatformCatalog.SWITCH))
        assertEquals(emptyList<String>(), PlatformCatalog.launchBoxNames(PlatformCatalog.ATARI_2600))
        // One LaunchBox platform feeds one index file.
        val all = PlatformCatalog.LAUNCHBOX.values.flatten()
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `every platform with box art names its libretro system`() {
        assertEquals("Sega - Mega Drive - Genesis", PlatformCatalog.GENESIS.libretroSystem)
        assertEquals("Sony - PlayStation", PlatformCatalog.PSX.libretroSystem)
        assertNull(PlatformCatalog.SWITCH.libretroSystem)
    }

    @Test
    fun `PC Engine CD is a disc platform of its own, not the HuCards' or the Sega CD's`() {
        val cd = PlatformCatalog.forConsole("nec_pc_engine_cd", "Pc Engine Cd")
        assertEquals(PlatformCatalog.PC_ENGINE_CD, cd)
        assertEquals("NEC - PC Engine CD - TurboGrafx-CD", cd?.libretroSystem)
        assertEquals(ArchivePolicy.EXTRACT, cd?.archivePolicy)
        assertEquals(true, cd?.discBased)
        assertEquals("PCE CD", cd?.shortName)
        for (name in listOf("TurboGrafx-CD", "PC Engine CD", "CD-ROM2", "Turbo Duo")) {
            assertEquals(name, "pcenginecd", PlatformCatalog.forConsole("custom_1", name)?.id)
        }
        assertEquals("pcengine", PlatformCatalog.forConsole("nec_pc_engine")?.id)
        assertEquals("segacd", PlatformCatalog.forConsole("sega_cd")?.id)
    }

    @Test
    fun `PS Vita is the psvita folder, and Vita3K installs its games`() {
        // The console id DefaultSourcesLoader makes of consoles_r.json's sony > playstation_vita, with its name.
        val vita = PlatformCatalog.forConsole("sony_playstation_vita", "Playstation Vita")
        assertEquals(PlatformCatalog.PSVITA, vita)
        assertEquals("psvita", vita?.id) // ES-DE's folder and Cocoon's platform id
        assertEquals("PlayStation Vita", vita?.displayName)
        assertEquals("VITA", vita?.shortName)
        assertEquals("Sony - PlayStation Vita", vita?.libretroSystem)
        assertEquals(ArchivePolicy.EMULATOR_INSTALL, vita?.archivePolicy)
        assertEquals(false, vita?.discBased)
        assertEquals(PlatformCatalog.PSVITA, PlatformCatalog.byId("psvita"))
        assertEquals(PlatformCatalog.PSVITA, PlatformCatalog.forConsole("sega_genesis", override = "psvita"))
    }

    @Test
    fun `a PS Vita console added by hand is matched by its usual names`() {
        for (name in listOf("PS Vita", "Vita", "PSV", "psvita", "PlayStation Vita", "Sony PlayStation Vita", "Sony Vita")) {
            assertEquals(name, "psvita", PlatformCatalog.forConsole("custom_1", name)?.id)
        }
        assertEquals("psvita", PlatformCatalog.forConsole("sony_vita")?.id)
        // The other PlayStations keep their folders.
        assertEquals("psx", PlatformCatalog.forConsole("custom_2", "PlayStation")?.id)
        assertEquals("psp", PlatformCatalog.forConsole("custom_3", "PlayStation Portable")?.id)
    }
}
