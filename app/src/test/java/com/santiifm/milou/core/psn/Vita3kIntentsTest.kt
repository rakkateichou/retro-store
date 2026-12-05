package com.santiifm.milou.core.psn

import android.content.Intent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** How Vita3K is started to install a PKG (research/vita.md 3.1, 7.5): its Emulator activity with its argv as an extra. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Vita3kIntentsTest {
    private val zrif = "KO5ifR1dQ+eHBlNotARealLicenceAAAA=="

    @Test
    fun `the install intent starts ZX's Emulator with --pkg and --zrif, in a task of its own`() {
        val intent = Vita3k.installIntent(Vita3k.ZX, "/storage/emulated/0/Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/retrostore-inbox/A.pkg", zrif)

        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals("org.vita3k.emulator.ikhoeyZX", intent.component?.packageName)
        assertEquals("org.vita3k.emulator.Emulator", intent.component?.className)
        assertArrayEquals(
            arrayOf("--pkg", "/storage/emulated/0/Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/retrostore-inbox/A.pkg", "--zrif", zrif),
            intent.getStringArrayExtra("AppStartParameters"),
        )
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertFalse("the licence isn't in what a log of the intent shows", intent.toString().contains(zrif))
    }

    @Test
    fun `Cocoon's run arguments name the title`() {
        assertArrayEquals(arrayOf("-r", "PCSA00011"), Vita3k.runArgs("PCSA00011"))
    }

    @Test
    fun `only ZX installs, the build with a storage Retro Store can reach`() {
        assertEquals(Vita3k.ZX, Vita3k.installer(setOf(Vita3k.OFFICIAL, Vita3k.ZX, Vita3k.PLUS)))
        assertNull(Vita3k.installer(setOf(Vita3k.OFFICIAL, Vita3k.PLUS)))
        assertNull(Vita3k.installer(emptySet()))
    }
}
