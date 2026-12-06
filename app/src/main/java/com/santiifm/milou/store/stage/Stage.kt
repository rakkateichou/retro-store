package com.santiifm.milou.store.stage

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.santiifm.milou.store.state.TapTarget

/**
 * The top screen's moving part: the shelves, the featured display, the objects. The chrome (header, page text, Get)
 * is Compose over it. [FlatStage] draws cover tiles on shelves in Compose; the 3D stage (Filament) implements the same
 * interface later and falls back to [FlatStage] if it can't start.
 *
 * A renderer draws [StageScene]s as they come and glides from the one before (a new one retargets the glides, so
 * input never waits for an animation). Taps on objects come back as [TapTarget]s.
 */
interface Stage {
    @Composable
    fun Content(scene: StageScene, onTap: (TapTarget) -> Unit, modifier: Modifier)

    /** Whether it draws the open game page's object itself: the page's Compose layer then leaves its own out. */
    val drawsPage: Boolean get() = false

    /** Jump instead of gliding. */
    fun setReducedMotion(on: Boolean)

    /** Milou r: [onPull] hears of a game pulled down with a finger (the 3D stage's; the flat one has none). */
    fun pulls(onPull: (TapTarget) -> Unit) {}

    /** The renderer's resources go (the activity is finishing). */
    fun release()
}
