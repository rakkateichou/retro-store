package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.StageScene

/**
 * A game page over the room (dir-d.js `covT`): the room stops drawing under it. The page covers the room, not one of
 * its worlds: a world the room switches to while the page is open is covered too, and when the page closes every
 * world shows again, the one in view and those kept built (a tab changed under the page used to leave its world
 * covered, an empty top screen when it came back). [Room3d] asks it, so the rule is tested without Filament.
 */
class RoomCover {
    /** The world in view. */
    var inView: String? = null
        private set

    var covered = false
        private set

    /** The room shows the world [key] now. */
    fun switchTo(key: String) {
        inView = key
    }

    /** The page covers the room ([on]) or no longer; false when that is how it was. */
    fun cover(on: Boolean): Boolean {
        if (covered == on) return false
        covered = on
        return true
    }

    /** Whether the world [key] shows when it is in view: not while a page covers the room. */
    @Suppress("UNUSED_PARAMETER")
    fun shows(key: String): Boolean = !covered
}

/**
 * Whether the top screen is held ([com.santiifm.milou.store.stage3d.FrameClock.hold]: neither advanced nor drawn, no
 * frames asked for): while something opaque covers it (the settings page, a game's media viewer) and while the
 * activity isn't started. In the background the state no longer reaches the stage, so a case spinning for a download
 * would otherwise tick the clock every vsync until the store came back.
 */
class StageHold {
    private var target: ((Boolean) -> Unit)? = null

    var covered = false
        set(value) { field = value; apply() }

    var started = true
        set(value) { field = value; apply() }

    val held: Boolean get() = covered || !started

    /** Holds or lets go with [hold], now and at every change. */
    fun attach(hold: (Boolean) -> Unit) {
        target = hold
        apply()
    }

    private fun apply() {
        target?.invoke(held)
    }
}

/**
 * The scene the stage last applied. The scene is made again for every state, and most states change nothing it shows
 * (a download's progress elsewhere, the media strip's cursor): an equal scene isn't applied again, so the room isn't
 * planned and nothing is drawn for it.
 */
class SceneGate {
    private var applied: Pair<StageScene, MotionMode>? = null

    /** Whether [scene] in [mode] is to be applied: false when it is the one applied last. */
    fun admits(scene: StageScene, mode: MotionMode): Boolean {
        val next = scene to mode
        if (next == applied) return false
        applied = next
        return true
    }

    /** The next scene is applied whatever it is (a new room). */
    fun reset() {
        applied = null
    }
}
