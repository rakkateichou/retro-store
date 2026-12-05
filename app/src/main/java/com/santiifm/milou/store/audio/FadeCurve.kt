package com.santiifm.milou.store.audio

import com.santiifm.milou.store.StorePrefs
import kotlin.math.log10
import kotlin.math.pow

/**
 * Retro Store: the music's gains. Fades move in decibels, at an even pace, so they sound even: a linear ramp of the
 * amplitude would seem to jump at the quiet end and hang at the loud end. Below [FLOOR_DB] counts as silence (the
 * tracks are at -20 LUFS, so the floor is under -60 LUFS).
 */
object FadeCurve {
    const val FLOOR_DB = -40f

    /** [gain] (0..1, amplitude) in dB, never below [FLOOR_DB]. */
    fun toDb(gain: Float): Float = if (gain <= 0f) FLOOR_DB else (20f * log10(gain)).coerceAtLeast(FLOOR_DB)

    /** The amplitude of [db]; [FLOOR_DB] and below are silence. */
    fun fromDb(db: Float): Float = if (db <= FLOOR_DB) 0f else 10f.pow(db / 20f).coerceAtMost(1f)

    /**
     * The gain [fraction] (0..1) of the way from [from] to [to], both amplitudes. A fade starts where the last one
     * stopped (a fade-out that cuts into a fade-in starts from the level reached), and ends exactly on [to].
     */
    fun between(from: Float, to: Float, fraction: Float): Float = when {
        fraction <= 0f -> from
        fraction >= 1f -> to
        else -> fromDb(toDb(from) + (toDb(to) - toDb(from)) * fraction)
    }

    /**
     * The player's volume for the 0..10 music volume setting: the square of the step (7 is about -6 dB, 3 about
     * -21 dB, 1 is -40 dB), nearer to how loudness is heard than a straight line. 0 is silent.
     */
    fun userGain(step: Int): Float {
        val s = step.coerceIn(0, StorePrefs.MUSIC_VOLUME_MAX) / StorePrefs.MUSIC_VOLUME_MAX.toFloat()
        return s * s
    }
}
