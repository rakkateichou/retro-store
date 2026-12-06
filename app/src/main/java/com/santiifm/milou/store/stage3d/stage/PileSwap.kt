package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.Timing

/**
 * Milou r: the cursor going from one game of a Library pile to another of the same pile. The game out stands beside
 * its pile ([com.santiifm.milou.store.stage.LibraryShelf.pull]), so the one going back and the next one coming out
 * swap the same two places; both at once, they passed through each other, and one going back under the games over
 * it passes through them. So the one out lies back down on top of the pile first, the rest of the pile as it is, and
 * the next comes out [WAIT_MS] later, the pile settling as the plan has it. A row's own; main thread.
 */
class PileSwap {
    /** The row whose looks the row's games have, its game out. */
    private var shown: PlacedRow? = null

    /** While waiting: the row the game going back was out in. */
    private var from: PlacedRow? = null
    private var due: PlacedRow? = null
    private var at = 0L

    /** Whether a row waits for its game to come out. */
    val waiting: Boolean get() = due != null

    /** The looks [r]'s objects take at [now] ([motion]: the stage moves; else no wait). */
    fun looks(r: PlacedRow, now: Long, motion: Boolean): List<ObjLook> {
        val f = r.objects.getOrNull(r.focus)
        val pile = f?.pile ?: -1
        val still = due?.let { d -> now < at && d.objects.getOrNull(d.focus)?.key == f?.key } == true
        val s = shown
        val out = s?.objects?.getOrNull(s.focus)
        val swap = !still && motion && pile >= 0 && out != null && out.pile == pile && out.key != f?.key
        if (swap) {
            from = s
            at = now + WAIT_MS * MS
        }
        val was = from
        if ((swap || still) && was != null) {
            due = r
            return backOnTop(was, r, pile)
        }
        due = null
        from = null
        shown = r
        return r.objects.map { it.look }
    }

    /** The row whose game comes out now, its wait over (once); null: none due. */
    fun due(now: Long): PlacedRow? {
        val d = due ?: return null
        if (now < at) return null
        due = null
        from = null
        shown = d
        return d
    }

    /** [was]'s game out lying on top of its [pile] as [was] has it; the rest of the row as [r] has it. */
    private fun backOnTop(was: PlacedRow, r: PlacedRow, pile: Int): List<ObjLook> {
        val back = was.objects[was.focus].key
        // A pile's games are one console's, one size: the highest resting lift is its top.
        val top = r.objects.filter { it.pile == pile }.maxOf { it.rest?.lift ?: it.look.lift }
        val before = was.objects.associateBy { it.key }
        return r.objects.map { o ->
            when {
                o.pile != pile -> o.look
                o.key == back -> (o.rest ?: o.look).copy(lift = top)
                else -> before[o.key]?.look ?: o.rest ?: o.look
            }
        }
    }

    companion object {
        /** As long as the one going back takes to lie down. */
        val WAIT_MS = Timing.MOVE.tP

        private const val MS = 1_000_000L
    }
}
