package com.santiifm.milou.core.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArtworkIndexTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `regional IDs win over titles and Unicode sequels stay distinct`() {
        val index = ArtworkIndex(mapOf("#PCSE00011" to "US box", "gravityrush" to "box", "ゲーム2" to "sequel"))
        assertEquals("US box", index.find("Gravity Rush", "PCSE00011"))
        assertEquals("box", index.find("Gravity Rush™ (Europe)"))
        assertEquals("sequel", index.find("ゲーム２ (Japan)"))
        assertNull(index.find("シリーズ２ (Japan)"))
        assertNull(index.find("Gravity Rush 2"))
    }

    @Test
    fun `local files match nested Cocoon names with tags and spaces in the path`() {
        val game = folder.newFolder("Super Mario Odyssey [NSP]")
        val icon = File(game, "Super Mario Odyssey [0100000000010000][v0].png").apply { createNewFile() }
        val index = ArtworkIndex.local(folder.root)
        assertEquals(icon.absolutePath, index.find("Super Mario Odyssey (USA)"))
        assertEquals(icon.absolutePath, index.find("別名 [0100000000010000]"))
        assertNull(index.find("Super Mario Odyssey 2"))
    }
}
