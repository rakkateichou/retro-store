package com.santiifm.milou.store.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffleDeckTest {
    private fun played(deck: ShuffleDeck, count: Int) = List(count) { deck.next() }

    @Test
    fun `every round plays each track once`() {
        played(ShuffleDeck(5, Random(1)), 500).chunked(5).forEach {
            assertEquals("a round: $it", (0 until 5).toList(), it.sorted())
        }
    }

    @Test
    fun `rounds come in new orders, and any track can open one`() {
        val rounds = played(ShuffleDeck(5, Random(7)), 1000).chunked(5)
        assertTrue("many different orders", rounds.toSet().size > 50)
        assertEquals((0 until 5).toSet(), rounds.map { it[0] }.toSet())
    }

    @Test
    fun `a track never comes back within two tracks of its last play, also across rounds`() {
        for (seed in 0 until 20) {
            played(ShuffleDeck(5, Random(seed)), 300).windowed(ShuffleDeck.GAP + 1).forEach {
                assertEquals("seed $seed: $it", ShuffleDeck.GAP + 1, it.toSet().size)
            }
        }
    }

    @Test
    fun `the first track of the music is random`() {
        val firsts = (0 until 200).map { ShuffleDeck(5, Random(it)).next() }.toSet()
        assertEquals((0 until 5).toSet(), firsts)
    }

    @Test
    fun `the player's order puts the deck's next track right after the current one`() {
        val deck = ShuffleDeck(5, Random(11))
        val twin = ShuffleDeck(5, Random(11))
        var current = deck.next()
        assertEquals(current, twin.next())
        repeat(40) {
            val order = deck.orderAfter(current)
            assertEquals((0 until 5).toList(), order.sorted())
            assertEquals(current, order[0])
            assertEquals("the next one is the deck's", twin.next(), order[1])
            current = order[1]
        }
    }

    @Test
    fun `a player somewhere unexpected still gets a valid order with a different next track`() {
        val deck = ShuffleDeck(5, Random(5))
        repeat(50) {
            val current = it % 5
            val order = deck.orderAfter(current)
            assertEquals((0 until 5).toList(), order.sorted())
            assertEquals(current, order[0])
            assertNotEquals(current, order[1])
        }
    }

    @Test
    fun `one or two tracks still make orders`() {
        assertEquals(listOf(0), ShuffleDeck(1, Random(1)).orderAfter(0).toList())
        val two = ShuffleDeck(2, Random(1))
        played(two, 40).zipWithNext { a, b -> assertNotEquals(a, b) }
    }
}
