package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.stage3d.ObjectKind
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.PrintKey
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.kit.BackFacts

/**
 * The turntable's prints: the big tier (sharp at the x1.9 zoom), every side's without waiting for the first turn, as
 * the turntable shows every side (d-kit.js tier 2). The back is keyed by what it prints, so facts that come in
 * after it was drawn (the media index) draw it again; the others are the game's, shared with its other objects. Pure.
 */
object TurntablePrints {
    /** [com.santiifm.milou.store.stage3d.PrintLayout.pxPerDp]'s big tier. */
    const val TIER = 1

    /**
     * The prints [game]'s object shows: the front ones, and with [full] every side's ([grey]: their grey copies too,
     * while it downloads or is queued).
     */
    fun keys(game: TurntableGame, full: Boolean = true, grey: Boolean = false): List<PrintKey> =
        ObjectPrints.keys(game.id, game.format, TIER, full = full, grey = grey).map {
            if (it.kind == PrintKind.BACK) back(game) else ObjectPrints.withNoteFacts(it, game.facts)
        }

    /** The grey copies, for a download that starts ([com.santiifm.milou.store.stage3d.KitObject3d.onNeedGrey]). */
    fun greyKeys(game: TurntableGame, full: Boolean): List<PrintKey> = ObjectPrints.greyKeys(game.id, game.format, TIER, full)

    /** The back print of [game] with its facts. */
    fun back(game: TurntableGame): PrintKey = PrintKey("${game.id}#back:${factsKey(game.facts)}", PrintKind.BACK, TIER, if (game.format.kind == ObjectKind.BOX) game.format.key else "")

    /** A key for what a back prints (the same within a run of the app for the same facts). */
    fun factsKey(facts: BackFacts): String = Integer.toHexString(facts.hashCode())
}
