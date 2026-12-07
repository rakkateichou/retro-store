package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.input.HandUp
import com.santiifm.milou.store.input.PageFinger
import com.santiifm.milou.store.input.RightStick
import com.santiifm.milou.store.stage3d.Orient
import android.os.Handler
import android.os.Looper
import com.google.android.filament.Camera
import com.google.android.filament.EntityManager
import com.google.android.filament.View
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ScreenShape
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.ObjMark
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SceneObject
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.stage3d.Animated
import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.Ease
import com.santiifm.milou.store.stage3d.KitObject3d
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.P2
import com.santiifm.milou.store.stage3d.RigPose
import com.santiifm.milou.store.stage3d.ScreenRenderer
import com.santiifm.milou.store.stage3d.StageSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * A game's page on the 3D stage (dir-d.js `pageOpen` / `pageClose`): the game leaves its shelf for the page, where it
 * opens (a case's lid swings and its medium lifts; a cartridge lifts and turns), over a backdrop (a screenshot from the
 * media index, or the box art tinted, under the page's scrims) while the room steps back; B takes it home the same
 * way, from wherever it is.
 *
 * The page has its own camera (dir-d.css `.d-pstage`: 30 dp right of and 70 dp above where the game stands), so it is
 * a layer of its own over the room ([ScreenRenderer.addOverlay]) while a page is open. The game there is a copy built
 * at the page's size with the page's prints, laid exactly over the shelf object at the start ([PageLayout.fit]: the
 * two cameras' difference is an exact shear), which then flies to the page; the shelf object hides meanwhile and shows
 * again when the copy lands. Reduced motion: no flight, the case opens at once (`Timing.ZERO`), the backdrop still
 * fades; screenshot mode: the final state at once.
 */
class PageStage3d(
    private val screen: ScreenRenderer,
    private val room: Room3d,
    private val loader: PrintLoader,
    private val shots: ShotSource,
    private val scope: CoroutineScope,
    private val scale: Float,
    /** Millimetres per dp on this screen: where a game handed up from the bottom screen comes in ([HandUp]). */
    private val mmPerDp: Float = HandUp.mmPerDp(160f * scale, scale),
) : Animated {
    private val core = screen.core
    private val engine = core.engine
    private val tm = engine.transformManager
    private val kit = room.kit
    val scene = engine.createScene()
    private val view = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val set = StageSet(screen, scene).light()
    private val handler = Handler(Looper.getMainLooper())

    var mode = MotionMode.FULL

    private val backdrop = Quad(kit, room.front, room.scene, priority = 7, depthCulling = false)
    private val bgFade = Fade(0f)
    private val back = Fade(0f)
    private var open: Open? = null
    private val parked = mutableMapOf<Int, Open>()
    private var departing: Open? = null
    private var overlaid = false
    private var destroyed = false
    private val pose = RigPose()

    /** One open page: the copy, the node it flies on, where it stands, its camera. */
    private inner class Open(val depth: Int, val item: StoreItem, val obj: KitObject3d, val fly: Int, val place: P2, var stage: CssStage) {
        val id: String get() = item.id
        val flight = PageFlight()
        var source: Room3d.Obj3d? = null
        var lane = 0
        var closing = false
        var finishAt = Long.MAX_VALUE
        var coverAt = Long.MAX_VALUE
        var finishing = false
        /** The look the page set last. */
        var look: ObjLook? = null
        /** On the way home: the copy's pose once it has landed, to lay it over the shelf object each frame. */
        var landPose: Mat4? = null
        val placeM = PageLayout.placeMatrix(place)
        val placeInv = placeM.inverted() ?: Mat4()
    }

    /** Stops the right stick and the finger telling the page of their moves (at [destroy]). */
    private var unlisten: () -> Unit = {}
    private var unfinger: () -> Unit = {}

    init {
        view.scene = scene
        view.camera = camera
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = true; sampleCount = 4 }
        view.antiAliasing = View.AntiAliasing.NONE
        view.colorGrading = core.filmic
        view.setShadowingEnabled(true)
        screen.add(this)
        room.stepBack = { now -> back.value(now) }
        unlisten = RightStick.listen { if (open?.closing == false) wake() }
        unfinger = PageFinger.attach(object : PageFinger.Target {
            override fun down(x: Float, y: Float, timeMs: Long) {
                if (open?.closing == false) turn.down(x, y, timeMs)
            }
            override fun move(x: Float, y: Float, timeMs: Long) {
                if (open?.closing == false && turn.move(x, y, timeMs)) wake()
            }
            override fun up(timeMs: Long?) {
                if (open?.closing != false) return
                turn.up(timeMs, mode.motion)
                wake()
            }
        })
    }

    /**
     * The scene's page: [page] open over the room, or none. Called with every scene, never inside a frame; a scene
     * that changes nothing of the page draws nothing.
     */
    fun update(page: SceneObject?, depth: Int, trail: List<SceneObject>, now: Long) {
        if (destroyed) return
        val o = open
        when {
            page == null -> if (o != null && !o.closing) { clearTrail(); close(o, now) } else return
            o == null || o.depth != depth || !page.matches(o) -> navigate(page, depth, trail, now)
            o.closing -> reopen(o, page, now)
            else -> {
                val look = openLook(page)
                if (look == o.look) return
                o.look = look
                o.obj.set(look, now, instant = !mode.motion)
            }
        }
        screen.invalidate()
        screen.requestFrame()
    }

    private fun openLook(page: SceneObject) =
        ObjLook(state = ObjState.OPEN, progress = page.progress, queued = page.mark == ObjMark.QUEUED, turnable = true)

    /** The open game's turn ([RightStick], a finger, its own; a case turns its medium). */
    private val turn = PageTurn()

    private fun wake() {
        screen.invalidate()
        screen.requestFrame()
    }

    /** The turn this frame: whether the game still turns. */
    private fun turnFrame(o: Open, now: Long): Boolean {
        val moving = turn.frame(now, RightStick.x, RightStick.y, mode.motion)
        o.obj.orient(turn.orient, now, instant = true)
        return moving
    }

    private fun SceneObject.matches(o: Open) = id == o.id && format == o.obj.format

    private fun navigate(page: SceneObject, depth: Int, trail: List<SceneObject>, now: Long) {
        val first = depth - trail.size
        val resume = parked.remove(depth)
        val current = open
        open = null
        if (current != null) {
            when {
                trail.getOrNull(current.depth - first)?.matches(current) == true -> parked[current.depth] = current
                depth < current.depth && mode.motion -> {
                    departing?.let(::release)
                    departing = current
                    current.finishing = false
                    current.obj.orient(Orient.IDENTITY, now, instant = false)
                    current.obj.set(ObjLook(state = ObjState.SHELF), now)
                    current.flight.set(Mat4().translate(50f, -460f, 26f).rotateZ(-8f), now, TRAIL_MS)
                }
                else -> release(current)
            }
        }
        for (slot in parked.keys.toList()) {
            if (trail.getOrNull(slot - first)?.matches(parked.getValue(slot)) != true) parked.remove(slot)?.let(::release)
        }
        trail.forEachIndexed { i, entry ->
            val slot = first + i
            val existing = parked[slot]
            val old = existing ?: make(entry, slot).also { parked[slot] = it }
            val lane = depth - slot
            if (old.lane != lane) {
                old.lane = lane
                old.closing = false
                old.finishing = false
                val instant = existing == null || !mode.motion
                old.obj.orient(Orient.IDENTITY, now, instant = instant)
                old.obj.set(ObjLook(state = ObjState.SHELF), now, instant = instant)
                old.flight.set(PageLayout.behind(old.place, lane), now, if (instant) 0 else TRAIL_MS)
                place(old, now)
            }
        }
        if (resume != null && page.matches(resume)) {
            open = resume
            resume.lane = 0
            resume.source = room.find(page.id)
            resume.source?.hide(true)
            activate(resume)
            reopen(resume, page, now)
            backdrop(resume)
        } else {
            resume?.let(::release)
            start(page, depth, now)
        }
    }

    private fun make(page: SceneObject, depth: Int): Open {
        val item = page.item
        val format = page.format
        val px = SceneLayout.pxFor(format, SizeMode.PAGE)
        val obj = KitObject3d.make(screen, item.id, item.parts.full, format, px, loader.tonesOf(item))
        obj.moveTo(scene)
        val place = PageLayout.place(ShelfPlanner.isCart(item.consoleId), obj.w, obj.h)
        val st = PageLayout.stage(screen.stage.widthDp, screen.stage.heightDp, place)
        val fly = kit.node(0)
        tm.setParent(tm.getInstance(obj.root), tm.getInstance(fly))
        // Its middle where the game stands.
        obj.placeAt(place.x - obj.w / 2, place.y + obj.h / 2 + 1f, 0f)
        obj.rig.reduced = PageMotion.rigReduced(mode)
        loader.attach(obj, item, 1)
        return Open(depth, item, obj, fly, place, st)
    }

    private fun activate(o: Open) {
        val st = PageLayout.stage(screen.stage.widthDp, screen.stage.heightDp, o.place)
        o.stage = st
        applyCamera(st)
        HandUp.target((o.place.x - st.widthDp / 2f) * mmPerDp, (st.heightDp - o.place.y) * mmPerDp)
    }

    private fun start(page: SceneObject, depth: Int, now: Long) {
        turn.open(now, spin = mode.motion)
        val o = make(page, depth)
        open = o
        activate(o)
        val item = o.item
        val obj = o.obj
        val place = o.place
        val st = o.stage
        val src = room.find(item.id)
        o.source = src
        val from = src?.obj
        val up = HandUp.take(item.id, android.os.SystemClock.uptimeMillis())
        if (mode.motion && up != null) {
            // Handed up from the bottom screen: it comes in from this screen's bottom edge, above where it left that
            // one, as large as it was there, and grows to its place.
            o.flight.snap(PageLayout.handUpStart(up.mmX, up.wMm, mmPerDp, obj.w, obj.h, place, st.widthDp, st.heightDp))
            o.flight.set(Mat4(), now, HAND_UP_MS, 0, Ease.CATCH)
        } else if (mode.motion && src != null && from != null && !src.hidden) {
            // The copy starts as the shelf object is now, laid over it.
            obj.set(src.look.copy(dim = false), now, instant = true)
            fit(o, from, poseOf(obj, src.look, now), now)?.let {
                o.flight.snap(it)
                o.flight.set(Mat4(), now, PageMotion.openMs(mode))
            }
        }
        src?.hide(true)
        o.look = openLook(page)
        obj.set(openLook(page), now, instant = !mode.motion)
        place(o, now)
        if (!overlaid) { screen.addOverlay(view); overlaid = true }
        bgFade.set(1f, now, PageMotion.backdropInMs(mode))
        if (PageMotion.stepBack(mode)) back.set(1f, now, StageTimes.SWING_MS, easing = Ease.SWING) else back.set(0f, now, 0)
        o.coverAt = now + PageMotion.coverMs(mode) * MS
        backdrop(o)
    }

    private fun reopen(o: Open, page: SceneObject, now: Long) {
        o.closing = false
        turn.open(now, spin = mode.motion)
        o.landPose = null
        o.finishAt = Long.MAX_VALUE
        o.finishing = false
        o.look = openLook(page)
        o.obj.set(openLook(page), now, instant = !mode.motion)
        o.flight.set(Mat4(), now, PageMotion.openMs(mode))
        bgFade.set(1f, now, PageMotion.backdropInMs(mode))
        if (PageMotion.stepBack(mode)) back.set(1f, now, StageTimes.SWING_MS, easing = Ease.SWING)
        o.coverAt = now + PageMotion.coverMs(mode) * MS
    }

    private fun close(o: Open, now: Long) {
        o.closing = true
        // The stick's turn goes back as the game flies home.
        if (!turn.orient.identity) o.obj.orient(Orient.IDENTITY, now, instant = !mode.motion)
        turn.close()
        room.cover(false)
        // Where it lands: the shelf object as it is now (it may have moved, or gone).
        val src = room.find(o.id)?.takeIf { it.obj != null }
        if (src !== o.source) { o.source?.hide(false); o.source = src; src?.hide(true) }
        val land = src?.look?.copy(dim = false) ?: ObjLook(state = ObjState.FOCUS)
        o.look = land
        o.obj.set(land, now, instant = !mode.motion)
        if (PageMotion.stepBack(mode)) back.set(0f, now, StageTimes.SWING_MS, easing = Ease.SWING) else back.set(0f, now, 0)
        bgFade.set(0f, now, PageMotion.backdropOutMs(mode), if (mode.fades) StageTimes.PAGE_BG_CLOSE_DELAY_MS else 0)
        val from = src?.obj
        val landPose = poseOf(o.obj, land, now)
        val target = if (mode.motion && src != null && from != null) fit(o, from, landPose, now) else null
        o.landPose = if (target != null) landPose else null
        if (target != null) {
            o.flight.set(target, now, PageMotion.closeMs(mode), StageTimes.PAGE_BACK_DELAY_MS, PageFlight.CLOSE)
            o.finishAt = now + PageMotion.finishMs(mode, landing = true) * MS
        } else {
            // Nothing to land on, or no motion: it stays and goes once the backdrop has faded.
            o.finishAt = now + (if (mode.motion) StageTimes.PAGE_LOST_MS else PageMotion.finishMs(mode, landing = false)) * MS
        }
    }

    /** The copy's pose (its body in its root's frame) once it has settled in [look]: a rig of its own size, at rest. */
    private fun poseOf(obj: KitObject3d, look: ObjLook, now: Long): Mat4 {
        val rig = CaseRig(obj.format, obj.px, obj.mz)
        rig.set(look, now, instant = true)
        rig.sample(now, pose)
        return PageLayout.poseMatrix(pose)
    }

    /** The flight's end that lays [o]'s copy, posed as [copyPose], over [from] as the room shows it now. */
    private fun fit(o: Open, from: KitObject3d, copyPose: Mat4, now: Long): Mat4? {
        from.rig.sample(now, pose)
        val shelf = room.worldOf(from.root) * PageLayout.poseMatrix(pose)
        return PageLayout.fit(screen.stage, o.stage, o.place, shelf, from.w / o.obj.w, copyPose)
    }

    /**
     * On the way home the landing spot is where the shelf object is in this frame, not where it was when B was
     * pressed: the room steps forward again ([Swing.BACK]) during the flight, and the shelf may still glide. A target
     * taken once at the start landed the copy where the stepped-back room had the shelf object, and the object then
     * showed a little off from where the copy had landed.
     */
    private fun land(o: Open, now: Long) {
        val pose = o.landPose ?: return
        val from = o.source?.obj ?: return
        fit(o, from, pose, now)?.let { o.flight.retarget(it) }
    }

    private fun place(o: Open, now: Long) = kit.setTransform(o.fly, o.placeM * o.flight.value(now) * o.placeInv)

    private fun clearTrail() {
        val old = parked.values.toList() + listOfNotNull(departing)
        parked.clear()
        departing = null
        old.forEach(::release)
    }

    private fun release(o: Open) {
        o.source?.let { src ->
            if (open?.source !== src && parked.values.none { it.source === src }) src.hide(false)
        }
        o.obj.destroy()
        kit.destroyNode(o.fly, null)
    }

    private fun finish(o: Open) {
        if (open !== o) return
        open = null
        release(o)
        room.cover(false)
        if (overlaid) { screen.removeOverlay(view); overlaid = false }
        screen.invalidate()
    }

    private fun applyCamera(st: CssStage) {
        val f = st.frustum()
        camera.setProjection(Camera.Projection.PERSPECTIVE, f[0], f[1], f[2], f[3], f[4], f[5])
        val e = st.eye(); val c = st.center(); val u = st.up()
        camera.lookAt(e.x.toDouble(), e.y.toDouble(), e.z.toDouble(), c.x.toDouble(), c.y.toDouble(), c.z.toDouble(),
            u.x.toDouble(), u.y.toDouble(), u.z.toDouble())
        camera.setExposure(16f, 1f / 125f, 100f)
    }

    /** The backdrop: the game's first screenshot, or its box art tinted; black until it is drawn. */
    private fun backdrop(o: Open) {
        val w = screen.stage.widthDp
        val h = screen.stage.heightDp
        val k = min(scale, BACKDROP_SCALE)
        val key = "bg|${o.id}|$w|$h"
        backdrop.plain(Unfilm.factor(0xFF000000.toInt()))
        backdrop.place(0f, 0f, -0.01f, w, h)
        if (backdrop.has(key)) { backdrop.print(key, k) { error("pooled") }; backdrop.place(0f, 0f, -0.01f, w, h); return }
        scope.launch {
            val url = try { shots.shots(o.item).firstOrNull() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
            val shot = url?.let { loader.image(it, SHOT_PX) }
            val art = if (shot == null) loader.art(o.item).await() else null
            val shape = shot?.let { ScreenShape.shot(o.item.consoleId, it.width, it.height) } ?: 0f
            val bmp = withContext(Dispatchers.Default) { UiPrints.backdrop(shot, art, loader.tonesOf(o.item), w, h, k, shape) }
            if (open !== o || backdrop.has(key)) { bmp.recycle(); return@launch }
            backdrop.print(key, k) { bmp }
            backdrop.place(0f, 0f, -0.01f, w, h)
            screen.invalidate()
        }
    }

    override fun advance(frameTimeNanos: Long): Boolean {
        val now = frameTimeNanos
        val a = bgFade.value(now)
        backdrop.opacity(a)
        var moving = bgFade.running(now) || back.running(now)
        val o = open ?: return moving
        val st = screen.stage
        if (st.widthDp != o.stage.widthDp || st.heightDp != o.stage.heightDp) {
            // The surface got its size after the page opened (a page restored with the activity).
            o.stage = PageLayout.stage(st.widthDp, st.heightDp, o.place)
            applyCamera(o.stage)
            backdrop.place(0f, 0f, -0.01f, st.widthDp, st.heightDp)
        }
        if (o.closing) land(o, now)
        place(o, now)
        if (o.flight.running(now)) moving = true
        for (old in parked.values) {
            place(old, now)
            if (old.flight.running(now)) moving = true
        }
        departing?.let { old ->
            place(old, now)
            if (old.flight.running(now)) moving = true else if (!old.finishing) {
                old.finishing = true
                handler.post { if (departing === old) { departing = null; release(old) } }
            }
        }
        if (!o.closing) {
            if (turnFrame(o, now)) moving = true
            if (now >= o.coverAt && a >= 1f) room.cover(true) else moving = true
        } else if (now >= o.finishAt) {
            // Not inside a frame: the copy leaves the screen's list of moving things.
            if (!o.finishing) { o.finishing = true; handler.post { if (o.closing && o.finishing) finish(o) } }
        } else moving = true
        return moving
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        unlisten()
        unfinger()
        handler.removeCallbacksAndMessages(null)
        clearTrail()
        open?.let { finish(it) }
        screen.remove(this)
        if (overlaid) screen.removeOverlay(view)
        room.stepBack = { 0f }
        backdrop.destroy()
        set.destroy()
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
    }

    private companion object {
        const val MS = 1_000_000L
        const val SHOT_PX = 1024
        /** A game handed up from the bottom screen: how long it flies in. */
        const val HAND_UP_MS = 560L
        const val TRAIL_MS = 420L
        /** The backdrop is a blurred or busy picture under scrims: 1.5 px per dp is plenty. */
        const val BACKDROP_SCALE = 1.5f
    }
}
