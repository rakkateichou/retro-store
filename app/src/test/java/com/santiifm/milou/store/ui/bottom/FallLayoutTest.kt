package com.santiifm.milou.store.ui.bottom

import org.junit.Assert.assertEquals
import org.junit.Test

class FallLayoutTest {
    @Test
    fun `only the tiles in view or near it are composed, both copies where the fall loops`() {
        // Six tiles a column wide (100 px) and tall, two columns: three rows of 108 px, 324 px a copy.
        val l = FallLayout.of(List(6) { 1f })
        assertEquals(setOf(0 to 0, 0 to 1, 0 to 2, 0 to 3), l.visible(shift = 0f, col = 100f, view = 150f, loops = true, margin = 0f))
        assertEquals("prefetch above and below the loop boundary", 8, l.visible(0f, 100f, 150f, loops = true, margin = 100f).size)
        // Near the end of the first copy the second one's first row comes into view.
        val end = l.visible(shift = 250f, col = 100f, view = 150f, loops = true, margin = 0f)
        assertEquals(setOf(0 to 4, 0 to 5, 1 to 0, 1 to 1), end)
        assertEquals("no second copy when it doesn't loop", emptySet<Pair<Int, Int>>(), l.visible(250f, 100f, 150f, loops = false, margin = 0f).filter { it.first == 1 }.toSet())
    }

    @Test
    fun `a reverse drag through a seam keeps the same visible cover instances`() {
        val layout = FallLayout.of(List(8) { 1f })
        val height = layout.height * 100f
        for (lap in -2..2) {
            val before = layout.visible(lap * height - 2f, 100f, 140f, true, 0f)
            val after = layout.visible(lap * height + 2f, 100f, 140f, true, 0f)
            assertEquals(setOf(lap to 0, lap to 1, lap to 2, lap to 3), before.intersect(after))
        }
    }

    @Test
    fun `each item goes under the shorter column, as tall as its shape`() {
        val l = FallLayout.of(listOf(1.7f, 0.8f, 0.8f, 1f), gap = 0.1f)
        assertEquals("a tie goes to the first column", listOf(0, 1, 1, 0), l.places.map { it.col })
        listOf(0f, 0f, 0.9f, 1.8f).zip(l.places).forEach { (top, p) -> assertEquals(top, p.top, 1e-5f) }
        assertEquals(2.9f, l.height, 1e-5f)
        assertEquals(0f, FallLayout.of(emptyList()).height, 0f)
    }
}
