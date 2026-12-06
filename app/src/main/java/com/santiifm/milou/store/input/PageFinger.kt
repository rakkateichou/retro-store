package com.santiifm.milou.store.input

/**
 * Milou r: a finger on the top screen's open game, from the page ([com.santiifm.milou.store.ui.top.GamePageView]) to
 * what turns it ([com.santiifm.milou.store.stage3d.stage.PageStage3d]), as the right stick is ([RightStick]). Positions
 * in dp, times in ms. Main thread only.
 */
object PageFinger {
    interface Target {
        fun down(x: Float, y: Float, timeMs: Long)
        fun move(x: Float, y: Float, timeMs: Long)

        /** Lifted at [timeMs], or taken away (null). */
        fun up(timeMs: Long?)
    }

    private var target: Target? = null

    /** [t] is told of the finger until the returned function is called. */
    fun attach(t: Target): () -> Unit {
        target = t
        return { if (target === t) target = null }
    }

    fun down(x: Float, y: Float, timeMs: Long) { target?.down(x, y, timeMs) }
    fun move(x: Float, y: Float, timeMs: Long) { target?.move(x, y, timeMs) }
    fun up(timeMs: Long?) { target?.up(timeMs) }
}
