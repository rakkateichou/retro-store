package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.SceneLayout.BAY
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.W
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** The charm on a keychain: little original pixel drawings ([WallArt]). */
enum class CharmKind { ROBOT, SLIME, ROCKET, CACTUS, HEART, STAR, CART }

/**
 * A poster on a shelf's back wall, behind its games: the wall doesn't scroll, so [cx] is its middle on the screen, [cy]
 * its middle from the shelf's line (up is less), [w] x [h] dp before it hangs [tilt] degrees askew. It shows the poster
 * (or the flyer) of the first of [games] that has one, else the first one's box art printed as a poster. [picks]: which
 * of the shelf's games (by index) [games] are.
 */
data class WallPoster(
    val key: String,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    val tilt: Float,
    val variant: Int,
    val picks: List<Int>,
    val games: List<StoreItem> = emptyList(),
) {
    val top: Float get() = cy - h / 2
}

/** A keychain hanging off a plank's front edge: [x] its middle on the screen, [drop] dp of chain over its charm. */
data class Keychain(val key: String, val kind: CharmKind, val variant: Int, val x: Float, val drop: Float) {
    val h: Float get() = WallDecor.KEY_BASE + drop
}

/**
 * What hangs round the store's shelves, out of the games' way: posters on the back wall right of the shelf's title,
 * behind the games, and keychains hanging off the plank's edge. All of it from the shelf's key alone (the same shelf
 * looks the same every time, two shelves differently), and none of it scrolls: the wall and the planks stay as the
 * games slide. Pure.
 */
object WallDecor {
    /**
     * A shelf's posters: one or two (never more than it has games) right of its title ([titleEnd]: where its title ends
     * on the screen), their tops just under the shelf above's caption, so a tall game hides their lower half. [ids]: the
     * shelf's games, whose posters they try ([picks]).
     */
    fun posters(rowKey: String, titleEnd: Float, ids: List<String>): List<WallPoster> {
        val games = ids.size
        if (games <= 0) return emptyList()
        val r = Random(seed(rowKey))
        val left = max(W * LEFT_MIN, titleEnd + TITLE_ROOM)
        val right = W - EDGE
        val fit = ((right - left) / (POSTER_W + POSTER_W_MORE + 2 * SLACK)).toInt()
        val n = min(min(fit, games), if (r.nextInt(100) < TWO_PERCENT) 2 else 1)
        return spread(rowKey, r, n, left, right, ids, POSTER_W, POSTER_TOP)
    }

    /** An empty bay's posters under the last shelf ([k]: which one): three larger ones across it, from any shelf's games. */
    fun padPosters(k: Int, ids: List<String>, top: Float = PAD_TOP): List<WallPoster> {
        if (ids.isEmpty()) return emptyList()
        val key = "pad:$k"
        val r = Random(seed(key))
        return spread(key, r, min(PAD_POSTERS, ids.size), PX, W - PX, ids, PAD_W, top)
    }

    /**
     * Milou r: a Library plank's posters, on the wall where its games leave room ([left]..[right] on the screen),
     * [top] over the plank: one or two that fit, of its games ([ids]), none where there is no room.
     */
    fun postersIn(key: String, left: Float, right: Float, ids: List<String>, top: Float): List<WallPoster> {
        if (ids.isEmpty()) return emptyList()
        val r = Random(seed(key))
        val fit = ((right - left) / (POSTER_W + POSTER_W_MORE + 2 * SLACK)).toInt()
        val n = min(min(fit, ids.size), if (r.nextInt(100) < TWO_PERCENT) 2 else 1)
        return spread(key, r, n, left, right, ids, POSTER_W, top)
    }

    /** Milou r: a Library plank's keychains, off its lip where its games leave room ([left]..[right]): one or two, or none. */
    fun keychainsIn(key: String, left: Float, right: Float): List<Keychain> {
        val room = right - left
        if (room < 2 * KEY_W) return emptyList()
        val r = Random(seed(key) * 31 + 7)
        val n = min(1 + r.nextInt(2), max(1, (room / (KEY_W * 3)).toInt()))
        val kinds = CharmKind.entries.shuffled(r)
        val part = room / n
        return List(n) { i ->
            val x = left + part * i + part * (0.3f + 0.4f * r.nextFloat())
            Keychain("$key/key$i", kinds[i % kinds.size], r.nextInt(VARIANTS), x, KEY_DROP_MIN + (KEY_DROP_MAX - KEY_DROP_MIN) * r.nextFloat())
        }
    }

    /**
     * The games (by index in [ids]) a shelf's posters try, by a rank of each game's own on that shelf: the same games
     * whatever else comes or goes on it, so a poster stays as a shelf fills. [k] at most.
     */
    fun ranked(key: String, ids: List<String>, k: Int, without: Set<Int> = emptySet()): List<Int> {
        val salt = seed(key)
        val h = IntArray(ids.size) { mix(ids[it].hashCode() xor salt) }
        return ids.indices.filter { it !in without }.sortedWith(compareBy<Int> { h[it] }.thenBy { ids[it] }).take(k)
    }

    private fun mix(x: Int): Int {
        var h = x
        h = h xor (h ushr 16); h *= 0x7FEB352D
        h = h xor (h ushr 15); h *= 0x846CA68B.toInt()
        return h xor (h ushr 16)
    }

    private fun spread(key: String, r: Random, n: Int, left: Float, right: Float, ids: List<String>, w0: Float, top0: Float): List<WallPoster> {
        if (n <= 0) return emptyList()
        val part = (right - left) / n
        val taken = HashSet<Int>()
        return List(n) { i ->
            val w = w0 + POSTER_W_MORE * r.nextFloat()
            val h = w * (1.36f + 0.08f * r.nextFloat())
            val room = max(0f, part - w - 2 * SLACK)
            val cx = left + part * i + SLACK + w / 2 + room * r.nextFloat()
            val top = -top0 + TOP_JITTER * r.nextFloat()
            val tilt = (r.nextFloat() * 2 - 1) * TILT
            // Each its own games (an order of its own), none an earlier one tries.
            val picks = ranked("$key/poster$i", ids, PICKS, taken).also { taken += it }
            WallPoster("$key/poster$i", cx, top + h / 2, w, h, tilt, r.nextInt(VARIANTS), picks)
        }
    }

    /** A plank's keychains: two or three across it, kinds of the shelf's own order, none at the very edges. */
    fun keychains(rowKey: String): List<Keychain> {
        val r = Random(seed(rowKey) * 31 + 7)
        val n = 2 + r.nextInt(2)
        val kinds = CharmKind.entries.shuffled(r)
        val part = (W - 2 * KEY_EDGE) / n
        return List(n) { i ->
            val x = KEY_EDGE + part * i + part * (0.2f + 0.6f * r.nextFloat())
            Keychain("$rowKey/key$i", kinds[i % kinds.size], r.nextInt(VARIANTS), x, KEY_DROP_MIN + (KEY_DROP_MAX - KEY_DROP_MIN) * r.nextFloat())
        }
    }

    /**
     * The paper a poster or flyer of [shape] (its width / height) is printed on, from the [w] x [h] dp planned for it:
     * about as large, in the picture's own shape as far as [PAPER_W] and [PAPER_H] of the planned size let it (a narrow
     * ad a tall strip, a spread a landscape sheet), so it isn't a picture in a field of blank paper; what is still off
     * is cropped. [w] x [h] for a shape that isn't one.
     */
    fun paper(w: Float, h: Float, shape: Float): Pair<Float, Float> {
        if (!(shape > 0f) || shape.isInfinite()) return w to h
        val pw = sqrt(w * h * shape).coerceIn(w * PAPER_W.start, w * PAPER_W.endInclusive)
        val ph = (pw / shape).coerceIn(h * PAPER_H.start, h * PAPER_H.endInclusive)
        return pw to ph
    }

    /** How much narrower or wider, shorter or taller than planned a poster's paper may be. */
    val PAPER_W = 0.75f..1.25f
    val PAPER_H = 0.62f..1.35f

    /** Where a shelf's title ends on the screen (its print, 18 dp bold, and its count), estimated so the plan stays pure. */
    fun titleEnd(title: String?, count: Int?): Float {
        if (title == null) return PX
        return PX + title.length * TITLE_CHAR + (count?.let { 9f + it.toString().length * COUNT_CHAR } ?: 0f)
    }

    /** Whether keychain [k] is clear of the focused game's caption, from [capLeft] to [capRight] on the screen. */
    fun clear(k: Keychain, capLeft: Float, capRight: Float): Boolean =
        k.x + KEY_W / 2 + KEY_GAP < capLeft || k.x - KEY_W / 2 - KEY_GAP > capRight

    /** A caption's width, estimated from its words (14 dp bold title, 13 dp line after it, 380 dp at most). */
    fun captionWidth(title: String, sub: String): Float =
        min(380f, title.length * 8.1f + if (sub.isEmpty()) 0f else 9f + sub.length * 6.9f)

    private fun seed(key: String): Int = key.hashCode() * 0x9E3779B1.toInt()

    /** Posters start right of [LEFT_MIN] of the screen at the least, and [TITLE_ROOM] past the title. */
    const val LEFT_MIN = 0.42f
    const val TITLE_ROOM = 40f
    const val EDGE = 14f

    /** A poster's width (dp) and how much wider it may be. */
    const val POSTER_W = 76f
    const val POSTER_W_MORE = 10f

    /** Room either side of a poster in its part of the wall (its tilt needs some). */
    const val SLACK = 8f

    /** How far above the line a shelf's poster's top is: under the caption of the shelf above, and its plank. */
    const val POSTER_TOP = 178f
    const val TOP_JITTER = 6f
    const val TILT = 3f

    /** How many shelves in a hundred have two posters. */
    const val TWO_PERCENT = 55

    /** The games a poster tries in turn for one with a poster or flyer (about a fifth of games have one). */
    const val PICKS = 8

    /**
     * An empty bay's posters: their tops under the caption and the keychains of the shelf above (BAY under its line, the
     * caption [LIP] + 7 + 20 dp under it, the keychains [KEY_TOP] + [KEY_BASE] + [KEY_DROP_MAX]).
     */
    const val PAD_POSTERS = 3
    const val PAD_W = 94f
    const val PAD_TOP = BAY - 54f

    /** Variants of a poster's finish (tape or pins, its age) and of a charm's colours. */
    const val VARIANTS = 6

    /** A keychain's print: [KEY_W] wide, [KEY_BASE] tall plus its drop; it hangs from just inside the plank's lip. */
    const val KEY_W = 26f
    const val KEY_BASE = 30f
    const val KEY_DROP_MIN = 2f
    const val KEY_DROP_MAX = 7f
    const val KEY_TOP = LIP - 4f
    const val KEY_EDGE = PX + 24f

    /** Room kept between a keychain and the caption. */
    const val KEY_GAP = 6f

    private const val TITLE_CHAR = 10.4f
    private const val COUNT_CHAR = 7.6f
}
