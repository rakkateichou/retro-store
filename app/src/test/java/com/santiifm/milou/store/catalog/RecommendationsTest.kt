package com.santiifm.milou.store.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationsTest {
    private fun game(title: String, console: String = "dos", tags: String = "|Puzzle|Platform|", studio: String? = "DMA") =
        RelatedGame(console, title.lowercase(), title, 0, tags, studio, null, 1994, null, 0, 0)

    @Test fun `strong matches can occupy the entire row on one platform`() {
        val source = game("Lemmings")
        val sequels = listOf(game("Lemmings 2"), game("Lemmings 3"))
        val elsewhere = game("Block Stack", "future console", "|Puzzle|", null)
        assertEquals(sequels.map { it.titleKey }.toSet(),
            Recommendations.rank(source, sequels + elsewhere, 2).map { it.titleKey }.toSet())
    }

    @Test fun `a new platform without ratings competes on its traits and duplicate ports appear once`() {
        val source = game("Sky Ladders", "nes", "|Action|Platformer|", null)
        val close = game("Cloud Castle", "future console", "|Platform|Action|", null)
        val otherPort = close.copy(consoleId = "dos")
        val weak = game("Big Brawl", "nes", "|Action|", null).copy(ratings = 900)
        val related = Recommendations.rank(source, listOf(source.copy(consoleId = "windows"), weak, close, otherPort), 20)
        assertEquals(close.titleKey, related.first().titleKey)
        assertEquals(1, related.count { it.titleKey == close.titleKey })
        assertTrue(related.none { it.titleKey == source.titleKey })
        assertEquals("nes", Recommendations.rank(close, listOf(source), 1).single().consoleId)
    }

    @Test fun `shared mechanics outrank publisher and popularity within a genre`() {
        val source = game("Highway Thunder", tags = "|Racing|", studio = null).copy(
            publisher = "Arcade Inc.", overview = "Drift around corners collecting powerups to disable rival cars.")
        val combat = game("Turbo Track", "psx", "|Racing|", null).copy(
            overview = "Drift through corners and fire powerups to disable rivals.")
        val others = (1..12).map { game("Sunday Rally $it", tags = "|Racing|", studio = null)
            .copy(publisher = "Arcade", ratings = 500, overview = "Manage a rally team in a realistic career simulation.") }
        assertEquals(combat.titleKey, Recommendations.rank(source, others + combat, 5).first().titleKey)
    }

    @Test fun `no shared genre series or developer leaves the shelf empty`() {
        assertTrue(Recommendations.rank(game("Super Kart"), listOf(game("Super Brawl", "steam", "|Fighting|", "Other")), 5).isEmpty())
    }
}
