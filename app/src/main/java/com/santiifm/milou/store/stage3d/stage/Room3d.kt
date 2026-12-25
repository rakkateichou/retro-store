package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.KitFormat
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.LibraryShelf
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.H
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.TILE_H
import com.santiifm.milou.store.stage.SceneLayout.TILE_W
import com.santiifm.milou.store.stage.SceneLayout.W
import kotlin.math.min
import com.santiifm.milou.store.stage.StageScene
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.stage.StoreDisplay
import com.santiifm.milou.store.stage3d.Animated
import com.santiifm.milou.store.stage3d.Ease
import com.santiifm.milou.store.stage3d.Glide
import com.santiifm.milou.store.stage3d.KitObject3d
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.RigPose
import com.santiifm.milou.store.stage3d.ScreenRenderer
import com.santiifm.milou.store.stage3d.StageSet
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.state.TapTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The top screen's room in Filament (dir-d.js `World`, `Row`, `syncHero`, `syncTiles`): a world per tab, Search and
 * console page, each with its camera glide, its shelves (back panel, plank, title, a sliding track of the kit's
 * objects, their labels, the focused one's caption), the featured display and the console cubbies; worlds swing in and
 * out under a veil. It builds what [ShelfPlanner] plans and only that: a focus change only sets two objects' looks.
 *
 * The last [KEEP] worlds stay built while hidden (dir-d.css `.d-stage.off`), so coming back is cheap. New objects are
 * built a few per main-loop turn ([BUILD_BUDGET_NS]), focused shelf first, never inside a frame. Main thread only.
 */
class Room3d(
    val screen: ScreenRenderer,
    private val loader: PrintLoader,
    private val scope: CoroutineScope,
    /** Pixels per dp of the flat prints. */
    private val scale: Float,
    resources: Resources,
    /** The posters the store's walls hang (none: box art printed as posters). */
    private val posterSource: PosterSource = PosterSource { null },
) : Animated {
    private val core = screen.core
    val kit = RoomKit(core, resources)
    private val engine = core.engine
    private val tm = kit.tm
    val scene = screen.scene

    /** Never drawn: hidden worlds' objects, and the object a game page took, wait in it. */
    val parking = engine.createScene()
    private val handler = Handler(Looper.getMainLooper())
    private val set = StageSet(screen).light()
    private val planner = ShelfPlanner()
    private val worlds = LinkedHashMap<String, World3d>(8, 0.75f, true)
    private val covering = RoomCover()

    var current: World3d? = null
        private set
    private var leaving: World3d? = null
    private var switch: WorldSwitch? = null
    var mode = MotionMode.FULL

    /** Over the room, not in a world: the veil of a world switch and the game page's backdrop. */
    val front = kit.node(0)
    private val veil = Quad(kit, front, scene, priority = 7, depthCulling = false).apply {
        plain(floatArrayOf(0f, 0f, 0f, 1f))
        opacity(0f)
        place(-40f, -40f, 0f, W + 80f, 560f)
    }

    /** The room stepping back behind a game page (0: in place, 1: back); set by the page. */
    var stepBack: (Long) -> Float = { 0f }

    private val queue = ArrayDeque<Obj3d>()

    // Objects gone from view, hidden, waiting to be destroyed ([retire]).
    private val retired = ArrayDeque<KitObject3d>()
    private var draining = false
    private val drain = object : Runnable {
        override fun run() {
            draining = false
            val now = System.nanoTime()
            val left = Chores.run(queue, retired, BUILD_BUDGET_NS, System::nanoTime,
                build = { o -> if (!o.dead && o.obj == null) o.build(now) },
                destroy = { it.destroy() })
            if (left) post()
            screen.invalidate()
        }
    }
    private var destroyed = false
    private val scratch = FloatArray(16)
    private val pose = RigPose()

    init {
        // The shelves stand about 1000 world units from the camera.
        screen.view.setDynamicLightingOptions(650f, 1400f)
        screen.add(this)
    }

    private fun post() {
        if (draining || destroyed) return
        draining = true
        handler.post(drain)
    }

    /** [o] went out of view: hidden now, destroyed by the [Chores] when no build is waiting. */
    private fun retire(o: KitObject3d) {
        o.moveTo(parking)
        screen.remove(o)
        retired.addLast(o)
        post()
    }

    // ---------- scenes ----------

    /** Shows [s]: plans it, switches worlds when its world changed, applies what changed (nothing: nothing is drawn). */
    fun show(s: StageScene, now: Long = System.nanoTime()) {
        if (destroyed) return
        val cur = current
        if (cur != null && cur.key == s.worldKey) {
            if (!cur.apply(planner.plan(s, cur.glideNow(now)), now, instant = false)) return
        } else {
            val target = worlds.getOrPut(s.worldKey) { World3d(s.worldKey, s.world) }
            target.apply(planner.plan(s, target.glideNow(now)), now, instant = true)
            covering.switchTo(target.key)
            val veilNow = switch?.veil(now) ?: 0f
            leaving?.takeIf { it !== target }?.show(false)
            leaving = null
            switch = null
            veil.opacity(0f)
            if (cur == null || !mode.fades) {
                cur?.show(false)
                target.show(covering.shows(target.key))
                target.place(Mat4())
            } else {
                val (swingIn, swingOut) = Swing.of(cur.key, s.worldKey, s.tabDir)
                leaving = cur
                target.show(false)
                switch = WorldSwitch(mode, now, swingIn, swingOut, veilNow)
            }
            current = target
            trim()
        }
        // Build both visible rows before the objects past their edges.
        queue.sortWith(compareBy<Obj3d> { !it.inViewport }.thenBy { !it.focusRow })
        if (queue.isNotEmpty()) post()
        screen.invalidate()
        screen.requestFrame()
    }

    /**
     * The room's text prints (shelf titles, labels, captions, headings) drawn off the main thread ([Quad.printAsync]):
     * [placed] places the quad once its print is shown, and the screen draws it.
     */
    private fun Quad.later(key: String, draw: () -> android.graphics.Bitmap, placed: (Quad) -> Unit) =
        printAsync(key, scale, scope, draw) { q ->
            placed(q)
            screen.invalidate()
        }

    private fun trim() {
        val keep = setOfNotNull(current, leaving)
        val it = worlds.entries.iterator()
        while (worlds.size > KEEP && it.hasNext()) {
            val e = it.next()
            if (e.value in keep) continue
            e.value.destroy()
            it.remove()
        }
    }

    override fun advance(frameTimeNanos: Long): Boolean {
        val now = frameTimeNanos
        var moving = false
        val cur = current ?: return false
        val sw = switch
        if (sw != null) {
            val shows = sw.incomingShows(now)
            cur.show(shows && covering.shows(cur.key))
            leaving?.show(!shows)
            veil.opacity(sw.veil(now))
            leaving?.place(sw.swingOut?.matrix(sw.outK(now)) ?: Mat4())
            if (sw.done(now)) {
                switch = null
                leaving?.show(false)
                leaving = null
                veil.opacity(0f)
            } else moving = true
        }
        val inM = sw?.swingIn?.matrix(sw.inK(now)) ?: Mat4()
        val back = stepBack(now)
        cur.place(if (back > 0f) inM * Swing.BACK.matrix(back) else inM)
        if (cur.advance(now)) moving = true
        leaving?.let { if (it.advance(now)) moving = true }
        return moving
    }

    // ---------- taps ----------

    /** What a tap at ([x], [y]) dp hits in the world in view (the nearest object, card or cubby); null for none. */
    fun pick(x: Float, y: Float): TapTarget? {
        val w = current?.takeIf { it.shown && switch == null } ?: return null
        val boxes = ArrayList<PickBox>()
        val now = System.nanoTime()
        for (o in w.objects()) {
            val k = o.obj ?: continue
            if (o.hidden) continue
            k.rig.sample(now, pose)
            boxes += PickBox(o.tap, worldOf(k.root) * PageLayout.poseMatrix(pose), V3(k.w / 2, k.h / 2, k.d / 2))
        }
        w.tiles?.forEach { t ->
            boxes += PickBox(TapTarget.Console(t.consoleId), worldOf(t.node) * Mat4().translate(TILE_W / 2, -TILE_H / 2, 0f), V3(TILE_W / 2, TILE_H / 2, 0.5f))
        }
        return Picker.pick(screen.stage, x, y, boxes)
    }

    /** [e]'s world transform now. */
    fun worldOf(e: Int): Mat4 {
        tm.getWorldTransform(tm.getInstance(e), scratch)
        return Mat4(scratch.copyOf())
    }

    /** The object of game [id] in the world in view: the focused one if it is there twice (a featured game). */
    fun find(id: String): Obj3d? {
        val all = current?.objects()?.filter { it.item.id == id }?.toList().orEmpty()
        return all.firstOrNull { it.look.state == ObjState.FOCUS } ?: all.firstOrNull()
    }

    /** A game page covers the room: it stops drawing (dir-d.js `covT`), until [on] is false again ([RoomCover]). */
    fun cover(on: Boolean) {
        if (!covering.cover(on)) return
        val w = current ?: return
        if (switch == null) w.show(covering.shows(w.key))
        screen.invalidate()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        handler.removeCallbacks(drain)
        queue.clear()
        retired.forEach { it.destroy() }
        retired.clear()
        screen.remove(this)
        worlds.values.forEach { it.destroy() }
        worlds.clear()
        veil.destroy()
        kit.destroyNode(front, null)
        set.destroy()
        engine.destroyScene(parking)
        kit.destroy()
    }

    // ---------- a world ----------

    inner class World3d(val key: String, val kind: World) {
        val root = kit.node(0)
        private val cam = kit.node(root)
        private val wall = when (kind) {
            World.LIBRARY -> kit.wallpaper(root)
            World.DOWNLOADS -> kit.brickWall(root)
            else -> null
        }?.also(scene::addEntity)
        private val camGlide = Glide(0f)
        val rows = LinkedHashMap<String, Row3d>()
        var tiles: List<Tile3d>? = null
        private var heading: Quad? = null
        private var empty: Quad? = null
        var shown = true
            private set
        private var planned: StagePlan? = null
        val cameraTargetY get() = planned?.camY ?: 0f
        private val m = Mat4()

        fun glideNow(now: Long): GlideNow = object : GlideNow {
            override fun camera() = if (camGlide.running(now)) camGlide.value(now) else null
            override fun track(rowKey: String) = rows[rowKey]?.takeIf { it.glide.running(now) }?.glide?.value(now)
        }

        fun objects(): Sequence<Obj3d> =
            rows.values.asSequence().flatMap { it.objs.values.asSequence() } +
                (tiles?.asSequence()?.flatMap { it.objs.asSequence() } ?: emptySequence())

        fun place(at: Mat4) = kit.setTransform(root, at)

        /** Builds and moves what [p] plans; false when it is the plan applied last (nothing changes, nothing to draw). */
        fun apply(p: StagePlan, now: Long, instant: Boolean): Boolean {
            if (p == planned && !instant) return false
            planned = p
            val mode = if (instant) MotionMode.STILL else mode
            StageGlides.retarget(camGlide, p.camY, now, StageGlides.cameraMs(p.fast), StageGlides.CAMERA_LAG, mode, StageGlides.CAMERA_EASE)
            val wanted = p.rows.associateBy { it.key }
            val gone = rows.keys.filter { it !in wanted }
            for (k in gone) rows.remove(k)?.destroy()
            for (r in p.rows) (rows[r.key] ?: Row3d(this, cam, r).also { rows[r.key] = it }).update(r, now, mode)
            if (p.tiles == null) { tiles?.forEach { it.destroy() }; tiles = null } else {
                val ts = tiles ?: p.tiles.map { Tile3d(this, cam, it) }.also { tiles = it }
                ts.forEachIndexed { i, t -> p.tiles.getOrNull(i)?.let { t.update(it, now, mode) } }
            }
            heading = text(heading, p.heading, cam, "head", { UiPrints.heading(it, scale) }) { it.place(PX - UiPrints.PAD, 54f - UiPrints.PAD) }
            empty = text(empty, p.empty, root, "empty", { UiPrints.empty(it, scale) }) {
                it.place(W / 2 - it.w / 2, 468f / 2 - it.h / 2, 0f)
            }
            if (!shown) show(false, force = true)
            return true
        }

        private fun text(q: Quad?, text: String?, parent: Int, kind: String, draw: (String) -> android.graphics.Bitmap, placed: (Quad) -> Unit): Quad? {
            if (text == null) { q?.destroy(); return null }
            val quad = q ?: Quad(kit, parent, scene)
            quad.later("$kind|$text", { draw(text) }, placed)
            return quad
        }

        fun advance(now: Long): Boolean {
            var moving = camGlide.running(now)
            val cameraY = camGlide.value(now)
            kit.setTransform(cam, m.identity().translate(0f, cameraY, 0f))
            if (wall != null && kind == World.LIBRARY) kit.setTransform(wall, m.identity().translate(LibraryFurniture.WALL_X,
                LibraryFurniture.wallY(cameraY), LibraryFurniture.WALL_Z))
            for (r in rows.values) if (r.advance(now)) moving = true
            return moving
        }

        fun show(on: Boolean, force: Boolean = false) {
            if (on == shown && !force) return
            shown = on
            wall?.let { if (on) scene.addEntity(it) else scene.removeEntity(it) }
            rows.values.forEach { it.show(on) }
            tiles?.forEach { it.show(on) }
            heading?.show(on)
            empty?.show(on)
            screen.invalidate()
        }

        fun destroy() {
            rows.values.forEach { it.destroy() }
            rows.clear()
            tiles?.forEach { it.destroy() }
            heading?.destroy()
            empty?.destroy()
            wall?.let { kit.destroyNode(it, scene) }
            kit.destroyNode(cam, null)
            kit.destroyNode(root, null)
        }
    }

    // ---------- a game ----------

    /** A game in the room: its kit object once built (the queue builds it), where it stands and its look. */
    inner class Obj3d(
        val world: World3d,
        private val parent: Int,
        val item: StoreItem,
        val px: Float,
        var tap: TapTarget,
        val focusRow: Boolean,
        private val format: KitFormat,
    ) {
        var inViewport = true
        var obj: KitObject3d? = null
            private set
        var look = ObjLook()
            private set
        var dead = false
            private set

        /** A game page took it: hidden until the page lets it go. */
        var hidden = false
            private set
        private var x = 0f
        private var line = 0f
        private var z = 0f

        init {
            queue.addLast(this)
        }

        fun build(now: Long) {
            val o = KitObject3d.make(screen, item.id, item.parts.full, format, px, loader.tonesOf(item))
            obj = o
            tm.setParent(tm.getInstance(o.root), tm.getInstance(parent))
            if (!world.shown || hidden) o.moveTo(parking)
            o.placeAt(x, line, z)
            o.rig.reduced = !mode.motion
            loader.attach(o, item, 0)
            o.set(look, now, instant = true)
        }

        fun place(x: Float, line: Float, z: Float) {
            if (x == this.x && line == this.line && z == this.z && obj != null) return
            this.x = x; this.line = line; this.z = z
            obj?.placeAt(x, line, z)
        }

        fun look(l: ObjLook, now: Long, mode: MotionMode, instant: Boolean = false) {
            if (l == look && !instant) return
            look = l
            obj?.let {
                it.rig.reduced = !mode.motion
                it.set(l, now, instant = instant || !mode.motion)
            }
        }

        fun show(on: Boolean) {
            obj?.moveTo(if (on && !hidden) scene else parking)
        }

        fun hide(on: Boolean) {
            if (hidden == on) return
            hidden = on
            obj?.moveTo(if (!on && world.shown) scene else parking)
            screen.invalidate()
        }

        fun destroy() {
            dead = true
            obj?.let(::retire)
            obj = null
        }
    }

    // ---------- a shelf ----------

    inner class Row3d(private val world: World3d, cam: Int, first: PlacedRow) {
        val key = first.key
        private val line0 = first.line
        private val node = kit.node(cam)
        private val track = kit.node(node)
        val glide = Glide(first.off)
        private val lineGlide = Glide(0f)
        private val plank: Int
        private val lamp: Int
        private val depth = first.depth
        private var back = 0
        private var title: Quad? = null
        private var caption: Quad? = null
        val objs = LinkedHashMap<String, Obj3d>()
        private val labels = HashMap<String, Quad>()
        private val posters = HashMap<String, Poster>()
        private val keychains = HashMap<String, Charm>()
        private val ends = HashMap<String, End>()
        private val tags = HashMap<String, Tag>()
        private var dead = false
        private var p = first
        private val m = Mat4()

        /** A Library pile's game out waits for the one going back (Milou r). */
        private val swap = PileSwap()
        private var lastMode = MotionMode.FULL

        init {
            val at = Mat4().translate(PLANK_X + PLANK_W / 2, -line0, 0f)
            plank = when (world.kind) {
                World.DOWNLOADS -> kit.conveyor(node, line0)
                World.LIBRARY -> kit.oakShelf(node, at, PLANK_W, depth, LIP)
                else -> kit.plank(node, at, PLANK_W, depth, LIP)
            }
            scene.addEntity(plank)
            val shop = world.kind == World.STORE
            lamp = if (shop && first.title != null) kit.shelfLamp(node, line0, StoreDisplay.lamp(key)) else 0
            if (lamp != 0) scene.addEntity(lamp)
            if (first.back > 0f && world.kind != World.LIBRARY) {
                back = kit.back(node, Mat4().translate(BACK_X, -(line0 - first.back), -depth / 2), BACK_W, first.back, shop)
                scene.addEntity(back)
            }
        }

        fun update(r: PlacedRow, now: Long, mode: MotionMode) {
            p = r
            StageGlides.retarget(lineGlide, r.line - line0, now, ROW_MS, 0f, mode)
            StageGlides.retarget(glide, r.off, now, StageGlides.trackMs(r.fast), StageGlides.trackLag(r.focusW), mode)
            title = if (r.title == null) { title?.destroy(); null } else (title ?: Quad(kit, node, scene)).also {
                it.later("rt|${r.title}|${r.count}|${r.active}", { UiPrints.rowTitle(r.title, r.count, r.active, scale) }) { q ->
                    q.place(PX - UiPrints.PAD, line0 + r.titleY - UiPrints.PAD)
                }
            }
            val wanted = r.objects.associateBy { it.buildKey }
            val gone = objs.keys.filter { it !in wanted }
            for (k in gone) { objs.remove(k)?.destroy(); labels.remove(k)?.destroy() }
            lastMode = mode
            val looks = swap.looks(r, now, mode.motion) { o, rest -> objs[o.buildKey]?.look(rest, now, mode, instant = true) }
            r.objects.forEachIndexed { i, o ->
                val x = r.x0 + o.x - r.off
                val y = r.line - world.cameraTargetY
                val visible = x < W && x + o.w > 0 && y > 0 && y - o.h < H
                val ob = objs.getOrPut(o.buildKey) {
                    if (world.kind == World.STORE && visible) loader.prefetch(o.obj.item, o.px)
                    Obj3d(world, track, o.obj.item, o.px, o.tap, r.active, o.obj.format)
                }
                ob.inViewport = visible
                ob.tap = o.tap
                ob.place(o.x, line0, o.z)
                ob.look(looks[i], now, mode)
                val l = o.label
                if (l != null) {
                    val focused = o.look.state == ObjState.FOCUS
                    val q = labels.getOrPut(o.buildKey) { Quad(kit, track, scene) }
                    val labelX = o.labelX
                    q.later("lab|${l.title}|${l.sub.joinToString("|")}|${l.width}|${l.titleLines}|$focused", { UiPrints.label(l, focused, scale) }) {
                        it.place(labelX - UiPrints.PAD, line0 + LIP + 7f - UiPrints.PAD)
                    }
                    q.show(world.shown && !r.labelsCut)
                }
            }
            // Unlit, the wall's posters and the keychains take the shelf's light by hand: the shelf in focus is the lit one.
            val wantedPosters = r.posters.associateBy { it.key }
            posters.keys.filter { it !in wantedPosters }.forEach { posters.remove(it)?.quad?.destroy() }
            for (wp in r.posters) {
                val poster = posters.getOrPut(wp.key) { Poster(Quad(kit, node, scene)) }
                if (poster.of != wp) {
                    poster.of = wp
                    hang(poster, wp)
                }
                poster.quad.dim(if (r.active) POSTER_LIT else POSTER_DIM)
                poster.quad.show(world.shown)
            }
            val wantedKeys = r.keychains.associateBy { it.key }
            keychains.keys.filter { it !in wantedKeys }.forEach { keychains.remove(it)?.quad?.destroy() }
            for (k in r.keychains) {
                val charm = keychains.getOrPut(k.key) { Charm(k, Quad(kit, node, scene)) }
                charm.quad.later("key|${k.kind}|${k.variant}|${k.drop}", { WallArt.keychain(k.kind, k.variant, k.drop, scale) }) {
                    it.place(k.x - it.w / 2, line0 + WallDecor.KEY_TOP, depth / 2 + FRONT_Z)
                }
                charm.quad.dim(if (r.active) KEY_LIT else KEY_DIM)
                charm.quad.show(world.shown)
            }
            bookends(r, now, mode)
            val cap = r.caption
            caption = if (cap == null) { caption?.destroy(); null } else (caption ?: Quad(kit, track, scene)).also {
                it.later("cap|${cap.title}|${cap.sub}", { UiPrints.caption(cap, scale) }) { q ->
                    val x = captionLeft(cap, q.w - 2 * UiPrints.PAD)
                    q.place(x - UiPrints.PAD, line0 + LIP + 7f - UiPrints.PAD)
                }
            }
        }

        private fun captionLeft(cap: Caption, width: Float): Float {
            val left = if (cap.right) cap.x - width else cap.x
            return if (world.kind == World.LIBRARY) LibraryShelf.captionLeft(p.x0 + left, width) - p.x0 else left
        }

        fun advance(now: Long): Boolean {
            swap.due(now)?.let { d -> d.objects.forEach { o -> objs[o.buildKey]?.look(o.look, now, lastMode) } }
            kit.setTransform(node, m.identity().translate(0f, -lineGlide.value(now), 0f))
            val off = glide.value(now)
            kit.setTransform(track, m.identity().translate(p.x0 - off, 0f, 0f))
            val fading = fadeKeychains(now, off)
            var sliding = false
            for (e in ends.values) {
                kit.setTransform(e.entity, m.identity().translate(e.at.x + e.glide.value(now), -line0, 0f))
                sliding = sliding or e.glide.running(now)
            }
            for (t in tags.values) {
                if (t.quad.w > 0f) t.quad.place(t.at.x + t.glide.value(now) - UiPrints.PAD, line0 + TAG_Y - UiPrints.PAD, depth / 2 + FRONT_Z)
                sliding = sliding or t.glide.running(now)
            }
            return glide.running(now) || lineGlide.running(now) || fading || sliding || swap.waiting
        }

        /**
         * The Library's bookends and tags ([PlacedRow.ends], [PlacedRow.tags]): built once, moving over with the games
         * when one comes out (as the games beside them do); a tag lit with its plank.
         */
        private fun bookends(r: PlacedRow, now: Long, mode: MotionMode) {
            val wantedEnds = r.ends.associateBy { it.key }
            ends.keys.filter { k -> wantedEnds[k].let { it == null || it.h != ends.getValue(k).at.h || it.tone != ends.getValue(k).at.tone } }
                .forEach { k -> ends.remove(k)?.let { kit.destroyNode(it.entity, scene) } }
            for (pe in r.ends) {
                val e = ends.getOrPut(pe.key) {
                    End(kit.bookend(track, Mat4().translate(pe.x + pe.shift, -line0, 0f), pe.h, pe.tone), Glide(pe.shift), pe)
                        .also { if (world.shown) scene.addEntity(it.entity) }
                }
                e.at = pe
                StageGlides.retarget(e.glide, pe.shift, now, SLIDE_MS, 0f, mode, Ease.POSE)
            }
            val wantedTags = r.tags.associateBy { it.key }
            tags.keys.filter { it !in wantedTags }.forEach { tags.remove(it)?.quad?.destroy() }
            for (pt in r.tags) {
                val t = tags.getOrPut(pt.key) { Tag(Quad(kit, track, scene), Glide(pt.shift), pt) }
                t.at = pt
                StageGlides.retarget(t.glide, pt.shift, now, SLIDE_MS, 0f, mode, Ease.POSE)
                t.quad.later("tag|${pt.text}|${pt.tone}|${pt.tilt}", { UiPrints.tag(pt.text, pt.tone, pt.tilt, scale) }) {
                    it.place(t.at.x + t.glide.value(System.nanoTime()) - UiPrints.PAD, line0 + TAG_Y - UiPrints.PAD, depth / 2 + FRONT_Z)
                }
                t.quad.dim(if (r.active) KEY_LIT else KEY_DIM)
                t.quad.show(world.shown)
            }
        }

        /**
         * The keychains under the focused game's caption fade out of its way, and back once it has gone by
         * ([KEY_FADE_MS]); true while one is fading.
         */
        private fun fadeKeychains(now: Long, off: Float): Boolean {
            if (keychains.isEmpty()) return false
            val dt = if (fadedAt == 0L) 0L else (now - fadedAt).coerceIn(0L, 100_000_000L)
            fadedAt = now
            val cap = p.caption
            val q = caption
            var capL = 0f
            var capR = -1f
            if (cap != null) {
                val w = q?.w?.takeIf { it > 0f }?.let { it - 2 * UiPrints.PAD } ?: WallDecor.captionWidth(cap.title, cap.sub)
                val x = p.x0 - off + captionLeft(cap, w)
                capL = x
                capR = x + w
            }
            val step = if (mode.fades) dt / (KEY_FADE_MS * 1_000_000f) else 1f
            var moving = false
            for (c in keychains.values) {
                val want = if (cap == null || WallDecor.clear(c.k, capL, capR)) 1f else 0f
                if (c.alpha != want) {
                    c.alpha = if (c.alpha < want) minOf(want, c.alpha + step) else maxOf(want, c.alpha - step)
                    c.quad.opacity(c.alpha)
                    if (c.alpha != want) moving = true
                }
            }
            if (!moving) fadedAt = 0L
            return moving
        }

        private var fadedAt = 0L

        /** Draws [wp] on [poster]: the first of its games' posters the media index has, else the first's box art. */
        private fun hang(poster: Poster, wp: WallPoster) {
            val game = wp.games.firstOrNull() ?: return
            scope.launch {
                var url: String? = null
                for (g in wp.games) {
                    url = try { posterSource.poster(g) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                    if (url != null) break
                }
                if (dead || poster.of != wp) return@launch
                val shape = "${wp.w}|${wp.h}|${wp.tilt}|${wp.variant}"
                var key = if (url != null) "wall|$url|$shape" else "wall|box:${game.id}|$shape"
                if (!poster.quad.has(key)) {
                    val img = url?.let { loader.image(it, POSTER_PX) }
                    if (img == null) key = "wall|box:${game.id}|$shape"
                    val art = if (img == null && !poster.quad.has(key)) loader.art(game).await() else null
                    if (img != null || art != null) {
                        // A poster or flyer is printed on paper of its own shape (a box art poster keeps the planned one).
                        val (pw, ph) = if (img != null) WallDecor.paper(wp.w, wp.h, img.width.toFloat() / img.height) else wp.w to wp.h
                        val bmp = withContext(Dispatchers.Default) {
                            WallArt.poster(img, art, game.parts.full, loader.tonesOf(game), pw, ph, wp.tilt, wp.variant, scale)
                        }
                        if (dead || poster.of != wp || poster.quad.has(key)) bmp.recycle()
                        else poster.quad.print(key, scale) { bmp }
                    }
                }
                if (dead || poster.of != wp || !poster.quad.has(key)) return@launch
                poster.quad.print(key, scale) { error("pooled") }
                val q = poster.quad
                // Its top where it was planned (a taller sheet goes on down behind the games), on the screen.
                val x = min(wp.cx - q.w / 2, W - WallDecor.EDGE - q.w + WallArt.MARGIN)
                q.place(x, line0 + wp.top - WallArt.MARGIN, -depth / 2 + FRONT_Z)
                screen.invalidate()
            }
        }

        fun show(on: Boolean) {
            if (on) { scene.addEntity(plank); if (back != 0) scene.addEntity(back) }
            else { scene.removeEntity(plank); if (back != 0) scene.removeEntity(back) }
            if (lamp != 0) {
                if (on) scene.addEntity(lamp) else scene.removeEntity(lamp)
            }
            title?.show(on)
            caption?.show(on)
            labels.values.forEach { it.show(on && !p.labelsCut) }
            posters.values.forEach { it.quad.show(on) }
            keychains.values.forEach { it.quad.show(on) }
            ends.values.forEach { if (on) scene.addEntity(it.entity) else scene.removeEntity(it.entity) }
            tags.values.forEach { it.quad.show(on) }
            objs.values.forEach { it.show(on) }
        }

        fun destroy() {
            objs.values.forEach { it.destroy() }
            objs.clear()
            labels.values.forEach { it.destroy() }
            labels.clear()
            dead = true
            posters.values.forEach { it.quad.destroy() }
            posters.clear()
            keychains.values.forEach { it.quad.destroy() }
            keychains.clear()
            ends.values.forEach { kit.destroyNode(it.entity, scene) }
            ends.clear()
            tags.values.forEach { it.quad.destroy() }
            tags.clear()
            title?.destroy()
            caption?.destroy()
            kit.destroyNode(plank, scene)
            if (lamp != 0) {
                engine.lightManager.destroy(lamp)
                kit.destroyNode(lamp, scene)
            }
            if (back != 0) kit.destroyNode(back, scene)
            kit.destroyNode(track, null)
            kit.destroyNode(node, null)
        }
    }

    /** A poster on a shelf's wall: its quad and the poster it shows (or is drawing). */
    private class Poster(val quad: Quad) {
        var of: WallPoster? = null
    }

    /** A bookend on a Library plank: its entity, how far it has moved over, and where the plan has it. */
    private class End(val entity: Int, val glide: Glide, var at: PlacedEnd)

    /** A tag on a Library plank's lip: its quad, how far it has moved over, and where the plan has it. */
    private class Tag(val quad: Quad, val glide: Glide, var at: PlacedTag)

    /** A keychain on a plank: its quad and how far it shows (it fades out of the caption's way). */
    private class Charm(val k: Keychain, val quad: Quad) {
        var alpha = 1f
    }

    // ---------- Search's console cubbies ----------

    inner class Tile3d(private val world: World3d, cam: Int, first: PlacedTile) {
        val consoleId = first.tile.consoleId
        val node = kit.node(cam, Mat4().translate(first.x, -first.y, 0f))
        private val panel = Quad(kit, node, scene).apply {
            print("tile|${first.tile.name}|${first.tile.count}", scale) { UiPrints.tile(first.tile, TILE_W, TILE_H, scale) }
            place(-UiPrints.PAD, -UiPrints.PAD)
        }
        private val ring = FocusRing(kit, node, scene, 0f, 0f, TILE_W, TILE_H, 0.5f)
        private val ledge = kit.plank(node, Mat4().translate(12f + (TILE_W - 24f) / 2, -(TILE_H - 8f), 13f), TILE_W - 24f, 26f, 6f)
        val objs = first.objects.map { o ->
            Obj3d(world, node, o.obj.item, o.px, TapTarget.Console(first.tile.consoleId), first.focused, o.obj.format).also { it.place(o.x, TILE_H - 8f, o.z) }
        }
        private var focused = first.focused

        init {
            scene.addEntity(ledge)
        }

        fun update(t: PlacedTile, now: Long, mode: MotionMode) {
            focused = t.focused
            ring.show(world.shown && t.focused)
            t.objects.forEachIndexed { k, o -> objs.getOrNull(k)?.look(o.look, now, mode) }
        }

        fun show(on: Boolean) {
            panel.show(on)
            ring.show(on && focused)
            if (on) scene.addEntity(ledge) else scene.removeEntity(ledge)
            objs.forEach { it.show(on) }
        }

        fun destroy() {
            objs.forEach { it.destroy() }
            panel.destroy()
            ring.destroy()
            kit.destroyNode(ledge, scene)
            kit.destroyNode(node, null)
        }
    }

    companion object {
        /** Worlds kept built (the one in view, the one leaving, the last one or two). */
        const val KEEP = 3

        /** How long the build queue may run in one main-loop turn. */
        const val BUILD_BUDGET_NS = 6_000_000L

        /** dir-d.css `.d-back`: from 24 dp left of the screen to 24 dp beyond it. */
        const val BACK_X = -24f
        const val BACK_W = W + 48f

        /** dir-d.js `plank: [-20, W + 40]`. */
        const val PLANK_X = -20f
        const val PLANK_W = W + 40f

        /**
         * A poster is just in front of the back wall (its face at -depth / 2), a keychain or a tag just in front of the
         * plank's lip (at depth / 2).
         */
        const val FRONT_Z = 0.6f

        /** A tag's top under the plank's top, on its lip. */
        const val TAG_Y = 1.5f

        /** How long bookends and tags take to move over for a game coming out (as the games beside them do: Timing.TURN). */
        const val SLIDE_MS = 420L

        /** Their brightness on the shelf in focus and on the others (the room's light is on the one in focus). */
        const val POSTER_LIT = 0.62f
        const val POSTER_DIM = 0.4f
        const val KEY_LIT = 0.8f
        const val KEY_DIM = 0.52f

        /** How long a keychain takes to fade out of the caption's way, or back. */
        const val KEY_FADE_MS = 160f

        /** A poster's picture is loaded at most this long (px). */
        const val POSTER_PX = 560

        /** dir-d.css `.d-mo .d-row`: shelves gliding up when one above them goes. */
        const val ROW_MS = 320L
    }
}
