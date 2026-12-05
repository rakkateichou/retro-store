package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage.HeroCard
import com.santiifm.milou.store.stage.HeroRow
import com.santiifm.milou.store.stage.ObjMark
import com.santiifm.milou.store.stage.SceneGrid
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SceneLayout.BAY
import com.santiifm.milou.store.stage.SceneLayout.BAY_L
import com.santiifm.milou.store.stage.SceneLayout.CELL_P
import com.santiifm.milou.store.stage.SceneLayout.CELL_W
import com.santiifm.milou.store.stage.SceneLayout.COLS
import com.santiifm.milou.store.stage.SceneLayout.GAP
import com.santiifm.milou.store.stage.SceneLayout.G_LINE
import com.santiifm.milou.store.stage.SceneLayout.G_P
import com.santiifm.milou.store.stage.SceneLayout.H
import com.santiifm.milou.store.stage.SceneLayout.HERO_H
import com.santiifm.milou.store.stage.SceneLayout.HERO_TOP
import com.santiifm.milou.store.stage.SceneLayout.LINE
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.TUP
import com.santiifm.milou.store.stage.SceneLayout.VIEW
import com.santiifm.milou.store.stage.SceneLayout.W
import com.santiifm.milou.store.stage.SceneObject
import com.santiifm.milou.store.stage.SceneRow
import com.santiifm.milou.store.stage.SceneTile
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.stage.StageScene
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.ObjectKind
import com.santiifm.milou.store.state.DownloadSections
import com.santiifm.milou.store.state.TapTarget
import kotlin.math.max
import kotlin.math.min

/** The text under an object (Library, Downloads, grids): its title (up to [titleLines] lines), the lines under it. */
data class ObjLabel(val title: String, val sub: List<String>, val width: Float, val titleLines: Int)

/**
 * One game standing on a shelf of the 3D stage: its place on its row's track ([x] its left edge, dp), its size
 * ([w] x [h] x [d] dp, built at [px] dp per mm), the look its object takes, the text under it and what a tap on it
 * means.
 */
data class PlacedObject(
    val key: String,
    val obj: SceneObject,
    val x: Float,
    val w: Float,
    val h: Float,
    val d: Float,
    val px: Float,
    /** Where its label starts on the track (its cell's left in a grid, its own left elsewhere). */
    val labelX: Float,
    val look: ObjLook,
    val label: ObjLabel?,
    val tap: TapTarget,
) {
    val consoleId: String get() = obj.item.consoleId

    /** How far toward the viewer it stands: near the plank's front edge (dir-d.js `zObj`). */
    val z: Float get() = ShelfPlanner.zObj(d)

    /** Its object is built for this: another size is another object. */
    val buildKey: String get() = "$key@$px"
}

/** The focused game's title under the plank (dir-d.js `.d-cap`): at [x] on the track, right-aligned when [right]. */
data class Caption(val title: String, val sub: String, val x: Float, val right: Boolean)

/**
 * A shelf of the 3D stage (dir-d.js `Row.update` spec): its plank's top at [line] (world CSS y), its back panel
 * [back] dp up from there (0: none), its title [titleY] from the line, its track from [x0] scrolled by [off], and the
 * objects in its build window.
 */
data class PlacedRow(
    val key: String,
    val line: Float,
    val back: Float,
    val title: String?,
    val count: Int?,
    val titleY: Float,
    val x0: Float,
    val off: Float,
    val active: Boolean,
    /** The focused object's index in [objects] (-1: none). */
    val focus: Int,
    /** The focused object's width, for the track's lag cap. */
    val focusW: Float?,
    val fast: Boolean,
    val objects: List<PlacedObject>,
    val caption: Caption?,
    /** Labels that would show only a sliver at the screen's bottom edge wait (dir-d.js `labcut`). */
    val labelsCut: Boolean,
)

/** A featured card in its slot (dir-d.js `heroCard`): the game on its ledge, in [look]. */
data class PlacedHeroCard(
    val slot: Int,
    val index: Int,
    val card: HeroCard,
    val current: Boolean,
    val focused: Boolean,
    val look: ObjLook,
    val w: Float,
    val h: Float,
    val d: Float,
    val px: Float,
)

/** The featured display: [pos] counts every step, so its track glides across the wrap. */
data class PlacedHero(val pos: Int, val count: Int, val cards: List<PlacedHeroCard>)

/** A game standing in a console's cubby: [x] its left in the cubby, [z] its depth. */
data class PlacedTileObject(val key: String, val obj: SceneObject, val x: Float, val w: Float, val h: Float, val d: Float, val px: Float, val z: Float, val look: ObjLook)

/** A console's cubby on Search: its top-left at ([x], [y]). */
data class PlacedTile(val tile: SceneTile, val x: Float, val y: Float, val focused: Boolean, val objects: List<PlacedTileObject>)

/** What the 3D stage shows for a scene: one world, its camera, shelves, featured display, cubbies. */
data class StagePlan(
    val worldKey: String,
    val world: World,
    val camY: Float,
    val fast: Boolean,
    val rows: List<PlacedRow>,
    val hero: PlacedHero? = null,
    val tiles: List<PlacedTile>? = null,
    /** A line over the world ("Browse by console"). */
    val heading: String? = null,
    val empty: String? = null,
)

/** Where the stage's glides are now (null: at their target), so the plan builds what they pass on their way. */
interface GlideNow {
    fun camera(): Float? = null

    /** A row's scroll offset now. */
    fun track(rowKey: String): Float? = null

    /** The featured display's position now, in cards. */
    fun hero(): Float? = null

    companion object {
        val AT_TARGET: GlideNow = object : GlideNow {}
    }
}

/**
 * The 3D stage's layout (pure): a [StageScene] as shelves, objects and cards with their places and looks, from the
 * mockup's `dir-d.js` (`syncStore`, `syncLib`, `syncDl`, `syncGrid`, `syncTiles`, `syncHero`). Remembers each shelf's
 * scroll offset (a track moves only when it has to), and builds only what is on screen or on the way there, plus the
 * next shelf and the next object (their prints load before they show).
 */
class ShelfPlanner {
    private val offs = HashMap<String, Float>()

    fun plan(s: StageScene, now: GlideNow = GlideNow.AT_TARGET): StagePlan = when (s.world) {
        World.STORE -> store(s, now)
        World.LIBRARY, World.DOWNLOADS -> shelves(s, now)
        World.SEARCH -> if (s.tiles != null) tiles(s) else grid(s, now)
        World.CONSOLE -> grid(s, now)
    }

    // ---------- the Store tab ----------

    private fun store(s: StageScene, now: GlideNow): StagePlan {
        val camY = SceneLayout.storeCamY(s.row)
        val span = span(camY, now.camera())
        val rows = ArrayList<PlacedRow>()
        s.rows.forEachIndexed { i, r ->
            val top = SceneLayout.storeRowTop(i)
            if (!sees(span, top - 70f, top + LINE + 45f)) return@forEachIndexed
            rows += row(
                s.worldKey, r, top + LINE, BAY, -LINE - TUP, i == s.row, s.fast, camY, now,
                caption = true, dim = true,
            ) { o -> TapTarget.ShelfItem(r.key, o.id) }
        }
        pads(rows, SceneLayout.storeRowTop(s.rows.size), BAY, LINE, camY, span)
        val hero = s.hero?.takeIf { sees(span, HERO_TOP, HERO_TOP + HERO_H) }?.let { hero(it, s.row < 0, now) }
        return StagePlan(s.worldKey, s.world, camY, s.fast, rows, hero = hero, empty = s.empty)
    }

    private fun hero(h: HeroRow, focused: Boolean, now: GlideNow): PlacedHero {
        val n = h.cards.size
        val slots = sortedSetOf<Int>()
        for (slot in h.pos - 1..h.pos + 1) slots += slot
        // The cards the track passes on its way from where it is now.
        now.hero()?.let { at -> for (slot in kotlin.math.floor(at).toInt() - 1..kotlin.math.ceil(at).toInt() + 1) slots += slot }
        val cards = if (n == 0) emptyList() else slots.map { slot ->
            val i = ((slot % n) + n) % n
            val card = h.cards[i]
            val current = slot == h.pos
            val f = current && focused
            val (w, hh, px) = size(card.obj, SizeMode.HERO)
            PlacedHeroCard(
                slot, i, card, current, f,
                look(card.obj, focused = f, aim = HERO_AIM, dim = !f),
                w, hh, depth(card.obj, px), px,
            )
        }
        return PlacedHero(h.pos, n, cards)
    }

    // ---------- Library and Downloads ----------

    private fun shelves(s: StageScene, now: GlideNow): StagePlan {
        val camY = SceneLayout.libraryCamY(s.row)
        val span = span(camY, now.camera())
        val rows = ArrayList<PlacedRow>()
        s.rows.forEachIndexed { i, r ->
            val top = SceneLayout.libraryRowTop(i)
            if (!sees(span, top - 70f, top + LINE + 70f)) return@forEachIndexed
            val open = r.key == DownloadSections.ACTIVE
            rows += row(
                s.worldKey, r, top + LINE, BAY_L, -LINE - TUP, i == s.row, s.fast, camY, now,
                caption = false, dim = !open, open = open,
            ) { o ->
                if (s.world == World.DOWNLOADS) TapTarget.DownloadItem(o.id) else TapTarget.LibraryItem(r.key, o.id)
            }
        }
        if (s.rows.isNotEmpty()) pads(rows, SceneLayout.libraryRowTop(s.rows.size), BAY_L, LINE, camY, span)
        return StagePlan(s.worldKey, s.world, camY, s.fast, rows, empty = s.empty)
    }

    // ---------- a shelf ----------

    private fun row(
        world: String,
        r: SceneRow,
        line: Float,
        back: Float,
        titleY: Float,
        active: Boolean,
        fast: Boolean,
        camY: Float,
        now: GlideNow,
        caption: Boolean,
        dim: Boolean,
        open: Boolean = false,
        tapOf: (SceneObject) -> TapTarget,
    ): PlacedRow {
        val sized = r.objects.map { size(it, r.mode) }
        val xs = FloatArray(sized.size)
        var x = 0f
        sized.forEachIndexed { i, (w, _, _) ->
            // The active download stands open: room for its lid on the left (dir-d.js syncDl).
            xs[i] = if (open) x + 0.96f * w - w / 2 + 14f else x
            x = xs[i] + w + if (open) w else GAP
        }
        val col = r.col.coerceIn(0, max(0, sized.size - 1))
        val k = "$world/${r.key}"
        val off = if (open || sized.isEmpty()) 0f else scrollTo(xs, sized, col, offs[k] ?: 0f).also { offs[k] = it }
        val offNow = now.track(r.key) ?: off
        val lo = min(offNow, off) - 40f - PREFETCH_X
        val hi = max(offNow, off) + VIEW + 40f + PREFETCH_X
        val focus = if (active && sized.isNotEmpty()) col else -1
        val objects = ArrayList<PlacedObject>()
        var focusAt = -1
        r.objects.forEachIndexed { i, o ->
            val (w, h, px) = sized[i]
            if (xs[i] + w < lo || xs[i] > hi) return@forEachIndexed
            val f = i == focus
            if (f) focusAt = objects.size
            val sx = PX - off + xs[i] + w / 2
            val label = if (r.labels) ObjLabel(o.item.parts.full, listOf(o.caption).filter { it.isNotEmpty() }, w + GAP - 6f, 2) else null
            objects += PlacedObject(
                o.id, o, xs[i], w, h, depth(o, px), px, xs[i],
                look(o, f, aim = ((sx - MIDX) / MIDX).coerceIn(-1f, 1f), dim = dim, state = if (open) ObjState.OPEN else null),
                label, tapOf(o),
            )
        }
        val cap = if (caption && focus >= 0) {
            val o = r.objects[focus]
            val right = PX - off + xs[focus] > W - 330f
            Caption(o.item.parts.full, o.caption, if (right) xs[focus] + sized[focus].first else xs[focus], right)
        } else null
        return PlacedRow(
            r.key, line, back, r.title, r.count, titleY, PX, off, active, focusAt,
            if (focus >= 0) sized[focus].first else null, fast && active, objects, cap,
            labelsCut = r.labels && line - camY + LIP + 7f > H - 22f,
        )
    }

    /** SceneLayout.scrollTo over exact sizes (the 3D objects aren't rounded). */
    private fun scrollTo(xs: FloatArray, sized: List<Triple<Float, Float, Float>>, c: Int, prev: Float): Float =
        SceneLayout.scrollTo(sized.mapIndexed { i, (w, h, _) -> SceneLayout.Slot(xs[i], w, h) }, c, prev)

    /** Empty bays under the last shelf, so the view is never half black (dir-d.js `pads`). */
    private fun pads(rows: MutableList<PlacedRow>, from: Float, bay: Float, line: Float, camY: Float, span: FloatArray) {
        var top = from
        var k = 0
        while (top < camY + H + 20f && k < 3) {
            if (sees(span, top - 70f, top + line + 45f)) {
                rows += PlacedRow("pad:$k", top + line, bay, null, null, 0f, PX, 0f, false, -1, null, false, emptyList(), null, false)
            }
            k++
            top += bay
        }
    }

    // ---------- grids: search results, a console's games ----------

    private fun grid(s: StageScene, now: GlideNow): StagePlan {
        val g = s.grid ?: return StagePlan(s.worldKey, s.world, 0f, s.fast, emptyList(), empty = s.empty)
        val fi = g.focus
        val focusRow = max(0, fi) / COLS
        val camY = if (fi >= 0) SceneLayout.gridCamY3d(focusRow) else 0f
        val span = span(camY, now.camera())
        val rows = ArrayList<PlacedRow>()
        val n = (g.objects.size + COLS - 1) / COLS
        for (r in 0 until n) {
            val top = SceneLayout.gridBayTop(r)
            if (!sees(span, top - 20f, top + G_LINE + 86f)) continue
            rows += gridRow(s.world, g, r, top + G_LINE, fi, s.fast)
        }
        pads(rows, SceneLayout.gridBayTop(n), G_P, G_LINE, camY, span)
        return StagePlan(s.worldKey, s.world, camY, s.fast, rows, empty = s.empty)
    }

    private fun gridRow(world: World, g: SceneGrid, r: Int, line: Float, fi: Int, fast: Boolean): PlacedRow {
        val first = r * COLS
        val list = g.objects.subList(first, min(g.objects.size, first + COLS))
        var focusAt = -1
        var focusW: Float? = null
        val objects = list.mapIndexed { k, o ->
            val (w, h, px) = size(o, g.mode)
            val f = first + k == fi
            if (f) { focusAt = k; focusW = w }
            val x = SceneLayout.cellX(k, w)
            val sx = PX + x + w / 2
            PlacedObject(
                o.id, o, x, w, h, depth(o, px), px, k * CELL_P,
                look(o, f, aim = ((sx - MIDX) / MIDX).coerceIn(-1f, 1f), dim = fi >= 0),
                ObjLabel(o.item.parts.full, listOf(o.caption).filter { it.isNotEmpty() }, CELL_W, 3),
                if (world == World.CONSOLE) TapTarget.ConsoleGame(o.id) else TapTarget.SearchResult(o.id),
            )
        }
        return PlacedRow(
            "${g.key}:$r", line, G_P, null, null, 0f, PX, 0f, focusAt >= 0, focusAt, focusW, fast && focusAt >= 0,
            objects, null, labelsCut = false,
        )
    }

    // ---------- Search's console cubbies ----------

    private fun tiles(s: StageScene): StagePlan {
        val t = s.tiles!!
        val cols = SceneLayout.TILE_COLS
        val focusRow = if (t.focus >= 0) t.focus / cols else 0
        val camY = SceneLayout.tilesCamY(focusRow)
        val tiles = t.tiles.mapIndexed { i, tile ->
            val f = i == t.focus
            PlacedTile(
                tile,
                PX + (i % cols) * (SceneLayout.TILE_W + SceneLayout.TILE_GAP),
                SceneLayout.TILE_TOP + (i / cols) * (SceneLayout.TILE_H + SceneLayout.TILE_GAP),
                f,
                tileObjects(tile, f, dim = t.focus >= 0 && !f),
            )
        }
        return StagePlan(s.worldKey, s.world, camY, s.fast, emptyList(), tiles = tiles, heading = "Browse by console", empty = s.empty)
    }

    /**
     * The games standing in a cubby (dir-d.js `syncTiles`): up to three, overlapping a little, right-aligned beside the
     * text, as many and as large as fit; the front one comes forward when the cubby is focused.
     */
    private fun tileObjects(tile: SceneTile, focused: Boolean, dim: Boolean): List<PlacedTileObject> {
        val all = tile.objects.take(3)
        if (all.isEmpty()) return emptyList()
        val x0 = 15f + tileTextWidth(tile) + 10f
        val x1 = SceneLayout.TILE_W - 16f
        fun dims(o: SceneObject, mix: Float): Triple<Float, Float, Float> {
            val f = ObjectFormat.of(o.item.consoleId)
            val px = f.mix(mix)
            return Triple(f.w * px, f.h * px, px)
        }
        fun span(list: List<Triple<Float, Float, Float>>) = list.foldIndexed(0f) { k, sum, d -> sum + if (k > 0) d.first * 0.62f else d.first }
        var pick = all.take(1)
        var ds = listOf(dims(all[0], 44f))
        for ((n, mix) in TILE_FITS) {
            if (all.size < n) continue
            val cand = all.take(n).map { dims(it, mix) }
            if (span(cand) <= x1 - x0) { pick = all.take(n); ds = cand; break }
        }
        if (span(ds) > x1 - x0) {
            val d = ds[0]
            val k = max(0.5f, (x1 - x0) / d.first)
            ds = listOf(Triple(d.first * k, d.second * k, d.third * k))
            pick = pick.take(1)
        }
        var right = x1
        val out = ArrayList<PlacedTileObject>()
        for (k in pick.indices.reversed()) {
            val o = pick[k]
            val (w, h, px) = ds[k]
            val d = depth(o, px)
            val front = k == 0
            out += PlacedTileObject(
                o.id, o, right - w, w, h, d, px, 13f + 13f - d / 2 - 3f - k * 7f,
                look(o, focused && front, aim = TILE_AIM, dim = dim),
            )
            right -= w * 0.62f
        }
        return out
    }

    // ---------- helpers ----------

    private fun size(o: SceneObject, mode: SizeMode): Triple<Float, Float, Float> {
        val f = ObjectFormat.of(o.item.consoleId)
        val px = SceneLayout.pxFor(o.item.consoleId, mode)
        return Triple(f.w * px, f.h * px, px)
    }

    private fun depth(o: SceneObject, px: Float): Float = depthOf(ObjectFormat.of(o.item.consoleId), px)

    companion object {
        const val MIDX = W / 2

        /** dir-d.js: objects stand near the front edge of a 64 dp plank. */
        const val DEPTH = 64f

        /** The next shelf, above or below the ones in view, is built too: its prints load before it shows. */
        const val PREFETCH_Y = BAY

        /** About one object beyond either end of the view is built too. */
        const val PREFETCH_X = SceneLayout.OBJ_W + GAP

        /** The featured game turns toward the text (dir-d.js `aim: -0.55`); a cubby's toward the middle. */
        const val HERO_AIM = -0.55f
        const val TILE_AIM = 0.4f

        /** (how many, mixed-shelf size) a cubby tries in turn until its games fit (dir-d.js `syncTiles`). */
        private val TILE_FITS = listOf(3 to 66f, 2 to 72f, 3 to 58f, 2 to 64f, 1 to 76f, 2 to 56f, 1 to 68f, 1 to 60f, 1 to 52f)

        fun zObj(d: Float): Float = DEPTH / 2 - d / 2 - 6f

        /** An object's depth in dp, as the kit builds it (CaseRig: at least 2.5 dp). */
        fun depthOf(format: KitFormat, px: Float): Float = max(2.5f, format.d * px)

        /**
         * The width a cubby's text takes (dir-d.js measures it: the name wraps at 96 dp in 16 dp bold, the count under
         * it in 13 dp): estimated from the longest line, so the layout stays pure.
         */
        fun tileTextWidth(tile: SceneTile): Float {
            val lines = ArrayList<String>()
            var line = ""
            for (word in tile.name.split(' ')) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && t.length * NAME_EM > 96f) { lines += line; line = word } else line = t
            }
            lines += line
            val name = lines.maxOf { min(96f, it.length * NAME_EM) }
            return max(name, "${tile.count} games".length * COUNT_EM)
        }

        private const val NAME_EM = 9.2f
        private const val COUNT_EM = 6.6f

        /** The look an object takes: focused (turned toward the middle by [aim]) or on the shelf, and its download. */
        fun look(o: SceneObject, focused: Boolean, aim: Float, dim: Boolean, state: ObjState? = null): ObjLook = ObjLook(
            state = state ?: if (focused) ObjState.FOCUS else ObjState.SHELF,
            aim = if (focused) aim else 0f,
            progress = o.progress,
            queued = o.mark == ObjMark.QUEUED,
            dim = dim && !focused && state != ObjState.OPEN,
        )

        /** The camera's span: from where it is now to where it goes (dir-d.js `World.setCam`). */
        fun span(target: Float, now: Float?): FloatArray = floatArrayOf(min(target, now ?: target), max(target, now ?: target))

        /**
         * Whether the band [top]..[bottom] (world CSS y) is on screen under the header, now or on the camera's way, or
         * is the next shelf above or below (dir-d.js `World.sees`, plus [PREFETCH_Y]).
         */
        fun sees(span: FloatArray, top: Float, bottom: Float): Boolean =
            bottom >= span[0] + 48f - PREFETCH_Y && top <= span[1] + H + 10f + PREFETCH_Y

        /** Whether a cartridge (it opens by lifting and turning, no lid). */
        fun isCart(consoleId: String): Boolean = ObjectFormat.of(consoleId).kind == ObjectKind.CART
    }
}

/**
 * What changes between two plans of the same world (dir-d.js `World.sync`): shelves and objects that come and go, and
 * objects whose look changed. A focus change only changes looks: nothing is rebuilt.
 */
data class PlanDiff(
    val rowsAdded: Set<String>,
    val rowsRemoved: Set<String>,
    /** Objects as "row key / build key". */
    val objectsAdded: Set<String>,
    val objectsRemoved: Set<String>,
    val looksChanged: Set<String>,
) {
    val rebuilds: Boolean
        get() = rowsAdded.isNotEmpty() || rowsRemoved.isNotEmpty() || objectsAdded.isNotEmpty() || objectsRemoved.isNotEmpty()

    companion object {
        fun objectKey(row: PlacedRow, o: PlacedObject) = "${row.key}/${o.buildKey}"

        fun of(prev: StagePlan?, next: StagePlan): PlanDiff {
            val before = if (prev?.worldKey == next.worldKey) prev.rows.associateBy { it.key } else emptyMap()
            val after = next.rows.associateBy { it.key }
            val oldObjects = before.values.flatMap { r -> r.objects.map { objectKey(r, it) to it.look } }.toMap()
            val newObjects = after.values.flatMap { r -> r.objects.map { objectKey(r, it) to it.look } }.toMap()
            return PlanDiff(
                rowsAdded = after.keys - before.keys,
                rowsRemoved = before.keys - after.keys,
                objectsAdded = newObjects.keys - oldObjects.keys,
                objectsRemoved = oldObjects.keys - newObjects.keys,
                looksChanged = newObjects.filter { (k, look) -> oldObjects[k].let { it != null && it != look } }.keys,
            )
        }
    }
}
