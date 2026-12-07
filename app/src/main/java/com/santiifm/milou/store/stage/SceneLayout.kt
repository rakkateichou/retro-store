package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.ObjectKind
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where things stand on the top screen (dp, 833 x 468), shared by every renderer (pure: the mockup's `dir-d.js`
 * geometry). World y grows downwards; the camera's y is subtracted.
 */
object SceneLayout {
    const val W = 833f
    const val H = 468f
    const val PX = 36f
    const val HEADER_H = 44f
    const val DOWNLOAD_LINE = 302f
    const val DOWNLOAD_RADIUS = 204f

    /** Where the focused shelf's bay comes to rest, under the header (its title [TUP] above that). */
    const val TOP = 52f

    /** The Store tab's first bay: right under the header, where the Library's is ([LIB_TOP]). */
    const val SHELF0 = 62f

    /** A bay: the title at its top, objects standing on the plank at [LINE], the caption under the plank's lip. */
    const val BAY = 226f
    const val LINE = 166f
    const val OBJ_H = 136f
    const val OBJ_W = 150f
    const val GAP = 16f

    /** The title sits this far above the bay, so a lifted, focused object never reaches it. */
    const val TUP = 10f

    /** Library and Downloads: a label under every object. */
    const val BAY_L = 250f
    const val LIP = 14f

    /** The Library's first bay (the mockup's 104 less its chip row, which the owner dropped). */
    const val LIB_TOP = 62f

    /**
     * The Library's games ([LibraryShelf]) are as large as fits [RACK_W] x [RACK_H] (the one pulled out comes forward
     * and must stay under the header, or the plank over it).
     */
    const val RACK_W = 170f
    const val RACK_H = 136f

    /**
     * Milou r: the Library's bookcase. Plank p's bay starts at [LIB0] + p * [LIB_BAY], the plank's top [LIB_LINE] down
     * it; a plank is [LIB_DEPTH] deep, so a case standing spine out fits on it. The camera shows the focused plank
     * where the first one is, under the header, and the next one under it.
     */
    const val LIB0 = 48f
    const val LIB_LINE = 152f
    const val LIB_BAY = 206f
    // One complete block-print repeat in the 480 x 816 Willow Bough scan.
    const val LIB_PAPER_H = 2f * LIB_BAY
    const val LIB_PAPER_W = LIB_PAPER_H * 480f / 816f
    const val LIB_DEPTH = 172f

    const val COLS = 6
    const val CELL_W = 112f
    const val CELL_P = 130f
    const val G_TOP = 58f
    const val G_LINE = 128f
    const val G_P = 214f

    /** How far ahead of the focused object a track keeps in view (the next one peeks in). */
    const val LOOK = 56f

    /** The width a shelf's track scrolls in. */
    const val VIEW = W - 2 * PX

    // ---------- object sizes ----------

    /** An object's front, in dp, as it stands in [mode] (the mockup's `pxFor`). */
    fun size(consoleId: String, mode: SizeMode) = size(ObjectFormat.of(consoleId), mode)

    fun size(f: KitFormat, mode: SizeMode): Pair<Float, Float> {
        val px = pxFor(f, mode)
        return Pair((f.w * px).roundToInt().toFloat(), (f.h * px).roundToInt().toFloat())
    }

    /** dp per mm of an object standing in [mode] (the mockup's `pxFor`): the 3D stage builds it at this scale. */
    fun pxFor(consoleId: String, mode: SizeMode) = pxFor(ObjectFormat.of(consoleId), mode)

    fun pxFor(f: KitFormat, mode: SizeMode): Float {
        return when (mode) {
            SizeMode.CON -> f.fit(OBJ_W, OBJ_H)
            SizeMode.MIX -> min(f.mix(OBJ_H), f.fit(OBJ_W, OBJ_H))
            SizeMode.CELL -> min(f.mix(120f), f.fit(CELL_W, 124f))
            SizeMode.CCELL -> f.fit(CELL_W, 122f)
            SizeMode.DL -> f.fit(189f, 208f)
            SizeMode.TT -> f.fit(148f, 160f)
            SizeMode.PAGE -> if (f.kind == ObjectKind.CART) f.fit(250f, 232f) else f.fit(164f, 232f)
            SizeMode.RACK -> f.fit(RACK_W, RACK_H)
        }
    }

    /** A slot on a track: its left edge and its front's size. */
    data class Slot(val x: Float, val w: Float, val h: Float)

    /** Objects left to right with [gap] between them, bottoms on the plank. */
    fun track(sizes: List<Pair<Float, Float>>, gap: Float = GAP): List<Slot> {
        var x = 0f
        return sizes.map { (w, h) -> Slot(x, w, h).also { x += w + gap } }
    }

    /**
     * The track's scroll offset that keeps the focused slot [c] in [view], with [LOOK] of the next one in view too
     * (except at the ends), moving as little as it can from [prev] (the mockup's `scrollTo`).
     */
    fun scrollTo(items: List<Slot>, c: Int, prev: Float, view: Float = VIEW): Float {
        if (items.isEmpty()) return 0f
        val last = items.last()
        val total = last.x + last.w
        val it = items[c.coerceIn(0, items.size - 1)]
        val i = c.coerceIn(0, items.size - 1)
        val before = if (i > 0) LOOK else 0f
        val after = if (i < items.size - 1) LOOK else 0f
        var off = prev
        if (it.x - off < before) off = it.x - before
        if (it.x + it.w - off > view - after) off = it.x + it.w - view + after
        return off.coerceIn(0f, max(0f, total - view))
    }

    // ---------- the camera ----------

    /** The Store tab's camera: the focused shelf's title right under the header; the first shelf at the top. */
    fun storeCamY(row: Int): Float = if (row <= 0) 0f else SHELF0 + row * BAY - TUP - TOP

    /** The top of the Store tab's shelf [i] (its bay). */
    fun storeRowTop(i: Int): Float = SHELF0 + i * BAY

    fun libraryCamY(row: Int): Float = if (row <= 0) 0f else LIB_TOP + row * BAY_L - TUP - TOP

    fun libraryRowTop(i: Int): Float = LIB_TOP + i * BAY_L

    /** The top of the Library's plank [p]'s bay, and the camera that shows it under the header. */
    fun plankTop(p: Int): Float = LIB0 + p * LIB_BAY

    fun plankCamY(p: Int): Float = if (p <= 0) 0f else p * LIB_BAY

    /** A grid's row [r] (search results, a console's games) and the camera that shows it under the header. */
    fun gridRowTop(r: Int): Float = G_TOP + 24f + r * G_P

    fun gridCamY(r: Int): Float = if (r <= 0) 0f else gridRowTop(r) - HEADER_H - 24f

    /**
     * The 3D stage's grids, as the mockup lays them out (dir-d.js `syncGrid`): row [r]'s bay starts at
     * `G_TOP + r * G_P`, its plank at [G_LINE] below that; no title over the grid (the header names it).
     */
    fun gridBayTop(r: Int): Float = G_TOP + r * G_P

    /** A grid cell [k]'s object, [w] wide, centred in its cell on the row's track (dir-d.js `syncGrid`). */
    fun cellX(k: Int, w: Float): Float = k * CELL_P + (CELL_W - w) / 2

    /**
     * The 3D stage's camera over a grid whose focused row is [r]: the row where the first one is, at the top, as the
     * Store tab's shelves ([storeCamY]), [GRID_DROP] lower, so the tallest cases stay clear of the header's shadow.
     * The mockup kept the row above in view, so the focused row sat at the bottom.
     */
    fun gridCamY3d(r: Int): Float = max(0, r) * G_P - GRID_DROP

    /** How far below the header a grid's row stands (its tall cases reached into the header's shadow). */
    const val GRID_DROP = 22f

    /** Search's console cubbies. */
    const val TILE_COLS = 4
    const val TILE_W = (W - 2 * PX - 3 * 14f) / 4
    const val TILE_H = 100f
    const val TILE_TOP = 88f
    const val TILE_GAP = 14f

    /** The console cubbies' camera: the focused row where the first one is, at the top, as the Store tab's shelves. */
    fun tilesCamY(r: Int): Float = max(0, r) * (TILE_H + TILE_GAP)

    /** Whether a band of the world from [top] to [bottom] shows with the camera at [camY]. */
    fun sees(top: Float, bottom: Float, camY: Float): Boolean = bottom >= camY && top <= camY + H

    // ---------- glides ----------

    /** The glides' curve: cubic-bezier(.2, .75, .25, 1). */
    val EASE = floatArrayOf(0.2f, 0.75f, 0.25f, 1f)

    /** A track's glide (ms): normal, and while a D-pad is held. */
    const val TRACK_MS = 240
    const val TRACK_FAST_MS = 150

    /**
     * The camera's glide (ms), slower than the mockup's 270 / 190: a step between shelves moves the whole room a
     * bay, and at the mockup's pace that read as a jolt.
     */
    const val CAMERA_MS = 420
    const val CAMERA_FAST_MS = 260

    /**
     * How far the camera may trail its target: a held D-pad never outruns the view. More than a bay, so one step
     * from rest glides all the way: at the mockup's 0.62 of a bay every step first jumped the rest of the way.
     */
    const val CAMERA_LAG = BAY * 1.6f

    /** How far a track may trail its target: about one object. */
    fun trackLag(focusedW: Float): Float = focusedW + GAP + 24f

    /** Where a glide starts from when retargeted: where it is now, but never more than [lag] behind [target]. */
    fun lagged(current: Float, target: Float, lag: Float): Float = current.coerceIn(target - lag, target + lag)
}
