package com.santiifm.milou.core.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowseQueryTest {
    @Test
    fun `search words match word prefixes in any order`() {
        assertEquals("zel* oca*", BrowseQuery.ftsMatch("  Zel   oca "))
        // FTS syntax characters from the search box can't break the query.
        assertEquals("mario* luigi*", BrowseQuery.ftsMatch("Mario & \"Luigi*"))
        assertEquals("pokémon*", BrowseQuery.ftsMatch("Pokémon"))
        assertNull(BrowseQuery.ftsMatch(" - "))
    }
}
