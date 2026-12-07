package com.santiifm.milou.store.model

import com.santiifm.milou.store.stage3d.KitFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The later platforms are their own objects on the shelves, whatever a console that holds them is called. */
class ObjectFormatTest {
    @Test
    fun `Wii, Saturn, PC Engine and Game Gear consoles get their own objects`() {
        assertEquals(KitFormats.WII, ObjectFormat.of("nintendo_wii"))
        assertEquals(KitFormats.SAT, ObjectFormat.of("sega_saturn"))
        assertEquals(KitFormats.PCE, ObjectFormat.of("nec_pc_engine"))
        assertEquals(KitFormats.PCECD, ObjectFormat.of("nec_pc_engine_cd"))
        assertEquals(KitFormats.NSW, ObjectFormat.of("nintendo_switch"))
        assertEquals(KitFormats.PC, ObjectFormat.of("steam"))
        assertEquals(KitFormats.PCE, ObjectFormat.of("nec_turbografx_16"))
        assertEquals(KitFormats.GG, ObjectFormat.of("sega_game_gear"))
        // Their ES-DE folders, for "ROMs/..." (the library already scans them).
        assertEquals("saturn", ObjectFormat.folder("sega_saturn"))
        assertEquals("pcengine", ObjectFormat.folder("nec_pc_engine"))
        assertTrue(ObjectFormat.isPixelArt("sega_game_gear") && ObjectFormat.isPixelArt("nec_pc_engine"))
    }

    @Test
    fun `a console the kit has no object for is still the generic case`() {
        assertEquals(KitFormats.GENERIC, ObjectFormat.of("atari_jaguar"))
    }
}
