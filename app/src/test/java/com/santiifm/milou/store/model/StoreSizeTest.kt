package com.santiifm.milou.store.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** A download's progress label has one unit, the total's. */
class StoreSizeTest {
    @Test
    fun `a small file's progress is in KB, never 0 MB of 10 KB`() {
        assertEquals("0 KB of 10 KB", StoreSize.progress(0, 10_000))
        assertEquals("3 KB of 10 KB", StoreSize.progress(3_000, 10_000))
    }

    @Test
    fun `the done part takes the total's unit`() {
        assertEquals("0 MB of 700 MB", StoreSize.progress(400_000, 700_000_000))
        assertEquals("350 MB of 700 MB", StoreSize.progress(350_000_000, 700_000_000))
        assertEquals("0.12 GB of 1.38 GB", StoreSize.progress(120_000_000, 1_380_000_000))
        assertEquals("3 GB of 12 GB", StoreSize.progress(3_000_000_000, 12_000_000_000))
    }

    @Test
    fun `done at the total reads the same number twice`() {
        assertEquals("1.38 GB of 1.38 GB", StoreSize.progress(1_380_000_000, 1_380_000_000))
        assertEquals("10 KB of 10 KB", StoreSize.progress(10_000, 10_000))
    }
}
