package com.santiifm.milou.store.stage3d.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A console's cubby in Search: its name wraps between words, never in the middle of one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TileNameTest {
    private val scale = 2.3f

    private fun words(name: String): List<String> {
        val l = UiPrints.tileName(name, scale)
        return (0 until l.lineCount).flatMap { name.substring(l.getLineStart(it), l.getLineEnd(it)).trim().split(' ') }
    }

    @Test
    fun `long words get a smaller name, not a break in the middle`() {
        for (name in listOf("PC Engine / TurboGrafx-16", "PC Engine CD / TurboGrafx-CD", "Nintendo Entertainment System")) {
            assertEquals(name, name.split(' '), words(name))
            assertTrue(name, UiPrints.tileName(name, scale).lineCount <= 3)
            assertTrue(name, UiPrints.tileName(name, scale).paint.textSize < UiPrints.TILE_NAME * scale)
        }
    }

    @Test
    fun `a name whose words fit keeps its size`() {
        for (name in listOf("Game Boy Color", "PlayStation Portable", "Genesis / Mega Drive", "Wii")) {
            assertEquals(name, name.split(' '), words(name))
            assertEquals(name, UiPrints.TILE_NAME * scale, UiPrints.tileName(name, scale).paint.textSize, 0.01f)
        }
    }
}
