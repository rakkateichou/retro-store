package com.santiifm.milou.store.stage3d

import com.santiifm.milou.store.stage3d.kit.CaseGeometry
import com.santiifm.milou.store.stage3d.kit.KitShapes
import com.santiifm.milou.store.stage3d.kit.ProgressRing
import kotlin.math.max
import kotlin.math.min

/** Where an object is (d-kit.js `STATES`). */
enum class ObjState { SHELF, SPINE, FOCUS, SPINE_FOCUS, OPEN }

/**
 * What the store asks of an object (d-kit.js `Obj.s`): its [state]; [turn] in degrees on top of the state's own
 * angle (the turntable); [aim] -1..1 (where a focused object stands on screen, it turns toward the middle); the
 * download ([progress] 0..1 or null, [queued]); [spin] forcing the medium's spin on or off (null: it spins while
 * downloading); [dim] (shelves out of focus); [zoom] (a page shows a small medium larger once it is out; 0 = off);
 * [inspect] (with [ObjState.OPEN]: the bottom screen's inspection, the medium out in front of the case, large and
 * facing the viewer, for a finger to turn every way; a cartridge comes forward itself); [shift] dp along its track
 * (CSS x: the Library's planks make room for the game pulled out of them), its contact shadow going with it;
 * [lift] dp up and [lean] degrees clockwise on the screen (Milou r: the Library's games leaning on each other or lying
 * in a pile; about its middle, after its own turn), gliding as it comes out and goes back;
 * [turnable] (with [ObjState.OPEN]: the page, where the stick and a finger turn the medium): the medium comes out of
 * its seat as far as any turn needs ([CaseRig.turnLift]) as the case opens, so a turn only turns it.
 * [sent] (Milou r, with [ObjState.FOCUS]: the game is inspected on the bottom screen): a case opens where it stands
 * and its medium comes out in front of it, as on the page; [KitObject3d] then drops the medium (a cartridge itself)
 * off the bottom of the screen, toward the bottom screen.
 */
data class ObjLook(
    val state: ObjState = ObjState.SHELF,
    val turn: Float = 0f,
    val aim: Float = 0f,
    val progress: Float? = null,
    val queued: Boolean = false,
    val spin: Boolean? = null,
    val dim: Boolean = false,
    val zoom: Float = 0f,
    val inspect: Boolean = false,
    val shift: Float = 0f,
    val turnable: Boolean = false,
    val sent: Boolean = false,
    val lift: Float = 0f,
    val lean: Float = 0f,
    /** Resting yaw on a Store shelf. The front and spine prints suffice at these shallow angles. */
    val shelfYaw: Float = 0f,
)

/**
 * One frame of an object's motion, in the mockup's CSS units (dp, degrees, y down), as d-kit.js writes them into
 * its CSS variables: the pose (`--tx`..`--rz`), the lid's hinge angle, the medium (`--mx`..`--msc`), the contact
 * shadow's opacity and spread, the medium's spin angle, the opacity of the focus rings on the front and spine, the
 * medium's shadow on the tray floor (`--msx`..`--mso`, from the floor's centre), and what is drawn at all: the inside
 * of the case (`.d3-int`) and the medium (`.d3-med`).
 */
class RigPose {
    var tx = 0f; var ty = 0f; var tz = 0f; var rx = 0f; var ry = 0f; var rz = 0f

    /** The part of [tx] that is the look's [ObjLook.shift]: the contact shadow moves with it. */
    var shift = 0f

    /** The look's [ObjLook.lift] (dp up) and [ObjLook.lean] (degrees clockwise on the screen) now. */
    var lift = 0f
    var lean = 0f
    var lid = 0f
    var mx = 0f; var my = 0f; var mz = 0f; var mrx = 0f; var mry = 0f; var msc = 1f
    var shadowOpacity = 0.9f; var shadowScale = 1f
    var spin = 0f
    var ringFront = 0f; var ringSpine = 0f
    var mediumOut = false
    var mshX = 0f; var mshY = 0f; var mshScale = 1f; var mshOpacity = 0f
    var interior = false
    var mediumShown = false
    var ringClearsTray = true
    var mediumTurn = 1f
}

/**
 * The motion of one object of the kit, d-kit.js `Obj.set()` / `target()` / `apply()` without the DOM: every change
 * of [ObjLook] picks the kit's timing (move, turn, open, close, or none when only the print changed), drops the
 * staged delays when it comes while the last change is still running ("a press during a running open/close
 * retargets at once"), and retargets every channel from where it is now. [sample] gives the frame's pose and whether
 * anything still moves. Pure Kotlin: the 3D object ([GameObject3d]) only turns the pose into transforms.
 *
 * [px] is dp per mm; [mz] builds the medium that many times larger (a page that zooms it gets a sharp print), so it
 * is scaled down by [mz] everywhere else.
 */
class CaseRig(val format: KitFormat, val px: Float, val mz: Float = 1f) {
    val w: Float = format.w * px
    val h: Float = format.h * px
    val d: Float = max(2.5f, format.d * px)
    private val cart = format.kind == ObjectKind.CART
    private val discSeatX = (if (format.kind == ObjectKind.JEWEL) 7f else 2.5f) * px
    // Bound the depth swept by the tilted disc, including the wider progress ring.
    private val discSwing = ProgressRing.radiusFor(format.discMm * px * mz, CaseGeometry.DISC_RING_EXTRA) * DISC_TILT_RADIANS
    private val discBack = max(CaseGeometry.RING_Z, 0.6f * px * mz)

    private val floppy = CardKind.FLOPPY
    private val floppyRadius = kotlin.math.hypot(floppy.w / 2, floppy.h / 2) * px * mz + max(1.6f, floppy.t * px * mz)

    private val floppySeatZ = -d / 2 + 0.7f + (CaseGeometry.BOX_MANUAL_TOP + 0.46f) * px + max(1.6f / mz, floppy.t * px) / 2

    private fun flatDiscClearZ(scale: Float) = d / 2 + discBack * scale + 1f

    var look = ObjLook()
        private set

    /**
     * How far the medium must be out of its seat for any turn to keep clear of the case, in its own units (it is built
     * [mz] times larger: times its scale, dp): [MediumLift.most]. 0 for a medium that has none.
     */
    var turnLift = 0f

    /** Reduced motion (`ANIMATOR_DURATION_SCALE` 0, or a test's screenshot mode): every change is instant, no spin. */
    var reduced = false

    private var applied = false
    private var t0 = 0L
    private var tAll = 0L
    private var lastTargets: FloatArray? = null

    /** The timing the last change used (null: it moved nothing). For tests and the viewer. */
    var lastTiming: Timing? = null
        private set

    private val tx = Tween(0f); private val ty = Tween(0f); private val tz = Tween(0f)
    private val rx = Tween(0f); private val ry = Tween(0f); private val rz = Tween(0f)
    private val lid = Tween(0f)
    private val mx = Tween(0f); private val my = Tween(0f); private val mzT = Tween(0f)
    private val mrx = Tween(0f); private val mry = Tween(0f); private val msc = Tween(1f / mz)
    private val so = Tween(0.9f); private val ss = Tween(1f)
    private val sh = Tween(0f)
    private val li = Tween(0f); private val le = Tween(0f)
    private val ringF = Tween(0f); private val ringS = Tween(0f)
    private val mshX = Tween(0f); private val mshY = Tween(0f); private val mshS = Tween(1f); private val mshO = Tween(0f)
    private val pose = listOf(tx, ty, tz, rx, ry, rz, so, ss, sh, li, le)
    private val medium = listOf(mx, my, mzT, mrx, mry, msc)
    private val all = pose + lid + medium + ringF + ringS + mshX + mshY + mshS + mshO

    // The medium is out of the case while open and until a close has put it back (d-kit.js `is-out`).
    private var outUntil = 0L

    // What is drawn (d-kit.css visibility, delayed by --vI and --vM): the inside of the case from the start of an open
    // until a close has ended; the medium from when the lid has started to swing until a close has put it back.
    private var interiorUntil = 0L
    private var shownFrom = Long.MAX_VALUE

    // The medium's spin (d-kit.js `d3spin`, 1.5 s a turn, only while it is out): running since spinStart, or
    // finishing its turn after the download ended (spinStop).
    private var spinStart = -1L
    private var stopFrom = 0f
    private var stopT0 = 0L
    private var stopDur = 0L

    init {
        val r = medRest()
        mx.snap(r[0]); my.snap(r[1]); mzT.snap(r[2])
    }

    /** d-kit.js `set()` + `apply()`: the object takes [next] from [nowNanos] on ([instant]: no motion). */
    fun set(next: ObjLook, nowNanos: Long, instant: Boolean = false) {
        val prev = if (applied) look.state else null
        val wasSent = applied && look.sent
        val wasShown = applied && isOut(nowNanos) && nowNanos >= shownFrom
        look = next
        // A sent case is open where it stands.
        val open = next.state == ObjState.OPEN || (next.sent && !cart)
        val wasOpen = prev == ObjState.OPEN || (wasSent && !cart)
        val t = targets()
        val moved = lastTargets?.contentEquals(t) != true
        lastTargets = t
        var timing: Timing? = when {
            reduced || instant || prev == null -> Timing.ZERO
            open && !wasOpen -> if (cart) Timing.OPEN_CART else Timing.OPEN
            !open && wasOpen -> Timing.CLOSE
            prev == ObjState.FOCUS && next.state == ObjState.SPINE && next.lean == -90f -> Timing.PILE_RETURN
            prev == next.state -> if (moved) Timing.TURN else null
            else -> Timing.MOVE
        }
        if (timing != null && timing != Timing.ZERO && nowNanos - t0 < tAll * MS) timing = timing.undelayed()
        if (timing != null && (prev != next.state || timing == Timing.ZERO)) { t0 = nowNanos; tAll = timing.all }
        lastTiming = timing
        if (timing != null) {
            val tm = timing
            fun p(tw: Tween, v: Float) = if (tm == Timing.ZERO) tw.snap(v) else tw.set(v, nowNanos, tm.tP, tm.dP, Ease.POSE)
            fun l(tw: Tween, v: Float) = if (tm == Timing.ZERO) tw.snap(v) else tw.set(v, nowNanos, tm.tL, tm.dL, Ease.LID)
            fun m(tw: Tween, v: Float) = if (tm == Timing.ZERO) tw.snap(v) else tw.set(v, nowNanos, tm.tM, tm.dM, Ease.MEDIUM)
            p(tx, t[0]); p(ty, t[1]); p(tz, t[2]); p(rx, t[3]); p(ry, t[4]); p(rz, t[5])
            l(lid, t[6])
            m(mx, t[7]); m(my, t[8]); m(mzT, t[9]); m(mrx, t[10]); m(mry, t[11]); m(msc, t[12])
            p(so, t[13]); p(ss, t[14]); p(sh, t[19]); p(li, t[20]); p(le, t[21])
            m(mshX, t[15]); m(mshY, t[16]); m(mshS, t[17]); m(mshO, t[18])
            // The medium shows once the lid has started to swing (never through the closed lid) and stays out until
            // the close has put it back; the inside shows while open and until the close has ended.
            if (open) {
                // An open that interrupts a close finds the medium still out: it stays drawn.
                if (!wasOpen && !wasShown) shownFrom = nowNanos + ((tm.dL + 0.2f * tm.tL) * MS).toLong()
                outUntil = Long.MAX_VALUE
                interiorUntil = Long.MAX_VALUE
            } else if (wasOpen) {
                outUntil = if (tm == Timing.ZERO) 0L else nowNanos + (tm.dM + tm.tM + tm.dL) * MS
                interiorUntil = if (tm == Timing.ZERO) 0L else nowNanos + tm.all * MS
            }
        }
        // Focus rings: on the new object at once; the one that loses the focus fades out in 170 ms.
        ring(ringF, prev == ObjState.FOCUS, next.state == ObjState.FOCUS, timing, nowNanos)
        ring(ringS, prev == ObjState.SPINE_FOCUS, next.state == ObjState.SPINE_FOCUS, timing, nowNanos)
        // A download that ends while the medium is out: it finishes its turn and slows down instead of snapping to 0.
        val spinOn = spinWanted()
        if (spinOn && isOut(nowNanos) && spinStart < 0) { spinStart = nowNanos; stopDur = 0 }
        else if (!spinOn && spinStart >= 0) {
            stopFrom = spinAngle(nowNanos)
            stopT0 = nowNanos
            stopDur = ((260 + (360 - stopFrom) * 1.5f).toLong()) * MS
            spinStart = -1
        }
        applied = true
    }

    private fun ring(tw: Tween, was: Boolean, now: Boolean, timing: Timing?, nowNanos: Long) {
        when {
            now -> tw.snap(1f)
            was && timing != null && timing != Timing.ZERO -> tw.set(0f, nowNanos, RING_FADE_MS, 0, Ease.CSS_EASE)
            was -> tw.snap(0f)
        }
    }

    private fun spinWanted(): Boolean =
        !cart && !reduced && (look.spin ?: (look.progress != null && !look.queued))

    private fun openNow() = look.state == ObjState.OPEN || (look.sent && !cart)

    private fun isOut(nowNanos: Long) = openNow() || nowNanos < outUntil

    private fun interiorAt(nowNanos: Long) = openNow() || nowNanos < interiorUntil

    private fun spinAngle(nowNanos: Long): Float =
        if (spinStart < 0) 0f else ((maxOf(nowNanos, spinStart) - spinStart) / SPIN_TURN_NANOS * 360f) % 360f

    /** The pose at [nowNanos] into [out]; true while anything still moves. */
    fun sample(nowNanos: Long, out: RigPose): Boolean {
        out.shift = sh.value(nowNanos)
        out.lift = li.value(nowNanos); out.lean = le.value(nowNanos)
        out.tx = tx.value(nowNanos) + out.shift; out.ty = ty.value(nowNanos); out.tz = tz.value(nowNanos)
        out.rx = rx.value(nowNanos); out.ry = ry.value(nowNanos); out.rz = rz.value(nowNanos)
        out.lid = lid.value(nowNanos)
        out.mx = mx.value(nowNanos); out.my = my.value(nowNanos); out.mz = mzT.value(nowNanos)
        out.mrx = mrx.value(nowNanos); out.mry = mry.value(nowNanos); out.msc = msc.value(nowNanos)
        out.shadowOpacity = so.value(nowNanos) * (if (look.dim) 0.8f else 1f)
        out.shadowScale = ss.value(nowNanos)
        out.ringFront = ringF.value(nowNanos); out.ringSpine = ringS.value(nowNanos)
        out.mshX = mshX.value(nowNanos); out.mshY = mshY.value(nowNanos)
        out.mshScale = mshS.value(nowNanos); out.mshOpacity = mshO.value(nowNanos)
        out.ringClearsTray = true
        if (format.medium == MediumKind.DISC) {
            // Lift straight off the hub before sliding or tilting over a wall. The same path seats a closing disc.
            val clearance = out.mz - flatDiscClearZ(out.msc)
            out.ringClearsTray = clearance >= 0f
            val tilt = (clearance / (discSwing * out.msc)).coerceIn(0f, 1f)
            val dx = (discSeatX - out.mx) * (1 - tilt)
            val dy = -out.my * (1 - tilt)
            out.mx += dx; out.my += dy
            out.mshX += dx; out.mshY += dy
            out.mrx *= tilt; out.mry *= tilt
        }
        out.mediumTurn = 1f
        if (format.kind == ObjectKind.BOX) {
            // The lid first lifts and slides to the left. Keep the disk flat on the manual until the lid clears it.
            val lidClear = ((-out.lid / 150f - .70f) / .18f).coerceIn(0f, 1f)
            out.mz = floppySeatZ + (out.mz - floppySeatZ) * lidClear
            // Once the centre clears the rim by a full diagonal radius, any orientation fits.
            val room = out.mz - d / 2 - floppyRadius * out.msc
            val free = (room / (12f * px)).coerceIn(0f, 1f)
            val dx = (CaseGeometry.BOX_DISK_X * px - out.mx) * (1f - free)
            val dy = (-CaseGeometry.BOX_DISK_Y * px - out.my) * (1f - free)
            out.mx += dx; out.my += dy
            out.mshX += dx; out.mshY += dy
            out.mrx *= free; out.mry *= free
            out.msc = 1f / mz + (out.msc - 1f / mz) * free
            out.mediumTurn = free
        }
        val outNow = isOut(nowNanos)
        out.mediumOut = outNow
        out.mediumShown = outNow && nowNanos >= shownFrom
        out.interior = interiorAt(nowNanos)
        var spinning = false
        if (!outNow) {
            spinStart = -1; stopDur = 0; out.spin = 0f
        } else if (spinStart >= 0) {
            out.spin = spinAngle(nowNanos); spinning = true
        } else if (stopDur > 0) {
            val k = (maxOf(nowNanos, stopT0) - stopT0).toFloat() / stopDur
            if (k >= 1f) { stopDur = 0; out.spin = 0f }
            else { out.spin = stopFrom + (360f - stopFrom) * Ease.SPIN_STOP.at(k); spinning = true }
        } else out.spin = 0f
        return spinning || all.any { it.running(nowNanos) } || (outUntil != Long.MAX_VALUE && nowNanos < outUntil) ||
            (interiorUntil != Long.MAX_VALUE && nowNanos < interiorUntil) || (outNow && nowNanos < shownFrom)
    }

    /**
     * d-kit.js `target()`: the pose (tx ty tz rx ry rz), the lid, the medium (x y z rx ry scale), the shadow (opacity,
     * spread) and the medium's shadow on the floor (x, y from the floor's centre, scale, opacity; d-kit.js `apply()`)
     * for the current look.
     */
    private fun targets(): FloatArray {
        val s = look
        var ptx = 0f; var pty = 0f; var ptz = 0f; var prx = 0f; var pry = 0f; val prz = 0f
        var lidA = 0f; var sO = 0.9f; var sS = 1f
        when (s.state) {
            ObjState.SPINE -> pry = 90f
            ObjState.SPINE_FOCUS -> {
                pry = 90f; sO = 0.7f; sS = 1.06f
                if (s.lean == -90f) {
                    // Pull the selected spine toward the viewer without lifting into the case above it.
                    ptz = w * 0.55f
                } else {
                    ptz = max(w, h) * 0.12f; pty = -h * 0.02f
                }
            }
            // The lift is capped for tall objects, so a focused case never reaches the shelf's title above it.
            ObjState.FOCUS -> {
                ptz = min(h * 0.26f, 30f); pty = -min(h * 0.05f, 4f); prx = -4f
                pry = 14f - s.aim.coerceIn(-1f, 1f) * 16f; sO = 0.6f; sS = 1.14f
                if (s.sent && !cart) lidA = -150f
            }
            ObjState.OPEN -> if (s.inspect) {
                // The case opens and steps back, low and out of the way; a cartridge comes forward, facing the viewer.
                if (cart) { ptz = h * INSPECT_CART_Z; pty = -h * INSPECT_LIFT }
                // Milou r: the case stays on the top screen; only its medium comes down here, so the case is far out
                // of sight below.
                else { ptz = -max(h * INSPECT_BACK, w * 2f); pty = CASE_GONE; lidA = -150f }
                // No shadow: the object moves off the platter (which keeps its size under the zoom), where it would hang
                // in the air.
                sO = 0f; sS = 1.4f
            } else {
                if (cart) { ptz = h * 0.3f; pty = -h * 0.1f; prx = -7f; pry = 360f - 16f }
                else { ptx = w * 0.42f; ptz = h * 0.16f; pty = -h * 0.02f; prx = -3f; pry = -16f; lidA = -150f }
                sO = 0.35f; sS = 1.3f
            }
            ObjState.SHELF -> pry = s.shelfYaw
        }
        if (!(s.inspect && s.state == ObjState.OPEN)) pry += s.turn
        var m = floatArrayOf(0f, 0f, 0f, 0f, 0f)
        val restingFloppy = format.kind == ObjectKind.BOX && !s.turnable && !s.inspect && !s.sent &&
            s.progress == null && !s.queued && s.spin != true
        if (!cart) {
            val r = medRest()
            m = floatArrayOf(r[0], r[1], r[2], 0f, 0f)
            if (s.state == ObjState.OPEN && s.inspect) {
                // Out in front of the case, over the object's own centre where it stood (undo the pose's step back),
                // lifted clear of the platter it stood on. Milou r: a disc at the middle of the bottom screen whatever
                // its case's height (a tall case had put it near the top), [INSPECT_DISC_UP] over the object's base.
                val up = if (format.medium == MediumKind.DISC) h / 2f - INSPECT_DISC_UP else -h * INSPECT_LIFT
                m = floatArrayOf(-ptx, -pty + up, -ptz + h * INSPECT_FRONT, 0f, 0f)
            } else if ((s.state == ObjState.OPEN || s.sent) && !restingFloppy) {
                val dl = s.progress != null
                m = when (format.medium) {
                    // A CD in a jewel case nearly fills its width: it rises rather than out to the side.
                    MediumKind.DISC -> {
                        val jewel = format.kind == ObjectKind.JEWEL
                        val up = if (jewel) h * 0.3f else h * 0.2f
                        floatArrayOf(if (jewel) w * 0.07f else w * 0.2f, -up, d / 2 + h * 0.12f, DISC_RX, DISC_RY)
                    }
                    MediumKind.UMD -> floatArrayOf(w * 0.12f, -h * 0.22f, d / 2 + h * 0.16f, -6f, if (dl) 196f else 16f)
                    MediumKind.CARD -> if (format.kind == ObjectKind.BOX)
                        floatArrayOf(w * 0.10f, h * 0.22f, d / 2 + h * 0.42f, -8f, 16f)
                    else if (s.zoom > 0f) floatArrayOf(w * 0.2f, -h * 0.34f, d / 2 + h * 0.4f, -10f, 20f)
                    else floatArrayOf(w * 0.02f, -h * 0.1f, d / 2 + h * 0.55f, -12f, 24f)
                    MediumKind.NONE -> m
                }
            }
        }
        var sc = 1f / mz
        if (!cart && s.state == ObjState.OPEN && s.inspect && format.medium != MediumKind.NONE) {
            sc = inspectScale() / mz
        } else if (!cart && !restingFloppy && s.state == ObjState.OPEN && s.zoom > 0f) {
            val k = when (format.medium) { MediumKind.CARD -> if (format.card == CardKind.FLOPPY) 1f else 2f; MediumKind.UMD -> 1.3f; else -> 1f }
            sc = k * s.zoom / mz
        }
        if (format.medium == MediumKind.DISC && !s.inspect && (s.state == ObjState.OPEN || s.sent)) {
            m[2] = max(m[2], flatDiscClearZ(sc) + discSwing * sc)
        }
        if (format.kind == ObjectKind.BOX && !restingFloppy && (s.state == ObjState.OPEN || s.sent)) {
            m[2] = max(m[2], d / 2 + floppyRadius * sc + 12f * px)
        }
        if (!cart && s.turnable && s.state == ObjState.OPEN && !s.inspect && turnLift > 0f) {
            // The page's medium: out of its seat as far as any turn needs, as the case opens; a turn only turns it.
            m[2] = max(m[2], medRest()[2] + turnLift * sc)
        }
        // The lifted medium's shadow on the tray floor: away from the light, softer and fainter the higher it is.
        val msh = if (cart || format.medium == MediumKind.NONE) floatArrayOf(0f, 0f, 1f, 0f) else {
            val hgt = max(0f, m[2] + d / 2 - 0.7f)
            val up = s.state == ObjState.OPEN && !s.inspect && hgt > d * 0.9f
            floatArrayOf(
                m[0] + hgt * LIGHT_X * MSH_K,
                m[1] + hgt * LIGHT_Y * MSH_K,
                mz * sc * (1 + hgt / 260f),
                if (up) (0.62f - hgt / 320f).coerceIn(0.22f, 0.55f) else 0f,
            )
        }
        return floatArrayOf(ptx, pty, ptz, prx, pry, prz, lidA, m[0], m[1], m[2], m[3], m[4], sc, sO, sS,
            msh[0], msh[1], msh[2], msh[3], s.shift, s.lift, s.lean)
    }

    /**
     * How much larger the inspected medium shows: its longer side [INSPECT_DP] across ([INSPECT_DISC_DP] for a CD or
     * DVD, as large as a cartridge shows; a GameCube's smaller disc as it was), never smaller than it is.
     */
    fun inspectScale(): Float {
        val mm = when (format.medium) {
            MediumKind.UMD -> max(KitShapes.UMD_W, KitShapes.UMD_H)
            MediumKind.CARD -> (format.card ?: CardKind.DS).let { max(it.w, it.h) }
            else -> format.mediumMm
        }
        return if (mm <= 0f) 1f else max(1f, inspectDp(format.medium, mm) / (mm * px))
    }

    /** d-kit.js `medRest()`: where the medium sits in the closed case (dp from the case centre, CSS axes). */
    fun medRest(): FloatArray = when (format.medium) {
        MediumKind.DISC -> floatArrayOf(discSeatX, 0f, -d / 2 + 1.9f)
        MediumKind.UMD -> floatArrayOf(3f * px, 0f, -d / 2 + 0.7f + max(1.2f, 2.1f * px))
        // A keep case holds its card high (the manual's slot below); a jewel case in the middle (CasePrints.floor).
        MediumKind.CARD -> if (format.kind == ObjectKind.BOX) floatArrayOf(CaseGeometry.BOX_DISK_X * px, -CaseGeometry.BOX_DISK_Y * px, floppySeatZ)
        else floatArrayOf(w * 0.2f, if (format.kind == ObjectKind.JEWEL) 0f else -h * 0.14f, -d / 2 + 0.7f + max(1f, 1.9f * px))
        MediumKind.NONE -> floatArrayOf(0f, 0f, 0f)
    }

    companion object {
        private const val MS = 1_000_000L
        const val RING_FADE_MS = 170L
        const val SPIN_TURN_NANOS = 1.5e9f
        private const val DISC_RX = -6f
        private const val DISC_RY = 16f
        private val DISC_TILT_RADIANS = Math.toRadians(kotlin.math.hypot(DISC_RX, DISC_RY).toDouble()).toFloat()

        // d-kit.js LIGHT = normalize(-0.3, -0.78, 0.55): a shadow falls -L.x / L.z right and -L.y / L.z down per dp of
        // height, times .45.
        const val LIGHT_X = 0.3f / 0.55f
        const val LIGHT_Y = 0.78f / 0.55f
        const val MSH_K = 0.45f

        /** The inspected medium's size (dp, its longer side), and how far in front of the object's place it shows (x h). */
        const val INSPECT_DP = 130f
        const val INSPECT_FRONT = 0.2f

        /** A full-size (120 mm) disc's inspected size (dp): about a cartridge's (the owner's ask). */
        const val INSPECT_DISC_DP = 165f

        /** A disc this wide (mm) or wider is full size; a GameCube's 80 mm one isn't. */
        const val FULL_DISC_MM = 100f

        /** The inspected size (dp) of a [medium] whose longer side is [mm]. */
        fun inspectDp(medium: MediumKind, mm: Float): Float =
            if (medium == MediumKind.DISC && mm >= FULL_DISC_MM) INSPECT_DISC_DP else INSPECT_DP

        /**
         * How far over the object's base an inspected disc's middle is (dp): half the box the turntable fits its
         * objects in ([com.santiifm.milou.store.stage3d.turntable.Turntable3d.FIT_H]), which the inspection's zoom
         * puts at the bottom screen's middle.
         */
        const val INSPECT_DISC_UP = 80f

        /** How far above the object's centre an inspected UMD or card floats, or a cartridge comes (x h): clear of the platter. */
        const val INSPECT_LIFT = 0.16f

        /** How far back the opened case steps while its medium is inspected (x h, at least twice its width). */
        const val INSPECT_BACK = 1.4f

        /** How far forward an inspected cartridge comes (x h). */
        const val INSPECT_CART_Z = 0.35f

        /** How far below an inspected medium its case goes (dp): out of the bottom screen's sight. */
        const val CASE_GONE = 4000f
    }
}
