package com.santiifm.milou.store.catalog

import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.store.model.GameKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private fun pick(console: String, title: String, lbId: Long, rank: Int, group: Int = 0) = RatedPick(console, title, lbId, rank, group)

    @Test
    fun `one name per game and console, its best region's, in the order of its first row`() {
        val keys = Discovery.distinct(
            listOf(
                pick("n64", "defi au tetris magique", 9, rank = 8, group = 1),
                pick("n64", "mario kart 64", 1, rank = 0),
                pick("n64", "magical tetris challenge", 9, rank = 0),
                pick("gbc", "magical tetris challenge", 9, rank = 0),
                pick("n64", "sin and punishment", 2, rank = 3, group = 1),
            )
        )
        assertEquals(
            listOf(GameKey("n64", "magical tetris challenge"), GameKey("n64", "mario kart 64"), GameKey("gbc", "magical tetris challenge")),
            keys,
        )
    }

    @Test
    fun `untagged Switch titles enter the rated pool and a preferred release wins duplicate matches`() {
        val untagged = RomName.regionRank(emptyList())
        val picks = listOf(
            pick("switch", "japanese name", 1, rank = 3, group = 1),
            pick("switch", "another game", 2, rank = untagged, group = 1),
            pick("switch", "untagged name", 1, rank = untagged, group = 1),
            pick("switch", "world name", 2, rank = 1),
        )
        assertEquals(listOf(GameKey("switch", "untagged name"), GameKey("switch", "world name")), Discovery.distinct(picks))
    }

    @Test
    fun `a seed's order is a permutation of the prime field, and the seed decides it`() {
        for (seed in listOf(0L, 1L, -5L, Long.MAX_VALUE)) {
            val (mul, add) = Discovery.order(seed)
            assertTrue(mul in 1 until Discovery.PRIME && add in 0 until Discovery.PRIME)
            assertTrue("no overflow for LaunchBox ids", Math.multiplyHigh(mul, 10_000_000L) == 0L && mul * 10_000_000L + add > 0)
            assertEquals(Discovery.order(seed), Discovery.order(seed))
        }
        assertNotEquals(Discovery.order(1), Discovery.order(2))
    }

    @Test
    fun `a game's most telling genre is its first that isn't too broad`() {
        assertEquals("Platform", Discovery.telling("|Action|Platform|"))
        assertEquals("Action", Discovery.telling("|Action|"))
        assertEquals("Racing", Discovery.telling("|Racing|Sports|"))
        assertEquals(null, Discovery.telling(""))
    }

    @Test
    fun `genres are picked by the seed, and their patterns are escaped`() {
        assertEquals(Discovery.genres(3, 3), Discovery.genres(3, 3))
        assertEquals(3, Discovery.genres(3, 3).distinct().size)
        assertTrue((0L until 20L).map { Discovery.genres(it, 3) }.distinct().size > 1)
        assertEquals("%|Beat 'em Up|%", Discovery.pattern("Beat 'em Up"))
        assertEquals("%|a!%b!_c!!|%", Discovery.pattern("a%b_c!"))
    }
}
