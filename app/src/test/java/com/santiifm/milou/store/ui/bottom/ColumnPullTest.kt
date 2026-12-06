package com.santiifm.milou.store.ui.bottom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColumnPullTest {
    @Test
    fun `the finger's travel pulls the column half as far, never past its most nor above its rest`() {
        assertEquals(40f, ColumnPull.drag(0f, 80f), 1e-4f)
        assertEquals(ColumnPull.MAX_DP, ColumnPull.drag(100f, 400f), 1e-4f)
        assertEquals(0f, ColumnPull.drag(20f, -200f), 1e-4f)
        assertFalse(ColumnPull.armed(ColumnPull.drag(0f, 2 * ColumnPull.ARM_DP - 2f)))
        assertTrue(ColumnPull.armed(ColumnPull.drag(0f, 2 * ColumnPull.ARM_DP)))
        assertEquals(0.5f, ColumnPull.fraction(ColumnPull.ARM_DP / 2), 1e-4f)
        assertEquals(1f, ColumnPull.fraction(ColumnPull.MAX_DP), 1e-4f)
    }

    @Test
    fun `its picture is what the game is on`() {
        assertEquals(PullMedium.DISC, ColumnPull.medium("sony_playstation_portable"))
        assertEquals(PullMedium.DISC, ColumnPull.medium("sony_playstation_2"))
        assertEquals(PullMedium.CART, ColumnPull.medium("nintendo_super_nintendo_entertainment_system"))
        assertEquals(PullMedium.CARD, ColumnPull.medium("nintendo_nintendo_ds"))
    }
}
