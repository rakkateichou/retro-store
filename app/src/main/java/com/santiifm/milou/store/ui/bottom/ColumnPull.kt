package com.santiifm.milou.store.ui.bottom

import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage3d.MediumKind
import com.santiifm.milou.store.stage3d.ObjectKind

/**
 * Milou r: the media column pulled down from its top, as a list is pulled to refresh: past [ARM_DP] the game's medium
 * is sent down to be looked at ([com.santiifm.milou.store.state.StoreInput.Inspect]), as a pull on the top screen's
 * game does. The finger's travel counts for [RESIST] of it, up to [MAX_DP]; over the pull the medium's little picture
 * grows and turns ([PullMedium]). Pure; distances in dp.
 */
object ColumnPull {
    /** The column pulled [pull] dp moves [dy] dp more with the finger (up is less): how far it is pulled now. */
    fun drag(pull: Float, dy: Float): Float = (pull + dy * RESIST).coerceIn(0f, MAX_DP)

    /** Whether letting go now sends the medium down. */
    fun armed(pull: Float): Boolean = pull >= ARM_DP

    /** How far toward [ARM_DP] it is, 0..1: the picture's size. */
    fun fraction(pull: Float): Float = (pull / ARM_DP).coerceIn(0f, 1f)

    /** The picture's turn, degrees: it spins as the finger pulls. */
    fun turn(pull: Float): Float = pull * TURN_PER_DP

    /** The picture of what the game's on: its disc, its cartridge, its card. */
    fun medium(consoleId: String): PullMedium {
        val f = ObjectFormat.of(consoleId)
        return when {
            f.kind == ObjectKind.CART -> PullMedium.CART
            f.medium == MediumKind.DISC || f.medium == MediumKind.UMD -> PullMedium.DISC
            else -> PullMedium.CARD
        }
    }

    const val ARM_DP = 84f
    const val MAX_DP = 128f
    const val RESIST = 0.5f
    const val TURN_PER_DP = 4.2f
}

/** The little medium the column's pull shows. */
enum class PullMedium { DISC, CART, CARD }
