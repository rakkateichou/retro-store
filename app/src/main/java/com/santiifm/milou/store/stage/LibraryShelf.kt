package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.ShelfRow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Milou r: the Library as one bookcase (pure). Every console's games go side by side along its planks, one console
 * after another, each set held up by a bookend and named by a label-maker tag on the plank's lip; a set too long for
 * a plank goes on on the next. It is lived in: a set's first game stands face out and the rest spine out, the last one
 * slumped against its neighbour, or a few lying in a pile with one leaning on it, each console its own way ([arrange],
 * from its key alone, so it looks the same every time). The game under the cursor comes out facing front, the games
 * after it moved over to make room ([pull]); up and down go to the nearest game on the plank over or under it
 * ([vertical]).
 */
object LibraryShelf {
    /** Leave the wall brackets at both ends clear, including their inward perspective projection. */
    const val CAPTION_INSET = 44f

    fun captionLeft(left: Float, width: Float): Float =
        left.coerceIn(CAPTION_INSET, SceneLayout.W - CAPTION_INSET - width)

    /** How a game rests: face out, spine out, leaning left or right on its neighbour, or lying in a pile. */
    enum class Pose { FACE, SPINE, LEAN_L, LEAN_R, LIE }

    /** A console's games in the Library's order: its row's [key], the console's [name], the games' ids. */
    data class Group(val key: String, val name: String, val consoleId: String, val ids: List<String>, val formats: List<KitFormat> = emptyList())

    /**
     * A game on its plank: its [group] and place in it ([col]); where its middle rests along the plank ([cx], dp from
     * the plank's start), how far over (+) or under (-) where it would stand upright ([lift], dp), its roll ([lean],
     * degrees clockwise on the screen: lying is -90, its top to the left so its spine reads) and its depth on the plank
     * ([z]); the floor it takes ([left]..[right]). Its size as the 3D stage builds it ([px] dp per mm). [pile]: the pile
     * it lies in (-1: none) and [level] its place in it from the bottom; [on]: the pieces (by index on the plank) it
     * leans on.
     */
    data class Piece(
        val group: Int, val col: Int, val id: String, val pose: Pose,
        val cx: Float, val lift: Float, val lean: Float, val z: Float, val left: Float, val right: Float,
        val w: Float, val h: Float, val d: Float, val px: Float,
        val pile: Int = -1, val level: Int = 0, val on: List<Int> = emptyList(),
    )

    /** A bookend: its plate's left at [x], [h] dp tall, painted [tone] (an index of the stage's bookend colours). */
    data class Bookend(val group: Int, val x: Float, val h: Float, val tone: Int)

    /** A label-maker tag on the plank's lip: its left at [x], its [text], the tape's [tone], [tilt] degrees askew. */
    data class Tag(val group: Int, val x: Float, val text: String, val tone: Int, val tilt: Float)

    /** A plank: its games in order, its bookends and tags; [length] the floor they take, [room] the most one needs to come out. */
    data class Plank(val pieces: List<Piece>, val ends: List<Bookend>, val tags: List<Tag>, val length: Float, val room: Float)

    /** The bookcase: its planks top to bottom. */
    class Pack(val planks: List<Plank>) {
        private val plankOf = HashMap<Long, Int>()
        private val indexOf = HashMap<Long, Int>()

        init {
            planks.forEachIndexed { p, plank ->
                plank.pieces.forEachIndexed { i, it ->
                    val k = key(it.group, it.col)
                    plankOf[k] = p
                    indexOf[k] = i
                }
            }
        }

        /** Where game [col] of group [group] is: its plank and its index there. */
        fun find(group: Int, col: Int): Pair<Int, Int>? {
            val k = key(group, col)
            val p = plankOf[k] ?: return null
            return p to indexOf.getValue(k)
        }

        private fun key(group: Int, col: Int) = (group.toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)
    }

    /**
     * How a plank looks with piece [focus] out: each piece's move along the plank, lift and roll, and the bookends' and
     * tags' moves. The focused one stands up straight in the middle of the room it is given; one leaning on it stands
     * up too, on its own floor, and the ones lying on it in a pile come down. Milou r: one taken from a pile stands beside
     * it, the games after it moving over (it had stood up in the pile's middle, through the ones left lying there).
     */
    class Pulled(val shift: FloatArray, val lift: FloatArray, val lean: FloatArray, val endShift: FloatArray, val tagShift: FloatArray)

    /** The Library's rows as the store has them, as groups. */
    fun groupsOf(rows: List<ShelfRow>, data: StoreData? = null): List<Group> =
        rows.map { r -> Group(r.key, r.title, r.items.firstOrNull()?.consoleId ?: "", r.items.map { it.id },
            r.items.map { item -> data?.let { ObjectFormat.of(item, it.metaOf(item.gameKey)) } ?: ObjectFormat.of(item.consoleId) }) }

    /** The Library's rows as the stage has them, as groups (the same as [groupsOf] the store's). */
    fun groupsOfScene(rows: List<SceneRow>): List<Group> =
        rows.map { r -> Group(r.key, r.title, r.objects.firstOrNull()?.item?.consoleId ?: "", r.objects.map { it.id }, r.objects.map { it.format }) }

    fun of(groups: List<Group>, view: Float = SceneLayout.VIEW): Pack {
        memo?.let { (g, v, p) -> if (v == view && g == groups) return p }
        val b = Builder(view)
        groups.forEachIndexed { gi, g -> if (g.ids.isNotEmpty()) b.group(gi, g) }
        return Pack(b.finish()).also { memo = Triple(groups, view, it) }
    }

    // The store asks on every press and the stage on every frame it plans: the same library most of the time.
    @Volatile private var memo: Triple<List<Group>, Float, Pack>? = null

    fun pull(p: Plank, focus: Int): Pulled {
        val n = p.pieces.size
        val shift = FloatArray(n)
        val lift = FloatArray(n) { p.pieces[it].lift }
        val lean = FloatArray(n) { p.pieces[it].lean }
        val ends = FloatArray(p.ends.size)
        val tags = FloatArray(p.tags.size)
        val f = p.pieces.getOrNull(focus) ?: return Pulled(shift, lift, lean, ends, tags)
        val extra = roomOf(f)
        for (i in 0 until n) {
            val q = p.pieces[i]
            when {
                i == focus -> {
                    shift[i] = (if (f.pose == Pose.LIE) 2 * f.right + extra else f.left + f.right + extra) / 2 - f.cx
                    lift[i] = 0f; lean[i] = 0f
                }
                q.pile >= 0 && q.pile == f.pile -> if (q.level > f.level) lift[i] = q.lift - (f.d + PILE_GAP)
                i > focus -> shift[i] = extra
            }
            if (q.pose == Pose.LEAN_L || q.pose == Pose.LEAN_R) {
                // Upright where it leant, its top had been over its neighbour.
                if (focus in q.on) { lift[i] = 0f; lean[i] = 0f; shift[i] += upright(q) - q.cx }
            }
        }
        p.ends.forEachIndexed { i, e -> if (e.x > f.cx) ends[i] = extra }
        p.tags.forEachIndexed { i, t -> if (t.x > f.cx) tags[i] = extra }
        return Pulled(shift, lift, lean, ends, tags)
    }

    /** From game [col] of group [group], the nearest game on the plank over ([dir] -1) or under (+1) it; null: none. */
    fun vertical(pack: Pack, group: Int, col: Int, dir: Int): Pair<Int, Int>? {
        val (p, i) = pack.find(group, col) ?: return null
        val to = pack.planks.getOrNull(p + dir)?.pieces?.takeIf { it.isNotEmpty() } ?: return null
        val x = pack.planks[p].pieces[i].cx
        val best = to.minBy { abs(it.cx - x) }
        return best.group to best.col
    }

    /**
     * How much more floor than it rests on [q] needs to come out facing front, a little clear of its neighbours; one
     * from a pile all of its own, beside it.
     */
    fun roomOf(q: Piece): Float = when (q.pose) {
        Pose.FACE -> 2 * ROOM_FACE
        Pose.LIE -> q.w + 2 * ROOM_FACE
        else -> max(0f, q.w + 2 * ROOM - (q.right - q.left))
    }

    /** Where leaning [q] stands upright: as near where it is as its own floor lets it. */
    private fun upright(q: Piece): Float = q.cx.coerceIn(q.left + q.d / 2, max(q.left + q.d / 2, q.right - q.d / 2))

    /** What a console's tag says: its name if that fits a strip of tape, else its short name ("PSP"). */
    fun tagText(name: String, consoleId: String): String =
        if (name.length <= TAG_CHARS) name.uppercase() else ObjectFormat.shortName(consoleId).uppercase()

    /** About how wide (dp) a tag of [text] is: [com.santiifm.milou.store.stage3d.stage.UiPrints.tag]'s tape. */
    fun tagWidth(text: String): Float = text.length * TAG_CHAR_W + 2 * TAG_PAD

    /**
     * How a console's games rest, from its [key] alone (one of a few ways for its size): the first face out, the rest
     * spine out, then a slump, a pile with one leaning on it, or a pile alone; a long run shows another face now and
     * then.
     */
    fun arrange(key: String, ids: List<String>): List<Pose> {
        val n = ids.size
        val s = mix(key.hashCode())
        val v = Math.floorMod(s, 3)
        return when (n) {
            0 -> emptyList()
            1 -> listOf(Pose.FACE)
            2 -> if (v == 2) listOf(Pose.LIE, Pose.LIE) else listOf(Pose.FACE, Pose.LEAN_L)
            3 -> when (v) {
                0 -> listOf(Pose.FACE, Pose.SPINE, Pose.LEAN_L)
                1 -> listOf(Pose.FACE, Pose.LIE, Pose.LIE)
                else -> listOf(Pose.LEAN_R, Pose.LIE, Pose.LIE)
            }
            4 -> when (v) {
                0 -> listOf(Pose.FACE, Pose.SPINE, Pose.SPINE, Pose.LEAN_L)
                1 -> listOf(Pose.FACE, Pose.LEAN_R, Pose.LIE, Pose.LIE)
                else -> listOf(Pose.FACE, Pose.SPINE, Pose.LIE, Pose.LIE)
            }
            else -> {
                val tail = when (v) {
                    0 -> listOf(Pose.SPINE, Pose.LEAN_L)
                    1 -> listOf(Pose.LEAN_R, Pose.LIE, Pose.LIE)
                    else -> listOf(Pose.LEAN_R, Pose.LIE, Pose.LIE, Pose.LIE)
                }
                val mid = n - 1 - tail.size
                listOf(Pose.FACE) + List(mid) { i ->
                    val face = n >= LONG_RUN && i >= 1 && i < mid - 1 && Math.floorMod(mix(ids[1 + i].hashCode() xor s), FACE_EVERY) == 0
                    if (face) Pose.FACE else Pose.SPINE
                } + tail
            }
        }
    }

    private class Sized(val col: Int, val id: String, val w: Float, val h: Float, val d: Float, val px: Float)

    private class Builder(val view: Float) {
        val planks = ArrayList<Plank>()
        var pieces = ArrayList<Piece>()
        var ends = ArrayList<Bookend>()
        var tags = ArrayList<Tag>()
        var x = 0f
        var room = 0f
        var lastTop = 0f
        var piles = 0

        /** Each set's short tag ("3DS"), for a set too narrow on a plank for its long one. */
        val shorts = HashMap<Int, String>()

        fun finish(): List<Plank> { close(); return planks }

        fun close() {
            if (pieces.isEmpty() && ends.isEmpty()) return
            // Milou r: a tag that would run into the next one (a set carried over with a game or two) says its
            // console's short name.
            val fitted = tags.mapIndexed { k, t ->
                val room = (tags.getOrNull(k + 1)?.x ?: view) - TAG_SPACE - t.x
                val short = shorts[t.group]
                if (tagWidth(t.text) > room && short != null && short.length < t.text.length) t.copy(text = short) else t
            }
            planks += Plank(pieces, ends, fitted, pieces.lastOrNull()?.right ?: x, room)
            pieces = ArrayList(); ends = ArrayList(); tags = ArrayList()
            x = 0f; room = 0f; lastTop = 0f
        }

        fun group(gi: Int, g: Group) {
            val sized = g.ids.mapIndexed { i, id ->
                val f = g.formats.getOrNull(i) ?: ObjectFormat.of(g.consoleId)
                val px = SceneLayout.pxFor(f, SizeMode.RACK)
                Sized(i, id, f.w * px, f.h * px, max(2.5f, f.d * px), px)
            }
            val poses = arrange(g.key, g.ids)
            val seed = mix(g.key.hashCode())
            val endH = max(BOOKEND_MIN, sized.maxOf { it.h } * BOOKEND_K)
            val text = tagText(g.name, g.consoleId)
            shorts[gi] = ObjectFormat.shortName(g.consoleId).uppercase()
            var started = false
            var i = 0
            while (i < sized.size) {
                // A unit stays on one plank: a game, or a pile with the one leaning on it.
                var j = i + 1
                if (poses[i] == Pose.LEAN_R || poses[i] == Pose.LIE) while (j < sized.size && poses[j] == Pose.LIE) j++
                val unit = sized.subList(i, j)
                val unitPoses = poses.subList(i, j)
                val lead = if (started) 0f else BOOKEND_T + BOOKEND_GAP + if (pieces.isNotEmpty() || ends.isNotEmpty()) GROUP_GAP else 0f
                val (width, need) = measure(unit, unitPoses)
                if (pieces.isNotEmpty() && x + lead + width + max(room, need) > view) {
                    close()
                    started = false
                }
                if (!started) {
                    if (pieces.isNotEmpty() || ends.isNotEmpty()) x += GROUP_GAP
                    ends += Bookend(gi, x, endH, Math.floorMod(seed, BOOKEND_TONES))
                    tags += Tag(gi, x + TAG_IN, text, Math.floorMod(seed ushr 8, TAG_TONES), ((Math.floorMod(seed ushr 16, 9) - 4) / 4f) * TAG_TILT)
                    x += BOOKEND_T + BOOKEND_GAP
                    lastTop = endH
                    started = true
                }
                // Milou r: a slumped game with none of its set before it on this plank (the rest of its set carried
                // over without it) would lean on the bookend alone, its top out past the plank's start: it stands face
                // out instead.
                val first = unitPoses[0] == Pose.LEAN_L && pieces.none { it.group == gi }
                place(gi, unit, if (first) listOf(Pose.FACE) else unitPoses)
                i = j
            }
        }

        /** The floor [unit] takes and the most room one of its games needs to come out. */
        private fun measure(unit: List<Sized>, poses: List<Pose>): Pair<Float, Float> {
            val saveP = pieces; val saveX = x; val saveR = room; val saveT = lastTop; val saveN = piles
            pieces = ArrayList(); x = 0f; room = 0f
            place(-1, unit, poses)
            val r = pieces.lastOrNull()?.right ?: 0f
            val need = room
            pieces = saveP; x = saveX; room = saveR; lastTop = saveT; piles = saveN
            return r to need
        }

        private fun place(gi: Int, unit: List<Sized>, poses: List<Pose>) {
            if (poses[0] == Pose.LEAN_R || poses[0] == Pose.LIE) pile(gi, unit, poses) else single(gi, unit[0], poses[0])
        }

        private fun single(gi: Int, s: Sized, pose: Pose) {
            val idx = pieces.size
            val q = when (pose) {
                Pose.FACE -> Piece(gi, s.col, s.id, pose, x + s.w / 2, 0f, 0f, jitter(s.id, FACE_Z) - FACE_Z, x, x + s.w, s.w, s.h, s.d, s.px)
                Pose.LEAN_L -> {
                    // Its foot slid out from its neighbour, its top resting on it.
                    val t = angle(s.id)
                    val g = min(lastTop, s.h * cos(t)) * tan(t) + LEAN_GAP
                    val pivot = x + g
                    val cx = pivot + s.d / 2 * cos(t) - s.h / 2 * sin(t)
                    val lift = s.d / 2 * sin(t) + s.h / 2 * cos(t) - s.h / 2
                    Piece(gi, s.col, s.id, pose, cx, lift, -deg(t), jitter(s.id, SPINE_Z), x, pivot + s.d * cos(t), s.w, s.h, s.d, s.px,
                        on = if (idx > 0) listOf(idx - 1) else emptyList())
                }
                else -> Piece(gi, s.col, s.id, Pose.SPINE, x + s.d / 2, 0f, 0f, jitter(s.id, SPINE_Z), x, x + s.d, s.w, s.h, s.d, s.px)
            }
            add(q, if (pose == Pose.FACE) FACE_GAP else SPINE_GAP)
            lastTop = if (pose == Pose.LEAN_L) s.h * cos(angle(s.id)) else s.h
        }

        private fun pile(gi: Int, unit: List<Sized>, poses: List<Pose>) {
            val lying = unit.filterIndexed { k, _ -> poses[k] == Pose.LIE }
            val height = lying.sumOf { (it.d + PILE_GAP).toDouble() }.toFloat()
            val base = pieces.size
            val leaner = poses[0] == Pose.LEAN_R
            var start = x
            if (leaner) {
                val s = unit[0]
                val t = angle(s.id)
                val pivot = x + s.d
                val cx = pivot - s.d / 2 * cos(t) + s.h / 2 * sin(t)
                val lift = s.d / 2 * sin(t) + s.h / 2 * cos(t) - s.h / 2
                val g = min(height, s.h * cos(t)) * tan(t) + LEAN_GAP
                val on = List(lying.size) { base + 1 + it }
                pieces += Piece(gi, s.col, s.id, Pose.LEAN_R, cx, lift, deg(t), jitter(s.id, SPINE_Z), x, pivot + g, s.w, s.h, s.d, s.px, on = on)
                room = max(room, roomOf(pieces.last()))
                start = pivot + g
            }
            val pileId = piles++
            val span = (lying.maxOfOrNull { it.h } ?: 0f) + 2 * PILE_PAD
            var y = 0f
            lying.forEachIndexed { level, s ->
                val dx = (Math.floorMod(mix(s.id.hashCode()), 9) - 4) / 4f * PILE_PAD
                val cx = start + span / 2 + dx
                pieces += Piece(gi, s.col, s.id, Pose.LIE, cx, y + s.d / 2 - s.h / 2, -90f, jitter(s.id, PILE_Z), start, start + span,
                    s.w, s.h, s.d, s.px, pile = pileId, level = level)
                room = max(room, roomOf(pieces.last()))
                y += s.d + PILE_GAP
            }
            x = start + span + SPINE_GAP
            lastTop = height
        }

        private fun add(q: Piece, gap: Float) {
            pieces += q
            room = max(room, roomOf(q))
            x = q.right + gap
        }
    }

    private fun angle(id: String): Float = Math.toRadians((LEAN_MIN + Math.floorMod(mix(id.hashCode() * 31 + 7), LEAN_SPREAD)).toDouble()).toFloat()

    private fun deg(rad: Float): Float = Math.toDegrees(rad.toDouble()).toFloat()

    /** -[k]..[k] dp, the game's own. */
    private fun jitter(id: String, k: Float): Float = (Math.floorMod(mix(id.hashCode() * 17 + 3), 9) - 4) / 4f * k

    private fun mix(x: Int): Int {
        var h = x * 0x9E3779B1.toInt()
        h = h xor (h ushr 16); h *= 0x7FEB352D
        h = h xor (h ushr 15); h *= 0x846CA68B.toInt()
        return h xor (h ushr 16)
    }

    /** A bookend's plate: [BOOKEND_T] dp thick, [BOOKEND_K] of its set's height (at least [BOOKEND_MIN]); games stand [BOOKEND_GAP] off it. */
    const val BOOKEND_T = 3f
    const val BOOKEND_K = 0.58f
    const val BOOKEND_MIN = 56f
    const val BOOKEND_GAP = 1.5f
    const val BOOKEND_TONES = 4

    /** Between a set's last game and the next set's bookend. */
    const val GROUP_GAP = 16f

    const val SPINE_GAP = 1.2f
    const val FACE_GAP = 3f

    /** A leaning game's foot is this much more off its neighbour than its slant needs. */
    const val LEAN_GAP = 0.5f
    const val LEAN_MIN = 7
    const val LEAN_SPREAD = 7

    /** A pile: each game this much over the one under it, shuffled up to [PILE_PAD] either way. */
    const val PILE_GAP = 0.4f
    const val PILE_PAD = 4f

    /** How far games stand in or out of line (dp across the plank's depth). */
    const val SPINE_Z = 4f
    const val FACE_Z = 4f
    const val PILE_Z = 3f

    /** Clear of its neighbours on either side, a game out of the shelf (a face-out one: it only comes forward). */
    const val ROOM = 12f
    const val ROOM_FACE = 4f

    /** A run of at least [LONG_RUN] shows about one game in [FACE_EVERY] face out. */
    const val LONG_RUN = 8
    const val FACE_EVERY = 9

    /** A tag starts this far into its set; a name of up to [TAG_CHARS] fits a tag; it hangs up to [TAG_TILT] degrees askew. */
    const val TAG_IN = 6f
    const val TAG_CHARS = 12
    const val TAG_TONES = 4
    const val TAG_TILT = 1.6f

    /** A tag's letter (condensed bold, spaced) and its tape's ends past its text, about, in dp. */
    const val TAG_CHAR_W = 5.1f
    const val TAG_PAD = 4.5f

    /** Clear between one tag and the next. */
    const val TAG_SPACE = 3f
}
