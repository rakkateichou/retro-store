package com.santiifm.milou.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Vita3K storage row (the store's Settings > Access): what it says and offers. */
class Vita3kStorageRowTest {
    @Test
    fun `without the grant it asks for it, and says how`() {
        val state = vita3kRowState(installed = true, granted = false, problem = null)

        assertEquals("Allow", state.button)
        assertTrue(state.text, state.text.contains("Pick \"Vita3K\""))
    }

    @Test
    fun `a refused pick says why`() {
        val state = vita3kRowState(installed = true, granted = false, problem = "That isn't Vita3K's storage")

        assertTrue(state.text.startsWith("That isn't Vita3K's storage\n"))
    }

    @Test
    fun `with the grant it can be changed, and says the saves stay`() {
        val state = vita3kRowState(installed = true, granted = true, problem = null)

        assertEquals("Change", state.button)
        assertTrue(state.text.contains("Saves always stay"))
    }

    @Test
    fun `without Vita3K ZX there is nothing to allow`() {
        assertNull(vita3kRowState(installed = false, granted = false, problem = null).button)
    }
}
