package com.santiifm.milou.store.stage3d.turntable

import android.content.Context
import android.view.View
import com.santiifm.milou.store.stage3d.Orient

/**
 * What draws the turntable: [Turntable3d] on the device (Filament, on the bottom screen's window). Main thread only.
 * JVM tests use a fake: Filament never loads there.
 */
interface TurntableRenderer {
    /**
     * The view it draws into. Its scene is [RES] times the turntable's size (dp), so the host lays it out that large
     * and scales it down: zoomed x1.9 it is still drawn pixel for pixel.
     */
    val view: View

    /**
     * Shows [game] turned [turn] degrees: at once ([instant]: a finger turns it) or with the kit's motion. Another
     * game swings in. [reduced]: no motion at all. [inspect]: the game is inspected ([TurntableGame.look]), its
     * medium (a cartridge itself) turned [orient] by the finger; null: it stands on the platter.
     */
    fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean, inspect: Orient? = null)

    /**
     * The platter at [scale] of its size: the host keeps it at one over the view's zoom, frame by frame, so the
     * platter shows the same size whatever the zoom (zoomed with the view it would fill the screen under the game).
     */
    fun platter(scale: Float) {}

    /** Gives back everything it holds (the view goes with the host). */
    fun release()

    fun interface Factory {
        /** A renderer for a window of [context]'s display; throws when it can't start (no 3D: the host shows the box art). */
        fun create(context: Context): TurntableRenderer
    }

    companion object {
        /** How much larger than the turntable the renderer draws: the largest zoom, [TurntableZoom.SIDE]. */
        const val RES = TurntableZoom.SIDE
    }
}
