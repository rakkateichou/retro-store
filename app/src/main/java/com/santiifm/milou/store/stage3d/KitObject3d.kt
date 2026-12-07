package com.santiifm.milou.store.stage3d

import com.google.android.filament.EntityManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.santiifm.milou.store.input.SendPath
import kotlin.math.max
import kotlin.math.min

/**
 * One game as its physical object on a screen (d-kit.js `Obj`): what every object of the kit shares, whatever it is
 * ([GameObject3d]: a case and its medium; [com.santiifm.milou.store.stage3d.kit.CartridgeObject3d]: a cartridge). Its
 * motion ([rig], d-kit.js `set()` / `target()`), its entities with their meshes and materials (made here, freed by
 * [destroy]), the contact shadow on the shelf, and the prints it shows ([attach]).
 *
 * Entities: root (where it stands) -> pose (d-kit.js target(): tx..rz) -> the object's own parts; root -> contact
 * shadow (stays on the shelf, spreads and fades as the pose lifts).
 *
 * CSS to world: y flips, so translateY, rotateX and rotateZ change sign; rotateY keeps it. Main thread only.
 */
abstract class KitObject3d(
    protected val screen: ScreenRenderer,
    val gameId: String,
    val title: String,
    val format: KitFormat,
    /** dp per mm. */
    val px: Float,
    val tones: Tones,
    /** The medium is built this many times larger (a page that zooms it gets sharp prints); the rig scales it back. */
    val mz: Float,
) : Animated, PrintTarget<PrintKey> {
    protected val core = screen.core
    protected val engine = core.engine
    private val em = EntityManager.get()
    protected val tm = engine.transformManager
    protected val rm = engine.renderableManager
    /** The scene its entities are in: its screen's, unless it was [moveTo]'d another. */
    protected var scene: Scene = screen.scene
        private set

    val rig = CaseRig(format, px, mz)
    val w = rig.w
    val h = rig.h
    val d = rig.d

    /** What it shows for its look, apart from the motion: tier 2, the fill, the tint, the veil, the rings. */
    protected val appearance = ObjAppearance()

    /**
     * Called once, when the object first needs more than its front (it opens, or turns round): the caller loads the
     * full set of prints ([ObjectPrints.keys] with full = true, and grey = [wantsGrey]).
     */
    var onNeedFull: (() -> Unit)? = null

    /** Whether what only an open or turned object shows is built (d-kit.js tier 2). */
    val full: Boolean get() = appearance.full

    /**
     * Called when the look starts downloading or queued: the caller loads the grey copies ([ObjectPrints.greyKeys]).
     * They are let go of when the download ends, and asked for again by the next one.
     */
    var onNeedGrey: (() -> Unit)? = null

    /** Whether the object wants its prints' grey copies (it downloads or is queued): [ObjectPrints.keys]' grey. */
    val wantsGrey: Boolean get() = appearance.grey

    /** Set by [destroy]: prints that arrive later are not shown (and not held). */
    var destroyed = false
        private set

    private val entities = ArrayList<Int>()
    private val materials = ArrayList<MaterialInstance>()
    private val meshes = ArrayList<GpuMesh>()
    private val sharedKeys = ArrayList<String>()
    private val rebuilt = HashMap<Int, Built>()

    /** A rebuilt part's mesh: its own, or one it shares ([key]). */
    private class Built(val mesh: GpuMesh, val key: String?)

    /** Every object of this kind, format and size has the same shapes: they share them ([shared]). */
    private val shapeKey = "${javaClass.name}:${format.key}:$px:$mz"
    private val holds = PrintHolds(core.prints)

    // What is drawn now (layer masks), so a frame only touches what changed.
    private val visible = HashMap<Int, Boolean>()

    /** A scratch matrix for the frame's transforms. */
    protected val m = Mat4()

    protected fun mi(x: MaterialInstance) = x.also { materials += it }
    protected fun upload(x: MeshData) = GpuMesh.upload(engine, x).also { meshes += it }

    /**
     * The mesh of [part], which every object of this shape shares ([Store3dCore.meshes]): [make] builds it the first
     * time. Only for parts that depend on nothing but the format and size.
     */
    protected fun shared(part: String, make: () -> MeshData): GpuMesh = takeShared(part, make).also { sharedKeys += "$shapeKey:$part" }

    private fun takeShared(part: String, make: () -> MeshData): GpuMesh =
        core.meshes.take("$shapeKey:$part") { GpuMesh.upload(engine, make()) }

    private fun drop(b: Built) {
        if (b.key != null) core.meshes.release(b.key) else b.mesh.destroy(engine)
    }

    protected fun node(parent: Int?, at: Mat4 = Mat4()): Int {
        val e = em.create()
        entities += e
        if (parent == null) tm.create(e) else tm.create(e, tm.getInstance(parent), at.m)
        return e
    }

    /** Makes [e] show [mesh] with [mats] and puts it in the scene. */
    protected fun show(e: Int, mesh: GpuMesh, mats: Map<Int, MaterialInstance>, blended: Boolean = false, shadows: Boolean = !blended) {
        mesh.renderable(engine, e, mats, blended, shadows)
        scene.addEntity(e)
    }

    /**
     * Replaces [e]'s renderable with [mesh] (none when it is empty): a part rebuilt as it changes (a print split at
     * the download fill). It comes back drawn.
     */
    protected fun rebuild(e: Int, mesh: MeshData, mats: Map<Int, MaterialInstance>, blended: Boolean = false, shadows: Boolean = !blended) =
        rebuild(e, null, { mesh }, mats, blended, shadows)

    /** [rebuild] to a mesh [make] gives; with [part], one every object of this shape shares ([shared]). */
    protected fun rebuild(e: Int, part: String?, make: () -> MeshData, mats: Map<Int, MaterialInstance>, blended: Boolean = false, shadows: Boolean = !blended) {
        scene.removeEntity(e)
        if (rm.hasComponent(e)) rm.destroy(e)
        rebuilt.remove(e)?.let(::drop)
        visible.remove(e)
        val built = if (part != null) Built(takeShared(part, make), "$shapeKey:$part") else {
            val mesh = make()
            if (mesh.vertexCount == 0) return
            Built(GpuMesh.upload(engine, mesh), null)
        }
        rebuilt[e] = built
        show(e, built.mesh, mats, blended, shadows)
    }

    protected fun setVisible(e: Int, on: Boolean) {
        if (e == 0 || !rm.hasComponent(e) || visible[e] == on) return
        visible[e] = on
        rm.setLayerMask(rm.getInstance(e), 0xFF, if (on) 0xFF else 0)
    }

    // ---- where it stands, and its contact shadow ----

    val root = node(null)
    protected val pose = node(root)
    private val shadow = node(root)
    private val shadowMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, core.contactShadow, floatArrayOf(0f, 0f, 0f, 0.9f)))
    private val shadowDepth = d + max(18f, min(w, h) * 0.5f)

    init {
        // d-kit.js `build()`: 1.34 x the object's width, its depth plus room to spread, lying on the shelf under it.
        val sw = w * 1.34f
        val sd = shadowDepth
        show(shadow, upload(MeshData().apply {
            quad(0, V3(-sw / 2, sd / 2, 0f), V3(sw / 2, sd / 2, 0f), V3(sw / 2, -sd / 2, 0f), V3(-sw / 2, -sd / 2, 0f))
        }), mapOf(0 to shadowMi), blended = true)
    }

    /** Puts the object on its screen's frame clock: the last line of a subclass's init. */
    protected fun register() = screen.add(this)

    /** Where the object stands: its bottom left at stage ([x], [line]) dp (CSS, y down), [z] dp toward the viewer. */
    fun placeAt(x: Float, line: Float, z: Float) {
        // A hair above the plank, so no face of the object crosses the plank's top (dir-d.js `top = -h - 1`).
        tm.setTransform(tm.getInstance(root), Mat4().translate(x + w / 2, -(line - 1f - h / 2), z).m)
        screen.invalidate()
    }

    /**
     * A finger's turn of the inspected object, on top of its pose: a case turns its medium, a cartridge itself
     * ([orientAt]). It comes back to none with motion when the inspection ends.
     */
    private val orientTween = OrientTween()

    /** The object takes the turn [o] ([instant]: a finger turns it; else with motion, as when it goes back to none). */
    fun orient(o: Orient, nowNanos: Long = System.nanoTime(), instant: Boolean = false) {
        if (destroyed || o == orientTween.target) return
        orientTween.set(o, nowNanos, if (instant || rig.reduced) 0L else ORIENT_MS)
        screen.invalidate()
        screen.requestFrame()
    }

    /** The finger's turn at [nowNanos]. */
    protected fun orientAt(nowNanos: Long): Orient = orientTween.value(nowNanos)

    /** Whether the finger's turn still moves (going back to none). */
    protected fun orienting(nowNanos: Long): Boolean = orientTween.running(nowNanos)

    /**
     * The frame's pose (d-kit.js `--tx`..`--rz`) on the pose entity, turned [o] about its centre first; [drop] dp down
     * and [slide] across as it is sent to the bottom screen ([awayAt], [slide]).
     */
    protected fun placePose(p: RigPose, o: Orient = Orient.IDENTITY, drop: Float = 0f, slide: Float = 0f) {
        m.identity().translate(p.tx + slide, -(p.ty + drop) + p.lift, p.tz).rotateZ(-p.lean)
        // Turned, it stays where it is and only turns: its shadow fades where a corner would go into it ([placeShadow]).
        if (!o.identity) o.applyTo(m)
        tm.setTransform(tm.getInstance(pose), m.rotateX(-p.rx).rotateY(p.ry).rotateZ(-p.rz).m)
    }

    /**
     * The shadow stays on the shelf, under the object, toward the viewer as it lifts; it turns with the pose. Turned
     * by [o], it fades where the object's lowest corner comes down to it ([MediumLift.shadowLeft]); sent down [drop]
     * dp (a cartridge itself), it is gone before the object could slide under it ([MediumLift.sent]).
     */
    protected fun placeShadow(p: RigPose, o: Orient = Orient.IDENTITY, drop: Float = 0f) {
        tm.setTransform(tm.getInstance(shadow),
            m.identity().translate(p.shift, -(h / 2 - 0.6f), p.tz + shadowDepth * 0.16f).rotateY(p.ry).rotateX(-90f)
                .scale(p.shadowScale, p.shadowScale, 1f).m)
        val left = MediumLift.shadowLeft(o, p.rx, p.ry, p.rz, w, h, d, above = -p.ty + h / 2 - 0.6f)
        val sent = MediumLift.sent(drop)
        val contact = MediumLift.onPlank(p.lift, p.lean, h, d, w, p.ry)
        shadowMi.setParameter("baseColorFactor", 0f, 0f, 0f, p.shadowOpacity * left * contact * sent)
    }

    /**
     * d-kit.js `set()`: the object takes [look] now ([instant]: no motion). An open or turned look builds tier 2 the
     * first time ([ensureFull]); [ObjAppearance] has the rules, [restyle] puts them on the object.
     */
    fun set(look: ObjLook, nowNanos: Long = System.nanoTime(), instant: Boolean = false) {
        if (destroyed) return
        val change = appearance.set(look)
        if (change.full) goFull()
        val wasSent = sentLook
        sentLook = look.sent
        val waiting = pending != null
        pending = null
        if (look.sent && !wasSent) sendSlope = aimDown()
        if (instant || rig.reduced) {
            away.snap(if (look.sent) AWAY_DP else 0f)
            rig.set(look, nowNanos, instant)
        } else if (look.sent && !wasSent) {
            // It opens (a case: its medium comes out in front), then drops off the screen.
            rig.set(look, nowNanos)
            away.set(AWAY_DP, nowNanos, AWAY_MS, if (format.kind == ObjectKind.CART) CART_AWAY_DELAY_MS else CASE_AWAY_DELAY_MS, Ease.FALL)
        } else if (!look.sent && (wasSent || waiting)) {
            // It comes back up once the bottom screen's has gone, then goes back in and closes (a look that comes
            // meanwhile waits too).
            if (wasSent) {
                away.set(0f, nowNanos, AWAY_MS, BACK_DELAY_MS, Ease.CATCH)
                pendingAt = nowNanos + (BACK_DELAY_MS + AWAY_MS) * MS_NANOS
            }
            pending = look
        } else rig.set(look, nowNanos, instant)
        restyle(change.refill)
        if (change.greyOff) dropGrey()
        screen.invalidate()
        screen.requestFrame()
        if (change.greyOn) onNeedGrey?.invoke()
    }

    /** The download ended: the grey copies go back to their plain colour and the pool may evict them. */
    private fun dropGrey() {
        for (k in holds.keys.filter { it.kind.grey }) {
            // Off the material before the reference goes: the pool may destroy the texture at once.
            unmap(k)
            holds.release(k)
        }
    }

    /** Milou r: how far the sent medium (a cartridge itself) has dropped below where the rig has it (dp, CSS y down). */
    private val away = Tween(0f)
    private var sentLook = false

    /** Milou r: how far across the sent medium goes per dp it drops: toward the bottom screen's inspected spot ([SendPath]). */
    private var sendSlope = 0f
    private val world = FloatArray(16)

    /** How far across the sent medium has gone when it has dropped [drop] dp: along its line to the bottom screen. */
    protected fun slide(drop: Float): Float = drop * sendSlope

    /** The line from where the object shows on its screen down to the bottom screen's inspected spot ([SendPath.aim]). */
    private fun aimDown(): Float {
        tm.getWorldTransform(tm.getInstance(root), world)
        val at = screen.stage.cssProject(world[12], -world[13], world[14])
        val on = screen.onDisplay() ?: return 0f
        return SendPath.aim(on.left + at.x, on.top + at.y, on.widthDp, on.heightDp, on.mmPerDp)
    }

    /** A look the rig takes once the medium is back ([pendingAt]): a case closes only once it has its medium again. */
    private var pending: ObjLook? = null
    private var pendingAt = 0L

    /**
     * The frame's drop of the sent medium ([ObjLook.sent]); first, the look that waited for it to come back. Every
     * subclass's frame starts with it. [moving]: it still moves.
     */
    protected fun awayAt(nowNanos: Long): Float {
        pending?.let { if (nowNanos >= pendingAt) { pending = null; rig.set(it, nowNanos) } }
        return away.value(nowNanos)
    }

    /** Whether the drop, or a look that waits for it, still needs frames. */
    protected fun awayMoving(nowNanos: Long): Boolean = pending != null || away.running(nowNanos)

    /** Puts [appearance]'s current look on the object; [refill]: the fill line moved (rebuild what it splits). */
    protected abstract fun restyle(refill: Boolean)

    /** Builds what only an open or turned object shows, once, and asks for the full prints ([onNeedFull]). */
    fun ensureFull() {
        if (destroyed || !appearance.takeFull()) return
        goFull()
    }

    private fun goFull() {
        if (destroyed) return
        buildFull()
        onNeedFull?.invoke()
    }

    /** Builds what only an open or turned object shows (d-kit.js tier 2); called once. */
    protected abstract fun buildFull()

    /**
     * Shows a print that is in [Store3dCore.prints] under [key] (one more reference to it, released by [destroy]).
     * Shared prints (a tray's floor, a cartridge's face...) are attached the same way. False when the pool doesn't
     * have it: load it through [ObjectPrints.load], which draws it.
     */
    override fun attach(key: PrintKey): Boolean {
        // A grey copy that arrives after its download ended isn't held: the pool may evict it.
        if (destroyed || (key.kind.grey && !appearance.grey)) return true
        return holds.hold(key) { tex ->
            map(key, tex)
            screen.invalidate()
        }
    }

    /** Puts [tex], the print [key], on its material. */
    protected abstract fun map(key: PrintKey, tex: Texture)

    /** Takes the print [key] (a grey copy: the only prints an object lets go of while it lives) off its material. */
    protected abstract fun unmap(key: PrintKey)

    /** [mi] shows its plain colour [rgba] (linear) again, as before its print arrived. */
    protected fun plainOn(mi: MaterialInstance, rgba: FloatArray) {
        mi.setParameter("baseColorMap", core.white, core.printSampler)
        mi.setParameter("baseColorFactor", rgba[0], rgba[1], rgba[2], rgba[3])
    }

    /** [mi] shows [tex] times [factor] (linear RGBA; white: as it is, its plain colour no longer tinting it). */
    protected fun printOn(mi: MaterialInstance, tex: Texture, factor: FloatArray = Store3dCore.WHITE) {
        mi.setParameter("baseColorMap", tex, core.printSampler)
        mi.setParameter("baseColorFactor", factor[0], factor[1], factor[2], factor[3])
    }

    /**
     * Moves the object's entities to [to], another scene of its screen (a page's layer over the room, or one that is
     * never drawn, to hide it); what it builds later goes there too.
     */
    fun moveTo(to: Scene) {
        if (destroyed || to == scene) return
        for (e in entities) if (scene.hasEntity(e)) { scene.removeEntity(e); to.addEntity(e) }
        scene = to
        screen.invalidate()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        screen.remove(this)
        for (e in entities) {
            scene.removeEntity(e)
            if (rm.hasComponent(e)) rm.destroy(e)
            if (tm.hasComponent(e)) tm.destroy(e)
            em.destroy(e)
        }
        entities.clear()
        materials.forEach { engine.destroyMaterialInstance(it) }
        materials.clear()
        meshes.forEach { it.destroy(engine) }
        meshes.clear()
        sharedKeys.forEach(core.meshes::release)
        sharedKeys.clear()
        rebuilt.values.forEach(::drop)
        rebuilt.clear()
        holds.releaseAll()
        screen.invalidate()
    }

    companion object {
        /** How long an inspected object takes to turn back to the front when the inspection ends. */
        const val ORIENT_MS = 520L

        /**
         * A sent medium's drop: far enough to leave the top screen from any shelf, starting once a case's medium is out
         * in front of it (d-kit.js `TIMES.open`'s medium: 300 + 400 ms, the drop overlapping its end), a cartridge's
         * at once; coming back, it waits for the bottom screen's to have flown out ([BACK_DELAY_MS]).
         */
        const val AWAY_DP = 700f
        const val AWAY_MS = 380L
        const val CASE_AWAY_DELAY_MS = 560L
        const val CART_AWAY_DELAY_MS = 80L
        const val BACK_DELAY_MS = 240L
        private const val MS_NANOS = 1_000_000L

        /** The plain colour of a grey copy's slot until its print arrives. */
        val GREY_PLAIN = linearRgba(0xFF2A2A2E.toInt())

        /** Makes the object [format] is: a cartridge, or a case with its medium. */
        fun make(screen: ScreenRenderer, gameId: String, title: String, format: KitFormat, px: Float, tones: Tones, mz: Float = 1f): KitObject3d =
            if (format.kind == ObjectKind.CART) com.santiifm.milou.store.stage3d.kit.CartridgeObject3d(screen, gameId, title, format, px, tones)
            else GameObject3d(screen, gameId, title, format, px, tones, mz)
    }
}
