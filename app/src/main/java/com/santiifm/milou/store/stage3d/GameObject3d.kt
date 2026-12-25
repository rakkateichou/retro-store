package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.stage3d.kit.FloppyHardware
import com.google.android.filament.RenderableManager
import com.google.android.filament.Texture
import com.santiifm.milou.store.stage3d.kit.CaseGeometry
import com.santiifm.milou.store.stage3d.kit.CasePrints
import com.santiifm.milou.store.stage3d.kit.KitShapes
import com.santiifm.milou.store.stage3d.kit.ProgressRing
import kotlin.math.max

/**
 * A game as a case (d-kit.js `Obj` for keep and jewel cases): a keep or jewel case with its medium (a disc, the UMD,
 * a game card), built from [CaseGeometry] and dressed in the prints of [ObjectPrints]. [KitObject3d] has what every
 * object shares (the motion, the contact shadow, the prints it holds).
 *
 * Entities (meshes per object; prints shared through [Store3dCore.prints]):
 * ```
 * root (where it stands) -> pose (d-kit.js target(): tx..rz) -> tray: outer walls with the spine print (a jewel case
 *                                                                    also the right side), the back, the rim
 *                                                             -> spine veil (the part of the spine still to download)
 *                                                             -> lid (hinged on the spine edge) -> plate (a keep case's
 *                                                                    plastic, a jewel case's clear lid, hinge, tabs),
 *                                                                    cover (split by the download fill), fill edge,
 *                                                                    focus ring; inside of the lid*
 *                                                             -> spine ring (spine-focus)
 *                                                             -> inside*: inner walls, floor; the medium's shadow*
 *                                                             -> medium* -> spin -> disc, or the UMD (shell, window,
 *                                                                    its disc spinning behind the window), or the card
 *                                                                    (body, face split by the fill, fill edge); the
 *                                                                    progress rings (do not spin)
 *                        -> contact shadow ([KitObject3d])
 * ```
 * (*) built the first time the object opens or turns round (d-kit.js tier 2, [ensureFull]); drawn only while d-kit
 * would draw them ([RigPose.interior], [RigPose.mediumShown]).
 *
 * [set] changes the look (the [CaseRig] picks the motion); [advance] writes the frame's transforms; [attach] shows a
 * print once it is on the GPU (until then the slot shows a plain colour). Main thread only.
 */
class GameObject3d(
    screen: ScreenRenderer,
    gameId: String,
    title: String,
    format: KitFormat,
    px: Float,
    tones: Tones,
    mz: Float = 1f,
) : KitObject3d(screen, gameId, title, format, px, tones, mz) {
    val geo = CaseGeometry(format, px, mz)
    private val jewel = format.kind == ObjectKind.JEWEL

    // ---- materials (all made up front: cheap uniform blocks; a print only sets its map) ----

    private val printFinish = if (geo.carton) Store3dCore.Finish.MATTE_PRINT else Store3dCore.Finish.GLOSSY_SLEEVE
    private val bodyFinish = if (geo.carton) Store3dCore.Finish.MATTE_PRINT else Store3dCore.Finish.PLASTIC
    private val white = Store3dCore.WHITE
    private val shellMi = mi(core.material(bodyFinish, null)) // vertex-coloured
    private val backMi = mi(core.material(printFinish, core.white, linearRgba(tones.back)))
    private val spineMi = mi(core.material(printFinish, core.white, linearRgba(tones.spine)))
    private val plateMi = mi(core.material(if (jewel) printFinish else bodyFinish, null))
    private val hingeMi = mi(core.material(Store3dCore.Finish.GLOSSY_SLEEVE, core.white, linearRgba(0xFF2C2D34.toInt())))
    private val plainCover = linearRgba(format.shell)
    private val coverMi = mi(core.material(printFinish, core.white, plainCover))
    private val greyMi = mi(core.material(printFinish, core.white, GREY_PLAIN))
    private val edgeMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, null))
    private val veilMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, null, VEIL))
    private val ringFMi = mi(core.focusRingMaterial())
    private val ringSMi = mi(core.focusRingMaterial())
    private val lidMi = mi(core.material(printFinish, core.white, linearRgba(tones.back)))
    private val wallMi = mi(core.material(bodyFinish, null)) // vertex-coloured
    private val floorMi = mi(core.material(bodyFinish, core.white, linearRgba(mixWhite(CasePrints.trayShell(format), 0.07f))))
    private val mshMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, core.white, floatArrayOf(0f, 0f, 0f, 0f)))
    // The medium: its label (a disc's, the UMD's face, a card's face) and its grey copy (a card's), the data side,
    // the edges, a card's back, the UMD's window; the progress rings.
    private val labelMi = mi(core.material(
        if (format.medium == MediumKind.UMD) Store3dCore.Finish.GLOSSY_SLEEVE else Store3dCore.Finish.MATTE_PRINT,
        core.white, linearRgba(if (format.medium == MediumKind.CARD) (format.card ?: CardKind.DS).top else 0xFFC9CED6.toInt())))
    private val labelGreyMi = mi(core.material(Store3dCore.Finish.MATTE_PRINT, core.white, GREY_PLAIN))
    private val dataMi = mi(core.material(Store3dCore.Finish.DISC_DATA, core.white, linearRgba(dataArgb())))
    private val dataEdgeMi = mi(core.material(Store3dCore.Finish.DISC_DATA, null, linearRgba(dataArgb())))
    private val mediumEdgeMi = mi(core.material(Store3dCore.Finish.PLASTIC, null)) // vertex-coloured
    private val mediumBackMi = mi(core.material(
        if (format.medium == MediumKind.CARD) Store3dCore.Finish.MATTE_PRINT else Store3dCore.Finish.PLASTIC,
        if (format.medium == MediumKind.CARD) core.white else null,
        if (format.medium == MediumKind.CARD) linearRgba(0xFF3A3B42.toInt()) else white))
    private val glassMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, null))
    private val ringDoneMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, null, linearRgba(ProgressRing.DONE_ARGB)))
    private val ringRestMi = mi(core.material(Store3dCore.Finish.UNLIT_FADE, null, floatArrayOf(1f, 1f, 1f, ProgressRing.REST_ALPHA)))

    private fun dataArgb() = if (format.medium == MediumKind.UMD) DiscData.SILVER.argb else format.data.argb

    // ---- entities ----

    private val tray = node(pose)
    private val lid = node(pose, Mat4().translate(-w / 2, 0f, d / 2))
    private val plate = node(lid, Mat4().translate(w / 2, 0f, 0f))
    private val coverAt = geo.coverOffset()
    private val cover = node(lid, Mat4().translate(w / 2 + coverAt.x, coverAt.y, CaseGeometry.COVER_Z))
    private val coverEdge = node(lid, Mat4().translate(w / 2 + coverAt.x, coverAt.y, CaseGeometry.COVER_Z + EDGE_LIFT))
    private val ringF = node(lid, Mat4().translate(w / 2, 0f, 1.4f))
    private val ringS = node(pose, Mat4().translate(-w / 2 - 1f, 0f, 0f).rotateY(-90f))
    private val veil = node(pose)

    // Built by buildFull() (tier 2).
    private var interior = 0
    private var lidIn = 0
    private var msh = 0
    private var medium = 0
    private var spin = 0

    /** A disc's data side, apart from the disc: it doesn't spin, its rainbow turns with the light ([DiscSheen]). */
    private var sheen = 0
    private var sheenZ = 0f

    /** How far the medium rises out of its seat as it is turned, so it never goes through the case. */
    private val lift = when (format.medium) {
        MediumKind.DISC -> (format.discMm * geo.mpx / 2).let { MediumLift(it, it, geo.discThickness(), round = true) }
        MediumKind.UMD -> MediumLift(KitShapes.UMD_W * geo.mpx / 2, KitShapes.UMD_H * geo.mpx / 2, geo.umdThickness(), round = false)
        MediumKind.CARD -> (format.card ?: CardKind.DS).let { MediumLift(it.w * geo.mpx / 2, it.h * geo.mpx / 2, geo.cardThickness(), round = false) }
        MediumKind.NONE -> null
    }

    /** Where the medium's centre sits in its seat, toward the viewer (dp from the case's centre). */
    private val seatZ = rig.medRest()[2]

    init {
        rig.turnLift = lift?.most ?: 0f
    }
    private val world = FloatArray(16)
    private var cardFace = 0
    private var cardEdge = 0
    private val interiorParts = ArrayList<Int>()
    private val mediumParts = ArrayList<Int>()
    private val rings = ArrayList<Ring>()

    private var mshTexture = false

    private val frame = RigPose()

    private var interiorOn = false
    private var mediumOn = false
    private var ringClearsTray = true
    private var mshOn = false

    init {
        show(tray, shared("exterior") { geo.exterior() }, mapOf(
            CaseGeometry.G_SHELL to shellMi, CaseGeometry.G_SPINE to spineMi, CaseGeometry.G_SIDE to spineMi, CaseGeometry.G_BACK to backMi))
        show(plate, shared("lidFront") { geo.lidFront() }, mapOf(
            CaseGeometry.G_PLATE to plateMi, CaseGeometry.G_HINGE to hingeMi, CaseGeometry.G_TAB to plateMi, CaseGeometry.G_BOX_SPINE to spineMi))
        buildCover(null)

        // Focus rings: on the front (on the lid, 1.4 dp in front of it) and around the spine (spine-focus).
        show(ringF, shared("ringF") { geo.focusRing(w, h, geo.radius) }, mapOf(0 to ringFMi), blended = true)
        show(ringS, shared("ringS") { geo.focusRing(d, h, geo.radius) }, mapOf(0 to ringSMi), blended = true)
        setVisible(ringF, false)
        setVisible(ringS, false)

        // The spine's download veil (scaled to the part still to download by set()).
        show(veil, shared("veil") { geo.veil() }, mapOf(0 to veilMi), blended = true)
        setVisible(veil, false)
        register()
    }

    /** The cover split at the download fill line ([progress] null: no download, all colour), and its fill edge. */
    private fun buildCover(progress: Float?) {
        rebuild(cover, if (progress == null) "cover" else null, { geo.cover(progress) }, mapOf(CaseGeometry.G_GREY to greyMi, CaseGeometry.G_COLOUR to coverMi))
        rebuild(coverEdge, if (progress == null) MeshData() else geo.coverEdge(progress), mapOf(0 to edgeMi), blended = true)
    }

    /** The card's face split at its label's fill line, and the label's fill edge (once the card is built). */
    private fun buildCardFace(progress: Float?) {
        if (cardFace == 0) return
        rebuild(cardFace, if (progress == null) "cardFace" else null, { geo.cardFace(progress) }, mapOf(CaseGeometry.G_GREY to labelGreyMi, CaseGeometry.G_COLOUR to labelMi), shadows = false)
        rebuild(cardEdge, if (progress == null) MeshData() else geo.cardEdge(progress), mapOf(0 to edgeMi), blended = true)
        // A rebuilt renderable comes back drawn: it follows the medium's visibility.
        setVisible(cardFace, mediumOn)
        setVisible(cardEdge, mediumOn)
    }

    /**
     * Builds what only an open or turned object shows (d-kit.js `buildCaseFull`): the inside of the tray and of the
     * lid, the medium's shadow on the floor, and the medium with its progress rings. Once ([ensureFull]).
     */
    override fun buildFull() {
        if (format.kind != ObjectKind.CART) {
            interior = node(pose)
            show(interior, shared("interior") { geo.interior() }, mapOf(CaseGeometry.G_WALL to wallMi, CaseGeometry.G_FLOOR to floorMi, CaseGeometry.G_BOOKLET to lidMi, CaseGeometry.G_PAPER to wallMi))
            interiorParts += interior
            lidIn = node(lid, Mat4().translate(w / 2, 0f, 0f))
            show(lidIn, shared("lidInside") { geo.lidInside() }, mapOf(CaseGeometry.G_LID to if (geo.carton) plateMi else lidMi))
            interiorParts += lidIn
            if (format.medium != MediumKind.NONE) {
                msh = node(pose)
                show(msh, shared("mediumShadow") { geo.mediumShadow() }, mapOf(0 to mshMi), blended = true)
                setVisible(msh, false)
            }
            buildMedium()
        }
        interiorParts.forEach { setVisible(it, false) }
        mediumParts.forEach { setVisible(it, false) }
        interiorOn = false; mediumOn = false; mshOn = false
        applyRings()
        screen.invalidate()
        screen.requestFrame()
    }

    private fun buildMedium() {
        if (format.medium == MediumKind.NONE) return
        medium = node(pose)
        // The medium casts no shadow of its own: the floor gets the mockup's soft one (msh), placed from its height.
        when (format.medium) {
            MediumKind.DISC -> {
                spin = node(medium)
                val disc = node(spin)
                val mesh = shared("disc") { geo.disc() }
                show(disc, mesh, mapOf(CaseGeometry.G_LABEL to labelMi, CaseGeometry.G_EDGE to dataEdgeMi), shadows = false)
                sheen = node(medium)
                show(sheen, mesh, mapOf(CaseGeometry.G_DATA to dataMi), shadows = false)
                mediumParts += disc; mediumParts += sheen
            }
            MediumKind.UMD -> {
                val body = node(medium)
                show(body, shared("umd") { geo.umd() }, mapOf(CaseGeometry.G_LABEL to labelMi, CaseGeometry.G_BACK to mediumBackMi, CaseGeometry.G_EDGE to mediumEdgeMi), shadows = false)
                val c = geo.umdCentre()
                val grp = node(medium, Mat4().translate(c.x, c.y, 0f))
                spin = node(grp)
                val disc = node(spin, Mat4().translate(0f, 0f, geo.umdDiscZ()))
                val mesh = shared("umdDisc") { geo.umdDisc() }
                show(disc, mesh, mapOf(CaseGeometry.G_EDGE to dataEdgeMi), shadows = false)
                sheenZ = geo.umdDiscZ()
                sheen = node(grp, Mat4().translate(0f, 0f, sheenZ))
                show(sheen, mesh, mapOf(CaseGeometry.G_DATA to dataMi), shadows = false)
                mediumParts += sheen
                // The window last: blended, over the disc.
                val glass = node(medium)
                show(glass, shared("umdWindow") { geo.umdWindow() }, mapOf(0 to glassMi), blended = true)
                mediumParts += body; mediumParts += disc; mediumParts += glass
            }
            MediumKind.CARD -> {
                val body = node(medium)
                show(body, shared("card") { geo.card() }, mapOf(CaseGeometry.G_BACK to mediumBackMi, CaseGeometry.G_EDGE to mediumEdgeMi), shadows = false)
                if (format.card == CardKind.FLOPPY) {
                    val hardware = node(medium)
                    show(hardware, shared("floppyHardware") { FloppyHardware.mesh(geo.mpx, geo.cardThickness()) },
                        mapOf(0 to dataEdgeMi), shadows = false)
                    mediumParts += hardware
                }
                cardFace = node(medium)
                cardEdge = node(medium, Mat4().translate(0f, 0f, geo.cardThickness() / 2 + EDGE_LIFT))
                mediumParts += body
                buildCardFace(appearance.fill)
            }
            MediumKind.NONE -> Unit
        }
        geo.rings()?.let { r ->
            rings += Ring(r.front, r.frontAt, back = false)
            rings += Ring(r.back, r.backAt, back = true)
        }
    }

    /**
     * A progress ring (d-kit.css `.d3-ring`): one annulus mesh drawn as two renderables, the done part in the accent
     * and the rest faint, each over its own index range of the same buffers (see [ProgressRing]).
     */
    private inner class Ring(r: Float, at: V3, back: Boolean) {
        val mesh = shared("ring:$r") { ProgressRing.mesh(r) }
        private val place = Mat4().translate(at.x, at.y, at.z).also { if (back) it.rotateY(180f) }
        val done = node(medium, Mat4().set(place))
        val rest = node(medium, Mat4().set(place))

        init {
            show(done, mesh, mapOf(0 to ringDoneMi), blended = true)
            show(rest, mesh, mapOf(0 to ringRestMi), blended = true)
        }

        /** Sets the split at [progress]; [on]: drawn at all (downloading or queued, the medium out). */
        fun update(progress: Float, on: Boolean) {
            val (a, b) = ProgressRing.ranges(progress)
            range(done, a, on)
            range(rest, b, on)
        }

        private fun range(e: Int, r: IntArray, on: Boolean) {
            if (r[1] > 0) rm.setGeometryAt(rm.getInstance(e), 0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vb, mesh.ib, r[0], r[1])
            setVisible(e, on && r[1] > 0)
        }
    }

    /** The rings' split and whether they show ([ObjAppearance.ringsOn]: downloading or queued, the medium drawn). */
    private fun applyRings() {
        val on = appearance.ringsOn(mediumOn) && ringClearsTray
        val p = appearance.ringPart
        rings.forEach { it.update(p, on) }
    }

    /** The cover's colour: plain until its print is on, then the look's tint (muted while queued). */
    private fun tintCover() {
        val t = appearance.tint(plainCover)
        coverMi.setParameter("baseColorFactor", t[0], t[1], t[2], t[3])
    }

    override fun restyle(refill: Boolean) {
        // The fill steps with the progress (d-kit.css: no glide inside a 3D object). Queued: muted, no fill yet.
        if (refill) { buildCover(appearance.fill); buildCardFace(appearance.fill) }
        tintCover()
        // The spine's veil: the part still to download, from the top (queued: the whole spine, lighter).
        val span = geo.veilSpan()
        val v = appearance.veil(span[1])
        if (v != null) {
            tm.setTransform(tm.getInstance(veil), Mat4().translate(-w / 2 - VEIL_LIFT, span[0], 0f).scale(1f, v.height, 1f).m)
            veilMi.setParameter("baseColorFactor", VEIL[0], VEIL[1], VEIL[2], v.alpha)
            setVisible(veil, true)
        } else setVisible(veil, false)
        applyRings()
    }

    override fun map(key: PrintKey, tex: Texture) {
        fun map(mi: com.google.android.filament.MaterialInstance) = printOn(mi, tex)
        when (key.kind) {
            // Tinted for the look it has now (a queued case's cover stays muted), not plain white.
            PrintKind.COVER -> { appearance.printed = true; printOn(coverMi, tex, appearance.tint(plainCover)) }
            PrintKind.COVER_GREY -> map(greyMi)
            PrintKind.SPINE -> map(spineMi)
            PrintKind.BACK -> map(backMi)
            PrintKind.HINGE -> map(hingeMi)
            PrintKind.LID -> map(lidMi)
            PrintKind.FLOOR -> map(floorMi)
            PrintKind.LABEL -> map(labelMi)
            PrintKind.LABEL_GREY -> map(labelGreyMi)
            PrintKind.DATA -> map(dataMi)
            PrintKind.MEDIUM_BACK -> map(mediumBackMi)
            PrintKind.SHADOW -> {
                // Black, its alpha the print's times the opacity the motion gives it.
                mshMi.setParameter("baseColorMap", tex, core.printSampler)
                mshTexture = true
            }
            // A cartridge's own prints: never on a case.
            PrintKind.CART_FACE, PrintKind.CART_BACK -> Unit
        }
    }

    override fun unmap(key: PrintKey) {
        when (key.kind) {
            PrintKind.COVER_GREY -> plainOn(greyMi, GREY_PLAIN)
            PrintKind.LABEL_GREY -> plainOn(labelGreyMi, GREY_PLAIN)
            else -> Unit
        }
    }

    override fun advance(frameTimeNanos: Long): Boolean {
        val drop = awayAt(frameTimeNanos)
        val moving = rig.sample(frameTimeNanos, frame) || awayMoving(frameTimeNanos)
        val p = frame
        placePose(p)
        m.identity()
        if (geo.carton) {
            // Lift the skirt all the way off first, move the lid beside the tray, then set it down.
            val open = (-p.lid / 150f).coerceIn(0f, 1f)
            val across = ((open - 0.23f) / 0.57f).coerceIn(0f, 1f)
            val lift = (open / 0.23f).coerceAtMost(1f) - ((open - 0.80f) / 0.20f).coerceIn(0f, 1f)
            m.translate(-w * 1.04f * across, h * 0.018f * across, d / 2 + d * lift)
                .rotateZ(2f * across).translate(-w / 2, 0f, 0f)
        } else m.translate(-w / 2, 0f, d / 2).rotateY(p.lid)
        tm.setTransform(tm.getInstance(lid), m.m)
        if (full) {
            if (medium != 0) {
                val turn = orientAt(frameTimeNanos)
                val o = if (p.mediumTurn < 1f) Orient.slerp(Orient.IDENTITY, turn, p.mediumTurn) else turn
                // Only as much as the turn needs beyond the room it already has over its seat: out in front of the
                // case (inspected on the bottom screen) that is none, so it only turns there.
                val rise = max(0f, (lift?.of(o) ?: 0f) * p.msc - (p.mz - seatZ))
                tm.setTransform(tm.getInstance(medium),
                    m.identity().translate(p.mx + slide(drop), -(p.my + drop), p.mz + rise).also { if (!o.identity) o.applyTo(it) }
                        .rotateY(p.mry).rotateX(-p.mrx).scale(p.msc, p.msc, p.msc).m)
            }
            if (spin != 0) tm.setTransform(tm.getInstance(spin), m.identity().rotateZ(-p.spin).m)
            if (sheen != 0) {
                // The disc's facing in the world: the rainbow on its data side moves as it turns, not as it spins.
                tm.getWorldTransform(tm.getInstance(medium), world)
                tm.setTransform(tm.getInstance(sheen), m.identity().translate(0f, 0f, sheenZ).rotateZ(DiscSheen.angle(world[8], world[9], world[10])).m)
            }
            if (p.interior != interiorOn) {
                interiorOn = p.interior
                interiorParts.forEach { setVisible(it, interiorOn) }
            }
            val updateRings = p.mediumShown != mediumOn || p.ringClearsTray != ringClearsTray
            if (p.mediumShown != mediumOn) {
                mediumOn = p.mediumShown
                mediumParts.forEach { setVisible(it, mediumOn) }
                if (cardFace != 0) { setVisible(cardFace, mediumOn); setVisible(cardEdge, mediumOn) }
            }
            if (updateRings) {
                ringClearsTray = p.ringClearsTray
                applyRings()
            }
            if (msh != 0) {
                // The lifted medium's shadow on the floor: away from the light, softer and fainter the higher it is.
                tm.setTransform(tm.getInstance(msh), m.identity().translate(p.mshX, -p.mshY, 0f).scale(p.mshScale, p.mshScale, 1f).m)
                // Gone as the medium is sent down, before it could slide under it.
                mshMi.setParameter("baseColorFactor", 0f, 0f, 0f, p.mshOpacity * MediumLift.sent(drop))
                val on = ObjAppearance.mediumShadowOn(mshTexture, p.interior, p.mshOpacity)
                if (on != mshOn) { mshOn = on; setVisible(msh, on) }
            }
        }
        placeShadow(p)
        ringFMi.setParameter("baseColorFactor", 1f, 1f, 1f, p.ringFront)
        ringSMi.setParameter("baseColorFactor", 1f, 1f, 1f, p.ringSpine)
        setVisible(ringF, p.ringFront > 0f)
        setVisible(ringS, p.ringSpine > 0f)
        return moving || orienting(frameTimeNanos)
    }

    companion object {
        /** d-kit.css `.d3-veil`: rgba(6, 6, 8, .7) (queued lighter: [ObjAppearance.veil]). */
        private val VEIL = linearRgba(0xFF060608.toInt(), ObjAppearance.VEIL_ALPHA)

        /** How far in front of their face the fill edge and the veil sit (no depth fighting with the print). */
        private const val EDGE_LIFT = 0.06f
        private const val VEIL_LIFT = 0.08f

        /** CSS `color-mix(in srgb, c, #fff k)`, rounded to the nearest 8-bit value as a browser does. */
        fun mixWhite(argb: Int, k: Float): Int {
            fun ch(s: Int) = (((argb shr s) and 255) * (1 - k) + 255 * k + 0.5f).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** CSS `color-mix(in srgb, c, #000 k)`, rounded as [mixWhite]. */
        fun mixBlack(argb: Int, k: Float): Int {
            fun ch(s: Int) = (((argb shr s) and 255) * (1 - k) + 0.5f).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
