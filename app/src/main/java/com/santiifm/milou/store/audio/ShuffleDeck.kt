package com.santiifm.milou.store.audio

import kotlin.random.Random

/**
 * The shuffle: rounds in which every track plays once, each round in a new random order, and a track never comes
 * back within [GAP] tracks of its last play (a round doesn't start with the tracks that ended the one before). Not
 * thread-safe; the player uses it on the main thread.
 */
class ShuffleDeck(private val n: Int, private val random: Random) {
    private val upcoming = ArrayDeque<Int>()
    private var lastRound = emptyList<Int>()

    init {
        require(n > 0)
    }

    /** The track to play after the last one this gave. */
    fun next(): Int {
        if (upcoming.isEmpty()) upcoming.addAll(newRound())
        return upcoming.removeFirst()
    }

    /**
     * A play order for the player while [current] plays: [current], then the track to play after it, then the rest
     * (the player is given a new order at every track, so only the first two count).
     */
    fun orderAfter(current: Int): IntArray {
        require(current in 0 until n) { "track $current of $n" }
        if (n == 1) return intArrayOf(current)
        var after = next()
        if (after == current) after = next() // the player isn't where this expected; two draws in a row always differ
        return (listOf(current, after) + (0 until n).filter { it != current && it != after }).toIntArray()
    }

    private fun newRound(): List<Int> {
        val tracks = (0 until n).toList()
        val avoid = minOf(GAP, n - 1)
        var round: List<Int>
        do {
            round = tracks.shuffled(random)
        } while ((0 until minOf(avoid, lastRound.size)).any { i -> round[i] in lastRound.takeLast(avoid - i) })
        lastRound = round
        return round
    }

    companion object {
        /** At least this many other tracks between two plays of one track. */
        const val GAP = 2
    }
}
