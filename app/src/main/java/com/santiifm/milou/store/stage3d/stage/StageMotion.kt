package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.Glide

/**
 * How the 3D stage moves (dir-d.js `motion()` and `fades()`): [FULL] glides, swings and opens; [REDUCED] (the system's
 * reduced motion) jumps instead, with the kit's `Timing.ZERO`, but keeps the crossfades (the veil); [STILL]
 * (screenshot mode) shows every change at its final state at once, not even a fade.
 */
enum class MotionMode {
    FULL, REDUCED, STILL;

    /** 3D motion: glides, swings, the kit's timings. */
    val motion: Boolean get() = this == FULL

    /** Crossfades (the veil over a world switch, the page's backdrop). */
    val fades: Boolean get() = this != STILL

    companion object {
        fun of(reduced: Boolean, screenshots: Boolean): MotionMode = when {
            screenshots -> STILL
            reduced -> REDUCED
            else -> FULL
        }
    }
}

/** The stage's timings (ms), from dir-d.css and dir-d.js. */
object StageTimes {
    /** `.d-swing`: a world swinging in or out (tabs, search, a console's page, the room stepping back). */
    const val SWING_MS = 360L

    /** The outgoing world is gone (`.d-stage.gone`, 140 ms) before the incoming one fades in (220 ms). */
    const val VEIL_OUT_MS = 140L
    const val VEIL_IN_MS = 220L

    /** `.d-htrack`: the featured display's track; `.d-hdim`: a card going dim or lit. */
    const val HERO_MS = 330L
    const val HERO_DIM_MS = 300L

    /** `.d-pobj`: the game flying to its page; `.closing .d-pobj`: back to its shelf, after the lid has started. */
    const val PAGE_FLY_MS = 470L
    const val PAGE_BACK_MS = 400L
    const val PAGE_BACK_DELAY_MS = 100L

    /** The page's copy goes and the shelf object shows again (dir-d.js `pageClose`). */
    const val PAGE_FINISH_MS = 540L

    /** `.d-pg-bg`: the page's backdrop fading in, and out after the lid has started to close. */
    const val PAGE_BG_MS = 260L
    const val PAGE_BG_CLOSE_MS = 300L
    const val PAGE_BG_CLOSE_DELAY_MS = 120L

    /** The room stops drawing once the page covers it (dir-d.js `covT`). */
    const val COVER_MS = 520L

    /** A page whose shelf object is gone (or moved) fades out instead of landing (`.d-pstage.lost`). */
    const val PAGE_LOST_MS = 170L

    /** A page closed with nothing to land on (reduced motion, or no shelf object): it fades. */
    const val PAGE_FADE_MS = 400L
}

/**
 * The glides of the shelves (dir-d.js `glide()` on `.d-track` and `.d-cam`): 240 ms for a track and 270 ms for the
 * camera, 150 and 190 ms while the D-pad is held ([fast]); a track trails its target by at most about one object, the
 * camera by at most 0.62 of a bay. Without [MotionMode.motion] they jump.
 */
object StageGlides {
    fun trackMs(fast: Boolean): Long = if (fast) Glide.TRACK_FAST_MS else Glide.TRACK_MS

    fun cameraMs(fast: Boolean): Long = if (fast) Glide.CAMERA_FAST_MS else Glide.CAMERA_MS

    /** A track's lag cap: the focused object's width, a gap and a little more (none when nothing is focused). */
    fun trackLag(focusedW: Float?): Float = focusedW?.let { SceneLayout.trackLag(it) } ?: 0f

    const val CAMERA_LAG = SceneLayout.CAMERA_LAG

    /** Sends [g] to [target] at [nowNanos]: a glide of [durMs] trailing by at most [lag], or a jump. */
    fun retarget(g: Glide, target: Float, nowNanos: Long, durMs: Long, lag: Float, mode: MotionMode) {
        if (mode.motion) g.set(target, nowNanos, durMs, lag) else g.snap(target)
    }
}
