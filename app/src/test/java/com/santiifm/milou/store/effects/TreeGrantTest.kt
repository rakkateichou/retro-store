package com.santiifm.milou.store.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TreeGrantTest {
    private val roms = "content://com.android.externalstorage.documents/tree/primary%3AROMs"
    private val docId: (String) -> String? = { "primary:ROMs" }

    @Test
    fun `a saved tree the app holds a grant for counts`() {
        assertEquals("primary:ROMs", TreeGrant.docId(roms, listOf(roms), docId))
    }

    @Test
    fun `a saved tree without a grant, as after copying another app's settings, doesn't`() {
        assertNull(TreeGrant.docId(roms, emptyList(), docId))
    }

    @Test
    fun `nothing saved is nothing granted`() {
        assertNull(TreeGrant.docId("", listOf(roms), docId))
    }
}
