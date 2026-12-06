package com.santiifm.milou.store.stage3d.stage

import android.os.Handler
import android.os.Looper
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.SceneLayout.HERO_H
import com.santiifm.milou.store.stage.SceneLayout.HERO_P
import com.santiifm.milou.store.stage.SceneLayout.HERO_TOP
import com.santiifm.milou.store.stage.SceneLayout.HERO_W
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.TILE_H
import com.santiifm.milou.store.stage.SceneLayout.TILE_W
import com.santiifm.milou.store.stage.SceneLayout.W
import com.santiifm.milou.store.stage.StageScene
import com.santiifm.milou.store.stage3d.Animated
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
) : Animated {
    private val core = screen.core
    val kit = RoomKit(core)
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
    private var draining = false
    private val drain = object : Runnable {
        override fun run() {
            draining = false
            val t0 = System.nanoTime()
            val now = System.nanoTime()
            while (queue.isNotEmpty() && System.nanoTime() - t0 < BUILD_BUDGET_NS) {
                val o = queue.removeFirst()
                if (!o.dead && o.obj == null) o.build(now)
            }
            if (queue.isNotEmpty()) post()
            screen.invalidate()
        }
    }
    private var destroyed = false
    private val scratch = FloatArray(16)
    private val pose = RigPose()

    init {
        screen.add(this)
    }

    private fun post() {
        if (draining || destroyed) return
        draining = true
        handler.post(drain)
    }

    // ---------- scenes ----------

    /** Shows [s]: plans it, switches worlds when its world changed, applies what changed (nothing: nothing is drawn). */
    fun show(s: StageScene, now: Long = System.nanoTime()) {
        if (destroyed) return
        val cur = current
        if (cur != null && cur.key == s.worldKey) {
            if (!cur.apply(planner.plan(s, cur.glideNow(now)), now, instant = false)) return
        } else {
            val target = worlds.getOrPut(s.worldKey) { World3d(s.worldKey) }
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
        // Anything new waits for the build queue, the shelf in focus first.
        queue.sortBy { if (it.focusRow) 0 else 1 }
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
        w.hero?.cards?.values?.forEach { c ->
            boxes += PickBox(TapTarget.Hero(c.index), worldOf(c.node) * Mat4().translate(HERO_W / 2, -HERO_H / 2, 0f), V3(HERO_W / 2, HERO_H / 2, 0.5f))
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

    inner class World3d(val key: String) {
        val root = kit.node(0)
        private val cam = kit.node(root)
        private val camGlide = Glide(0f)
        val rows = LinkedHashMap<String, Row3d>()
        var hero: Hero3d? = null
        var tiles: List<Tile3d>? = null
        private var heading: Quad? = null
        private var empty: Quad? = null
        var shown = true
            private set
        private var planned: StagePlan? = null
        private val m = Mat4()

        fun glideNow(now: Long): GlideNow = object : GlideNow {
            override fun camera() = if (camGlide.running(now)) camGlide.value(now) else null
            override fun track(rowKey: String) = rows[rowKey]?.takeIf { it.glide.running(now) }?.glide?.value(now)
            override fun hero() = hero?.takeIf { it.glide.running(now) }?.glide?.value(now)
        }

        fun objects(): Sequence<Obj3d> =
            rows.values.asSequence().flatMap { it.objs.values.asSequence() } +
                (hero?.cards?.values?.asSequence()?.map { it.obj } ?: emptySequence()) +
                (tiles?.asSequence()?.flatMap { it.objs.asSequence() } ?: emptySequence())

        fun place(at: Mat4) = kit.setTransform(root, at)

        /** Builds and moves what [p] plans; false when it is the plan applied last (nothing changes, nothing to draw). */
        fun apply(p: StagePlan, now: Long, instant: Boolean): Boolean {
            if (p == planned && !instant) return false
            planned = p
            val mode = if (instant) MotionMode.STILL else mode
            StageGlides.retarget(camGlide, p.camY, now, StageGlides.cameraMs(p.fast), StageGlides.CAMERA_LAG, mode)
            val wanted = p.rows.associateBy { it.key }
            val gone = rows.keys.filter { it !in wanted }
            for (k in gone) rows.remove(k)?.destroy()
            for (r in p.rows) (rows[r.key] ?: Row3d(this, cam, r).also { rows[r.key] = it }).update(r, now, mode)
            val h = p.hero
            if (h == null) { hero?.destroy(); hero = null } else (hero ?: Hero3d(this, cam).also { hero = it }).update(h, now, mode)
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
            kit.setTransform(cam, m.identity().translate(0f, camGlide.value(now), 0f))
            for (r in rows.values) if (r.advance(now)) moving = true
            hero?.let { if (it.advance(now)) moving = true }
            return moving
        }

        fun show(on: Boolean, force: Boolean = false) {
            if (on == shown && !force) return
            shown = on
            rows.values.forEach { it.show(on) }
            hero?.show(on)
            tiles?.forEach { it.show(on) }
            heading?.show(on)
            empty?.show(on)
            screen.invalidate()
        }

        fun destroy() {
            rows.values.forEach { it.destroy() }
            rows.clear()
            hero?.destroy()
            tiles?.forEach { it.destroy() }
            heading?.destroy()
            empty?.destroy()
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
    ) {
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
            val o = KitObject3d.make(screen, item.id, item.parts.full, ObjectFormat.of(item.consoleId), px, loader.tonesOf(item))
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

        fun look(l: ObjLook, now: Long, mode: MotionMode) {
            if (l == look) return
            look = l
            obj?.let {
                it.rig.reduced = !mode.motion
                it.set(l, now, instant = !mode.motion)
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
            obj?.destroy()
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
        private var back = 0
        private var title: Quad? = null
        private var caption: Quad? = null
        val objs = LinkedHashMap<String, Obj3d>()
        private val labels = HashMap<String, Quad>()
        private var p = first
        private val m = Mat4()

        init {
            plank = kit.plank(node, Mat4().translate(PLANK_X + PLANK_W / 2, -line0, 0f), PLANK_W, ShelfPlanner.DEPTH, LIP)
            scene.addEntity(plank)
            if (first.back > 0f) {
                back = kit.back(node, Mat4().translate(BACK_X, -(line0 - first.back), -ShelfPlanner.DEPTH / 2), BACK_W, first.back)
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
            for (o in r.objects) {
                val ob = objs.getOrPut(o.buildKey) { Obj3d(world, track, o.obj.item, o.px, o.tap, r.active) }
                ob.tap = o.tap
                ob.place(o.x, line0, o.z)
                ob.look(o.look, now, mode)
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
            val cap = r.caption
            caption = if (cap == null) { caption?.destroy(); null } else (caption ?: Quad(kit, track, scene)).also {
                it.later("cap|${cap.title}|${cap.sub}", { UiPrints.caption(cap, scale) }) { q ->
                    val x = if (cap.right) cap.x - q.w + UiPrints.PAD else cap.x - UiPrints.PAD
                    q.place(x, line0 + LIP + 7f - UiPrints.PAD)
                }
            }
        }

        fun advance(now: Long): Boolean {
            kit.setTransform(node, m.identity().translate(0f, -lineGlide.value(now), 0f))
            kit.setTransform(track, m.identity().translate(p.x0 - glide.value(now), 0f, 0f))
            return glide.running(now) || lineGlide.running(now)
        }

        fun show(on: Boolean) {
            if (on) { scene.addEntity(plank); if (back != 0) scene.addEntity(back) }
            else { scene.removeEntity(plank); if (back != 0) scene.removeEntity(back) }
            title?.show(on)
            caption?.show(on)
            labels.values.forEach { it.show(on && !p.labelsCut) }
            objs.values.forEach { it.show(on) }
        }

        fun destroy() {
            objs.values.forEach { it.destroy() }
            objs.clear()
            labels.values.forEach { it.destroy() }
            labels.clear()
            title?.destroy()
            caption?.destroy()
            kit.destroyNode(plank, scene)
            if (back != 0) kit.destroyNode(back, scene)
            kit.destroyNode(track, null)
            kit.destroyNode(node, null)
        }
    }

    // ---------- the featured display ----------

    inner class Hero3d(private val world: World3d, cam: Int) {
        private val node = kit.node(cam)
        val glide = Glide(Float.NaN)
        val cards = HashMap<Int, Card3d>()
        private var count = 0
        private val m = Mat4()

        fun update(h: PlacedHero, now: Long, mode: MotionMode) {
            if (glide.target.isNaN()) glide.snap(h.pos.toFloat())
            else StageGlides.retarget(glide, h.pos.toFloat(), now, StageTimes.HERO_MS, 0f, mode)
            count = h.count
            val wanted = h.cards.associateBy { it.slot }
            val gone = cards.keys.filter { it !in wanted }
            for (s in gone) cards.remove(s)?.destroy()
            for (c in h.cards) {
                val card = cards[c.slot]?.takeIf { it.index == c.index } ?: run {
                    cards.remove(c.slot)?.destroy()
                    Card3d(world, node, c).also { cards[c.slot] = it }
                }
                card.update(c, count, now, mode)
            }
        }

        fun advance(now: Long): Boolean {
            kit.setTransform(node, m.identity().translate(-glide.value(now) * HERO_P, 0f, 0f))
            var moving = glide.running(now)
            for (c in cards.values) if (c.advance(now)) moving = true
            return moving
        }

        fun show(on: Boolean) = cards.values.forEach { it.show(on) }

        fun destroy() {
            cards.values.forEach { it.destroy() }
            cards.clear()
            kit.destroyNode(node, null)
        }
    }

    inner class Card3d(world: World3d, track: Int, first: PlacedHeroCard) {
        val index = first.index
        val node = kit.node(track, Mat4().translate(PX + first.slot * HERO_P, -HERO_TOP, 0f))
        private val poster = Quad(kit, node, scene).apply { place(-UiPrints.PAD, -UiPrints.PAD) }
        private val ring = FocusRing(kit, node, scene, 0f, 0f, HERO_W, HERO_H, 0.5f)
        private val ledge = kit.plank(node, Mat4().translate(26f + 82f, -(HERO_H - 26f), 12f), 164f, 24f, 10f)
        val obj = Obj3d(world, node, first.card.obj.item, first.px, TapTarget.Hero(first.index), true)
        private val dim = Glide(if (first.current) 0f else 1f)
        private var posterKey: String? = null
        private var dead = false
        private var shown = true

        init {
            scene.addEntity(ledge)
            obj.place(108f - first.w / 2, HERO_H - 26f, 21f - first.d / 2)
        }

        fun update(c: PlacedHeroCard, count: Int, now: Long, mode: MotionMode) {
            obj.look(c.look, now, mode)
            ring.show(shown && c.focused)
            val target = if (c.current) 0f else 1f
            if (mode.fades) { if (dim.target != target) dim.set(target, now, StageTimes.HERO_DIM_MS) } else dim.snap(target)
            poster(c, count)
        }

        private fun poster(c: PlacedHeroCard, count: Int) {
            val card = c.card
            val key = "hero|${card.obj.id}|$index|$count|${card.title}|${card.subtitle}|${card.meta}|${card.action}|${card.versions}"
            if (key == posterKey) return
            posterKey = key
            if (poster.has(key)) { poster.print(key, scale) { error("pooled") }; return }
            val item = card.obj.item
            scope.launch {
                val art = loader.art(item).await()
                val bmp = withContext(Dispatchers.Default) {
                    UiPrints.heroPoster(card, index, count, art, loader.tonesOf(item), HERO_W, HERO_H, scale)
                }
                if (dead || posterKey != key || poster.has(key)) { bmp.recycle(); if (!dead && posterKey == key) poster.print(key, scale) { error("pooled") }; return@launch }
                poster.print(key, scale) { bmp }
                screen.invalidate()
            }
        }

        fun advance(now: Long): Boolean {
            poster.dim(1f - 0.62f * dim.value(now))
            return dim.running(now)
        }

        fun show(on: Boolean) {
            shown = on
            poster.show(on)
            ring.show(on && obj.look.state == ObjState.FOCUS)
            if (on) scene.addEntity(ledge) else scene.removeEntity(ledge)
            obj.show(on)
        }

        fun destroy() {
            dead = true
            obj.destroy()
            poster.destroy()
            ring.destroy()
            kit.destroyNode(ledge, scene)
            kit.destroyNode(node, null)
        }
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
            Obj3d(world, node, o.obj.item, o.px, TapTarget.Console(first.tile.consoleId), first.focused).also { it.place(o.x, TILE_H - 8f, o.z) }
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

        /** dir-d.css `.d-mo .d-row`: shelves gliding up when one above them goes. */
        const val ROW_MS = 320L
    }
}
