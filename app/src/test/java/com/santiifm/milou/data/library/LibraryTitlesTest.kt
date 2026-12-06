package com.santiifm.milou.data.library

import com.santiifm.milou.core.naming.RomName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A library game named its own way is filed under the catalog file of its title it most likely is. */
class LibraryTitlesTest {
    private fun candidates(vararg names: String) = names.map { n ->
        val info = RomName.parse("$n.bin")
        LibraryTitles.Candidate(info.nameKey, "$n.bin", info.disc, info.regionRank, info.flags)
    }

    /** The catalog's Metal Gear Solid (PlayStation), as Redump names it. */
    private val mgs = candidates(
        "Metal Gear Solid (Europe) (Disc 1)", "Metal Gear Solid (Europe) (Disc 2)", "Metal Gear Solid (Europe)",
        "Metal Gear Solid (France) (Disc 1)", "Metal Gear Solid (USA) (Ru) (Disc 1)", "Metal Gear Solid (USA) (Ru)",
        "Metal Gear Solid (USA) (Disc 1)", "Metal Gear Solid (USA) (Disc 2)", "Metal Gear Solid (USA)",
        "Metal Gear Solid (USA) (Rev 1) (Disc 1)", "Metal Gear Solid (USA) (Disc 1) (Rev 1)",
        "Metal Gear Solid (USA) (Disc 2) (Rev 1)", "Metal Gear Solid (USA) (Rev 1)",
        "Metal Gear Solid (Japan) (Disc 1) (Beta)",
    )

    @Test
    fun `the owner's Metal Gear Solid disc, v1_1 and no region, is the USA disc 1 of Rev 1`() {
        val folder = LibraryTitles.info("Metal Gear Solid (Disc 1) (v1.1)", folder = true)
        assertEquals("Metal Gear Solid", folder.title)
        assertEquals("metal gear solid (usa) (disc 1) (rev 1)", LibraryTitles.best(folder, mgs))
        val bin = LibraryTitles.info("Metal Gear Solid (Disc 1) (v1.1).bin", folder = false)
        assertEquals("metal gear solid (usa) (disc 1) (rev 1)", LibraryTitles.best(bin, mgs))
    }

    @Test
    fun `its disc, its region and its revision count first, then the plainest name`() {
        fun best(name: String) = LibraryTitles.best(LibraryTitles.info(name, folder = false), mgs)
        assertEquals("metal gear solid (europe) (disc 2)", best("Metal Gear Solid (Europe) (Disc 2) [!].cue"))
        assertEquals("metal gear solid (usa) (disc 2)", best("Metal Gear Solid (Disc 2).bin"))
        assertEquals("a whole game, no disc: the first disc or the single file", "metal gear solid (usa)", best("Metal Gear Solid.chd"))
        assertEquals("metal gear solid (usa) (disc 2) (rev 1)", best("Metal Gear Solid (Disc 2) (Rev 1).bin"))
        assertEquals("a dump is no beta", "metal gear solid (usa) (disc 1)", best("Metal Gear Solid (Japan) (Disc 1).bin"))
        assertNull(LibraryTitles.best(LibraryTitles.info("Metal Gear Solid.bin", folder = false), emptyList()))
    }

    @Test
    fun `a name without a version is the plain build, not a hack's whose version is nearer none`() {
        // The owner's Apotris-v4.1.0GBA/Apotris.gba: the catalog's builds are all versioned, one an unlicensed one.
        val apotris = candidates(
            "Apotris (World) (v3.4.5) (Aftermarket) (Unl)",
            "Apotris (Ultimate Remix Soundpack) (Tudd) (v1.1) (Aftermarket)",
            "Apotris (World) (v4.0.2) (Aftermarket)",
        )
        assertEquals("apotris (world) (v4.0.2) (aftermarket)", LibraryTitles.best(LibraryTitles.info("Apotris.gba", folder = false), apotris))
    }

    @Test
    fun `a folder's dots aren't an extension, and an article may sit at either end`() {
        assertEquals("Apotris-v4.1.0GBA", LibraryTitles.info("Apotris-v4.1.0GBA", folder = true).title)
        assertEquals("Super Mario Odyssey", LibraryTitles.info("Super Mario Odyssey [NSP]", folder = true).title)
        assertEquals("Super Mario Odyssey", LibraryTitles.info("Super Mario Odyssey [0100000000010000][v0].nsp", folder = false).title)
        assertTrue("legend of zelda, the - link's awakening" in LibraryTitles.titleKeys("The Legend of Zelda - Link's Awakening"))
        assertTrue("the legend of zelda - link's awakening" in LibraryTitles.titleKeys("Legend of Zelda, The - Link's Awakening"))
        assertEquals(listOf("metal gear solid"), LibraryTitles.titleKeys("Metal Gear Solid"))
    }

    @Test
    fun `Redump's v1_1 is Rev 1, v1_0 none, and Rev B the second`() {
        assertEquals(1f, LibraryTitles.revisionOf("v1.1"), 0f)
        assertEquals(1f, LibraryTitles.revisionOf("Rev 1"), 0f)
        assertEquals(0f, LibraryTitles.revisionOf("v1.0"), 0f)
        assertEquals(0f, LibraryTitles.revisionOf(null), 0f)
        assertEquals(2f, LibraryTitles.revisionOf("Rev B"), 0f)
        assertEquals(10f, LibraryTitles.revisionOf("v2.0"), 0f)
    }
}
