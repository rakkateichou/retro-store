package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.Timing

/**
 * Milou r: the cursor going from one game of a Library pile to another of the same pile. The game out stands beside
 * its pile ([com.santiifm.milou.store.stage.LibraryShelf.pull]), so the one going back and the next one coming out
 * swap the same two places; both at once, they passed through each other, and one going back under the games over
 * it passes through them. While the outgoing case lies back on top, the selected case slides forward at its own
 * level. Once the return finishes it stands up beside the pile. A row's own; main thread.
 */
class PileSwap {
    /** The row whose looks the row's games have, its game out. */
    private var shown: PlacedRow? = null

    /** The latest selection to stand upright once the outgoing case has landed. */
    private var due: PlacedRow? = null
    private var at = 0L

    /** Whether a row waits for its game to come out. */
    val waiting: Boolean get() = due != null

    /** The looks for this selection. During fast navigation [placeNow] seats the pile before the new pickup starts. */
    fun looks(r: PlacedRow, now: Long, motion: Boolean, placeNow: (PlacedObject, ObjLook) -> Unit): List<ObjLook> {
        val f = r.objects.getOrNull(r.focus)
        val s = shown
        val out = s?.objects?.getOrNull(s.focus)
        if (motion && f != null && f.pile >= 0 && out != null && out.pile == f.pile && out.key != f.key &&
            r.objects.any { it.key == out.key && it.pile == f.pile }) {
            if (r.fast) {
                // Both cases use the same space beside the pile. Finish the return in this frame and lift the
                // selected case from the top so even a short press gets its own pickup.
                val stack = r.objects.filter { it.pile == f.pile }
                val top = stack.maxOf { it.rest?.lift ?: it.look.lift }
                for (o in stack) placeNow(o, if (o.key == f.key) (o.rest ?: o.look).copy(lift = top) else o.look)
            } else {
                // A new target or a re-plan does not restart the outgoing case's return.
                if (due == null) at = now + WAIT_MS * MS
                if (now < at) {
                    due = r
                    return backOnTop(s, r, f.pile)
                }
            }
        }
        due = null
        shown = r
        return r.objects.map { it.look }
    }

    /** The row whose game comes out now, its wait over (once); null: none due. */
    fun due(now: Long): PlacedRow? {
        val d = due ?: return null
        if (now < at) return null
        due = null
        shown = d
        return d
    }

    /** [was]'s game out lying on top of its [pile] as [was] has it; the rest of the row as [r] has it. */
    private fun backOnTop(was: PlacedRow, r: PlacedRow, pile: Int): List<ObjLook> {
        val back = was.objects[was.focus].key
        // A pile's games are one console's, one size: the highest resting lift is its top.
        val top = r.objects.filter { it.pile == pile }.maxOf { it.rest?.lift ?: it.look.lift }
        val before = was.objects.associateBy { it.key }
        return r.objects.mapIndexed { i, o ->
            when {
                o.pile != pile -> o.look
                o.key == back -> (o.rest ?: o.look).copy(lift = top)
                else -> {
                    val level = before[o.key]?.look?.lift ?: o.rest?.lift ?: o.look.lift
                    (o.rest ?: o.look).copy(lift = level, state = if (i == r.focus) ObjState.SPINE_FOCUS else ObjState.SPINE)
                }
            }
        }
    }

    companion object {
        /** As long as the one going back takes to lie down. */
        val WAIT_MS = Timing.PILE_RETURN.tP

        private const val MS = 1_000_000L
    }
}
