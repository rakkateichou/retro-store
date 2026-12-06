package com.santiifm.milou.store.stage3d.stage

import kotlin.random.Random

/**
 * What stands on the store's shelves between the games, the way a small game shop dresses its shelves: acrylic
 * standees of little pixel characters, a staff pick card in someone's handwriting, fluorescent price stars, a tiny neon
 * sign, a lava lamp, an arcade stick, a little CRT, a peg of keychains. All original drawings ([PropArt]). [w] x [h] dp
 * as it stands, its foot on the plank.
 */
enum class PropKind(val w: Float, val h: Float) {
    ROBOT(56f, 76f),
    SLIME(62f, 50f),
    ROCKET(40f, 86f),
    CACTUS(42f, 62f),
    STAFF_PICK(66f, 56f),
    PRICE(60f, 62f),
    NEON(92f, 42f),
    LAVA_LAMP(28f, 84f),
    ARCADE_STICK(64f, 60f),
    CRT(74f, 64f),
    KEYCHAINS(72f, 70f),
}

/** A prop on a shelf: [x] dp along the shelf's track (its left), its [kind] and [variant] (which words, which colour). */
data class PlacedProp(val key: String, val kind: PropKind, val variant: Int, val x: Float) {
    val w: Float get() = kind.w
    val h: Float get() = kind.h
}

/**
 * Where a shelf's props go and which they are, from the shelf's key alone: the same shelf is dressed the same way
 * every time, and two shelves differently. Pure.
 */
object ShelfProps {
    /** The games a prop follows on a shelf of [count] games (by index): the first after the third to fifth, then every
     * sixth to ninth, and one at the end of a shelf of [MIN_END] or more. */
    fun after(rowKey: String, count: Int): List<Int> {
        if (count < MIN_END) return emptyList()
        val r = Random(seed(rowKey))
        val out = ArrayList<Int>()
        var i = 2 + r.nextInt(3)
        while (i < count - 1) {
            out += i
            i += 6 + r.nextInt(4)
        }
        out += count - 1
        return out
    }

    /** The [n]th prop of the shelf [rowKey]: every kind once before any comes again, in an order of the shelf's own. */
    fun kind(rowKey: String, n: Int): Pair<PropKind, Int> {
        val all = PropKind.entries
        val round = n / all.size
        val order = all.shuffled(Random(seed(rowKey) + round * 7919))
        return order[n % all.size] to Random(seed(rowKey) * 31 + n).nextInt(VARIANTS)
    }

    /** The props on an empty bay under the last shelf ([k]: which one), spread along it, none at the very edge. */
    fun pad(k: Int, width: Float): List<PlacedProp> {
        val key = "pad:$k"
        val r = Random(seed(key))
        val n = 3 + r.nextInt(2)
        val step = width / n
        return List(n) { i ->
            val (kind, v) = kind(key, i)
            val x = step * i + (step - kind.w) * (0.25f + 0.5f * r.nextFloat())
            PlacedProp("$key/$i", kind, v, x)
        }
    }

    private fun seed(key: String): Int = key.hashCode() * 0x9E3779B1.toInt()

    /** A shelf this short has no prop at its end. */
    const val MIN_END = 4

    /** How many ways each kind can be drawn (words, colours). */
    const val VARIANTS = 5
}
