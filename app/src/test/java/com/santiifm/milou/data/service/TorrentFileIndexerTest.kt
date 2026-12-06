package com.santiifm.milou.data.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentFileIndexerTest {
    @Test
    fun `a MIG Switch set's cart files are left out, its games aren't`() {
        for (tag in listOf("Card ID Set", "Card UID", "Certificate", "Initial Data")) {
            assertTrue(tag, TorrentFileIndexer.isMigCartFile("Big Brain Academy ($tag).bin"))
        }
        assertFalse(TorrentFileIndexer.isMigCartFile("Big Brain Academy.xci"))
        assertFalse(TorrentFileIndexer.isMigCartFile("Bitmap Bureau Collection (Xeno Crisis + Battle Axe + Final Vendetta).xci"))
        // A disc image's .bin with a tag of its own stays.
        assertFalse(TorrentFileIndexer.isMigCartFile("Final Fantasy VII (USA) (Disc 1).bin"))
    }
}
