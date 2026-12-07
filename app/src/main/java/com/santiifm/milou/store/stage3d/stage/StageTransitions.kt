package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.CssStage
import com.santiifm.milou.store.stage3d.CubicBezier
import com.santiifm.milou.store.stage3d.Ease
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.P2
import com.santiifm.milou.store.stage3d.RigPose
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * dir-d.js `SWING`: where a world swings in from or out to (CSS `translate3d(...) rotateX/Y(...)` about the stage's
 * middle), and [BACK], the room stepping back behind a game page. CSS units: y down.
 */
enum class Swing(val tx: Float, val ty: Float, val tz: Float, val rx: Float, val ry: Float) {
    L(-620f, 0f, -280f, 0f, 34f),
    R(620f, 0f, -280f, 0f, -34f),
    U(0f, -400f, -240f, -24f, 0f),
    D(0f, 400f, -240f, 20f, 0f),
    BACK(0f, 20f, -120f, 0f, 0f);

    /**
     * The world transform [k] of the way to this pose (0: at rest, 1: there), as a CSS transition between it and
     * `none` interpolates it: each function's arguments times [k].
     */
    fun matrix(k: Float, out: Mat4 = Mat4()): Mat4 {
        out.identity()
        if (k == 0f) return out
        val cx = SceneLayout.W / 2
        val cy = SceneLayout.H / 2
        // CSS to world: y flips, so translateY and rotateX change sign.
        return out.translate(cx, -cy, 0f).translate(tx * k, -ty * k, tz * k).rotateX(-rx * k).rotateY(ry * k).translate(-cx, cy, 0f)
    }

    companion object {
        private val ORDER = mapOf("store" to 0, "library" to 1, "downloads" to 2)

        private fun base(key: String) = key.substringBefore(':')

        /**
         * The swings of a switch from world [from] to [to] (dir-d.js `switchWorld`): (in, out). Tabs pan sideways
         * ([tabDir], or their order), Search drops in from above, a console's page slides in from the right; none for
         * the first world, or a console's page replacing another.
         */
        fun of(from: String?, to: String, tabDir: Int): Pair<Swing?, Swing?> {
            if (from == null) return null to null
            val a = base(from)
            val b = base(to)
            return when {
                a == b -> null to null
                b == "search" -> U to D
                a == "search" -> if (b == "console") R to L else D to U
                b == "console" -> R to L
                a == "console" -> L to R
                else -> {
                    val dir = if (tabDir != 0) tabDir else ((ORDER[b] ?: 0) - (ORDER[a] ?: 0)).sign.takeIf { it != 0 } ?: 1
                    if (dir > 0) R to L else L to R
                }
            }
        }
    }
}

/**
 * A world switch's timeline (dir-d.js `World.enter` / `leave`, dir-d.css `.d-stage` fades): the outgoing world swings
 * out and is gone (under the veil) after [StageTimes.VEIL_OUT_MS]; the incoming one swings in from [swingIn] over
 * [StageTimes.SWING_MS] and shows as the veil lifts over [StageTimes.VEIL_IN_MS]. The two never show through each
 * other. Reduced motion keeps the veil and drops the swings; screenshot mode switches at once.
 */
class WorldSwitch(
    val mode: MotionMode,
    private val t0: Long,
    val swingIn: Swing?,
    val swingOut: Swing?,
    /** Where the veil is when this switch starts (a switch that interrupts another). */
    veilAtStart: Float = 0f,
) {
    // A switch that starts under a veil already part-way up picks it up from there.
    private val shift = (veilAtStart.coerceIn(0f, 1f) * StageTimes.VEIL_OUT_MS * MS).toLong()

    private fun ms(now: Long): Float = (max(now, t0) - t0 + shift) / MS.toFloat()

    private fun swingMs(now: Long): Float = (max(now, t0) - t0) / MS.toFloat()

    /** The veil over the room: 0 clear, 1 black. */
    fun veil(now: Long): Float {
        if (!mode.fades) return 0f
        val t = ms(now)
        val out = StageTimes.VEIL_OUT_MS.toFloat()
        val inn = StageTimes.VEIL_IN_MS.toFloat()
        return when {
            t < out -> Ease.CSS_EASE.at(t / out)
            t < out + inn -> 1f - Ease.CSS_EASE.at((t - out) / inn)
            else -> 0f
        }
    }

    /** Whether the incoming world is drawn (the outgoing one is not, from the same moment). */
    fun incomingShows(now: Long): Boolean = !mode.fades || ms(now) >= StageTimes.VEIL_OUT_MS

    /** How far the incoming world still is from rest: 1 at the start, 0 at rest. */
    fun inK(now: Long): Float =
        if (!mode.motion || swingIn == null) 0f else 1f - Ease.SWING.at(swingMs(now) / StageTimes.SWING_MS)

    /** How far the outgoing world has swung out: 0 at the start, 1 there. */
    fun outK(now: Long): Float =
        if (!mode.motion || swingOut == null) 0f else Ease.SWING.at(swingMs(now) / StageTimes.SWING_MS)

    fun done(now: Long): Boolean =
        !mode.fades && !mode.motion ||
            ms(now) >= StageTimes.VEIL_OUT_MS + StageTimes.VEIL_IN_MS && (!mode.motion || swingMs(now) >= StageTimes.SWING_MS)

    private companion object {
        const val MS = 1_000_000L
    }
}

/**
 * The game page's stage (dir-d.js `pageOpen`): where the game stands ([place], CSS dp: its middle), and the page's own
 * camera (dir-d.css `.d-pstage`: perspective 1000, origin 30 dp right of and 70 dp above it).
 */
object PageLayout {
    /** An open case needs about 1.1 W left of its middle (the lid) and 1 W right (the tray); a cartridge stands still. */
    fun place(cart: Boolean, w: Float, h: Float): P2 =
        if (cart) P2(214f, 276f) else P2((26f + 1.08f * w).roundToInt().toFloat(), (392f - h / 2).roundToInt().toFloat())

    fun stage(width: Float, height: Float, place: P2): CssStage =
        CssStage(width, height, 1000f, (place.x + 30f) / width, (place.y - 70f) / height)

    /**
     * The shear that takes a world point seen by the [room]'s camera to the point the [page]'s camera sees in the same
     * place on screen (both with the same perspective): x' = x - (ox_room - ox_page) z / p, likewise y. Exact for
     * every depth, so an object laid over through it shows exactly where it was.
     */
    fun shear(room: CssStage, page: CssStage): Mat4 {
        val p = room.perspective
        val ax = -(room.ox - page.ox) / p
        val ay = (room.oy - page.oy) / p // world y is CSS y flipped
        val m = Mat4()
        m.m[8] = ax
        m.m[9] = ay
        return m
    }

    /** Park prior covers below the header, to the left of the page text. */
    fun behind(place: P2, steps: Int): Mat4 {
        val k = (steps - 1).coerceIn(0, 2)
        val scale = .64f - .09f * k
        return Mat4().translate(96f - 26f * k - place.x, place.y - (161f - 24f * k), -110f - 58f * k)
            .rotateZ(5f + 3f * k).rotateY(10f).scale(scale, scale, scale)
    }

    /** Where the page's object stands, as a world transform. */
    fun placeMatrix(place: P2): Mat4 = Mat4().translate(place.x, -place.y, 0f)

    /**
     * The flight's start (dir-d.js `fit`, exact in 3D): the wrapper transform under which the page's copy, posed as
     * [copyPose] (its body in its root's frame), shows on the page's camera exactly where the shelf object shows on
     * the room's camera: its body at [shelfPose] in the room's world, [k] times the copy's size (the two are built at
     * different scales). The flight then takes the wrapper to identity.
     */
    fun fit(room: CssStage, page: CssStage, place: P2, shelfPose: Mat4, k: Float, copyPose: Mat4): Mat4? {
        val inv = copyPose.inverted() ?: return null
        val placeInv = placeMatrix(place).inverted() ?: return null
        return placeInv * shear(room, page) * shelfPose * Mat4().scale(k, k, k) * inv
    }

    /**
     * Milou r: the flight's start for a game handed up from the bottom screen ([com.santiifm.milou.store.input.HandUp]):
     * just below the bottom edge of a [widthDp] x [heightDp] screen of [mmPerDp], on the line from where it crossed
     * that edge ([mmX] millimetres right of the screen's middle; the bottom screen is under the top one's) to [place],
     * so it comes on along the line it left the bottom screen on; as wide as the tile was ([wMm]), for a copy [w] x [h]
     * dp standing at [place].
     */
    fun handUpStart(mmX: Float, wMm: Float, mmPerDp: Float, w: Float, h: Float, place: P2, widthDp: Float, heightDp: Float): Mat4 {
        val k = (wMm / mmPerDp / w).coerceIn(0.25f, 1.2f)
        val edge = widthDp / 2f + mmX / mmPerDp
        val below = h * k / 2f + HAND_UP_BELOW
        val up = heightDp - place.y
        val slope = if (up < 1f) 0f else (place.x - edge) / up
        val x = edge - slope * below
        val y = heightDp + below
        return Mat4().translate(x - place.x, -(y - place.y), 0f).scale(k, k, k)
    }

    /** How far below the screen's bottom edge a handed-up game starts (dp). */
    const val HAND_UP_BELOW = 16f

    /** An object's pose ([RigPose]) as the transform [com.santiifm.milou.store.stage3d.KitObject3d] puts on it. */
    fun poseMatrix(p: RigPose, out: Mat4 = Mat4()): Mat4 =
        out.identity().translate(p.tx, -p.ty + p.lift, p.tz).rotateZ(-p.lean).rotateX(-p.rx).rotateY(p.ry).rotateZ(-p.rz)
}

/**
 * The page's object flying between its shelf and its page: a wrapper transform that eases from where it is now to a
 * new target (a CSS transition on `.d-pobj`), so a B during the open, or an A during the close, turns it round
 * without a jump.
 */
class PageFlight(initial: Mat4 = Mat4()) {
    private var from = Mat4().set(initial)
    private var to = Mat4().set(initial)
    private var t0 = 0L
    private var dur = 0L
    private var delay = 0L
    private var ease: CubicBezier = Ease.LINEAR

    val target: Mat4 get() = to

    /** Flies to [target] from where it is at [nowNanos], over [durMs] after [delayMs]; 0 ms jumps. */
    fun set(target: Mat4, nowNanos: Long, durMs: Long, delayMs: Long = 0, easing: CubicBezier = OPEN) {
        from = value(nowNanos)
        to = Mat4().set(target)
        t0 = nowNanos
        dur = durMs * MS
        delay = if (durMs == 0L) 0L else delayMs * MS
        ease = easing
    }

    /**
     * Moves the end of the running flight to [target] without restarting it: where the flight is at each moment
     * follows the moving target, and it ends exactly on it (the room under a landing copy moves meanwhile).
     */
    fun retarget(target: Mat4) {
        to = Mat4().set(target)
    }

    fun snap(target: Mat4) {
        from = Mat4().set(target)
        to = Mat4().set(target)
        dur = 0
        delay = 0
    }

    fun value(nowNanos: Long): Mat4 {
        val e = max(nowNanos, t0) - t0 - delay
        if (dur == 0L || e >= dur) return Mat4().set(to)
        if (e <= 0) return Mat4().set(from)
        return lerpMat(from, to, ease.at(e.toFloat() / dur))
    }

    fun running(nowNanos: Long): Boolean = dur != 0L && max(nowNanos, t0) < t0 + delay + dur

    companion object {
        private const val MS = 1_000_000L

        /** dir-d.css `.d-pobj` (to the page) and `.closing .d-pobj` (home). */
        val OPEN = CubicBezier(.25f, .8f, .25f, 1f)
        val CLOSE = CubicBezier(.42f, .05f, .28f, 1f)
    }
}

/** How the page moves under each [MotionMode] (dir-d.js `pageOpen` / `pageClose`: `motion()` flies, `fades()` fades). */
object PageMotion {
    fun openMs(mode: MotionMode): Long = if (mode.motion) StageTimes.PAGE_FLY_MS else 0L

    fun closeMs(mode: MotionMode): Long = if (mode.motion) StageTimes.PAGE_BACK_MS else 0L

    /** The case opens and closes with the kit's timings, or at once (`Timing.ZERO`). */
    fun rigReduced(mode: MotionMode): Boolean = !mode.motion

    /** The backdrop fading in, and out. */
    fun backdropInMs(mode: MotionMode): Long = if (mode.fades) StageTimes.PAGE_BG_MS else 0L

    fun backdropOutMs(mode: MotionMode): Long = if (mode.fades) StageTimes.PAGE_BG_CLOSE_MS else 0L

    /** When the copy goes after a close: once it has landed, after a fade, or at once. */
    fun finishMs(mode: MotionMode, landing: Boolean): Long = when {
        mode.motion && landing -> StageTimes.PAGE_FINISH_MS
        mode.fades -> StageTimes.PAGE_FADE_MS
        else -> 0L
    }

    /** The room steps back behind the page, or doesn't move. */
    fun stepBack(mode: MotionMode): Boolean = mode.motion

    /** When the room stops drawing behind the page. */
    fun coverMs(mode: MotionMode): Long = if (mode.fades) StageTimes.COVER_MS else 0L
}

/**
 * A value fading between two levels (a CSS `transition` on opacity: the page's backdrop, the room stepping back): from
 * where it is now to a new target over a duration after a delay, on [ease]; 0 ms jumps.
 */
class Fade(initial: Float = 0f) {
    private var from = initial
    private var to = initial
    private var t0 = 0L
    private var dur = 0L
    private var delay = 0L
    private var ease: CubicBezier = Ease.CSS_EASE

    val target: Float get() = to

    fun set(target: Float, nowNanos: Long, durMs: Long, delayMs: Long = 0, easing: CubicBezier = Ease.CSS_EASE) {
        from = value(nowNanos)
        to = target
        t0 = nowNanos
        dur = durMs * MS
        delay = if (durMs == 0L) 0L else delayMs * MS
        ease = easing
    }

    fun value(nowNanos: Long): Float {
        val e = max(nowNanos, t0) - t0 - delay
        if (dur == 0L || e >= dur) return to
        if (e <= 0) return from
        return from + (to - from) * ease.at(e.toFloat() / dur)
    }

    fun running(nowNanos: Long): Boolean = dur != 0L && max(nowNanos, t0) < t0 + delay + dur

    private companion object {
        const val MS = 1_000_000L
    }
}
