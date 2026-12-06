package com.santiifm.milou.store.ui.bottom

import org.junit.Assert.assertEquals
import org.junit.Test

class FallLayoutTest {
    @Test
    fun `each item goes under the shorter column, as tall as its shape`() {
        val l = FallLayout.of(listOf(1.7f, 0.8f, 0.8f, 1f), gap = 0.1f)
        assertEquals("a tie goes to the first column", listOf(0, 1, 1, 0), l.places.map { it.col })
        listOf(0f, 0f, 0.9f, 1.8f).zip(l.places).forEach { (top, p) -> assertEquals(top, p.top, 1e-5f) }
        assertEquals(2.9f, l.height, 1e-5f)
        assertEquals(0f, FallLayout.of(emptyList()).height, 0f)
    }
}
