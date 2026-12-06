package com.santiifm.milou.core.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverPickTest {
    private val libretro = "https://raw.githubusercontent.com/libretro-thumbnails/x/master/Named_Boxarts/Game.png"
    private val box = "https://images.launchbox-app.com/box.jpg"

    @Test
    fun `libretro's box wins when its region fits`() {
        assertEquals(libretro, CoverPick.pick(libretro, libretroFits = true, box = box))
    }

    @Test
    fun `LaunchBox's box replaces a box from another region`() {
        assertEquals(box, CoverPick.pick(libretro, libretroFits = false, box = box))
    }

    @Test
    fun `LaunchBox's box when libretro has none`() {
        assertEquals(box, CoverPick.pick(null, libretroFits = true, box = box))
        assertNull(CoverPick.pick(null, libretroFits = true, box = null))
    }

    @Test
    fun `a box from another region is better than none`() {
        assertEquals(libretro, CoverPick.pick(libretro, libretroFits = false, box = null))
    }
}
