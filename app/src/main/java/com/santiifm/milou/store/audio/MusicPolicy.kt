package com.santiifm.milou.store.audio

import com.santiifm.milou.store.StorePrefs

/**
 * Retro Store: when the store's music plays, as a plain state machine (no Android objects). [StoreMusicHost] feeds it
 * the activity's lifecycle and the screen, [StoreMusic] the settings, the trailers and the player's own pauses.
 *
 * It plays only while all of these hold: the music is [enabled], its [volume] is above 0, the store is [started], the
 * screen is on, no trailer is playing with sound, and it hasn't [yielded] to another app.
 */
class MusicPolicy {
    var enabled = true
    var volume = StorePrefs.MUSIC_VOLUME_DEFAULT
    var started = false
        private set
    var screenOn = true
    /** Trailers playing with sound now: the music waits for the last one to end. */
    var trailers = 0
        private set
    /** Another app was playing, or took the sound: silent until the store next comes to the front. */
    var yielded = false
        private set

    /** Stopped for a recreation (the activity moved to another screen, or its configuration changed). */
    private var recreating = false

    val shouldPlay: Boolean
        get() = enabled && volume > 0 && started && screenOn && trailers == 0 && !yielded

    /**
     * The store came to the front. Silent if [otherAppPlaying] (music, a game, an emulator), until the next start;
     * after a recreation the music has carried on, so whatever is playing is the store's own.
     */
    fun onStart(otherAppPlaying: Boolean) {
        started = true
        if (recreating) {
            recreating = false
            return
        }
        yielded = otherAppPlaying
    }

    /** The store left the front, unless it is only being recreated: then the music carries on through it. */
    fun onStop(changingConfigurations: Boolean) {
        if (changingConfigurations) {
            recreating = true
            return
        }
        recreating = false
        started = false
    }

    /**
     * What was playing when the store came to the front went quiet soon after ([StoreMusicHost.START_GRACE_MS]):
     * a launcher's own menu music pausing as the store opens (Cocoon pauses its music a moment before the store
     * starts, and Android still reports it as playing for a while), not an app the owner is listening to.
     */
    fun otherAppStopped() {
        if (started) yielded = false
    }

    fun trailerStarted() {
        trailers++
    }

    fun trailerEnded() {
        if (trailers > 0) trailers--
    }

    /**
     * The player stopped by itself: another app took the audio focus for good, or the headphones were unplugged.
     * Counts only while the store is in front and no trailer holds the music down (a trailer taking the focus from
     * the paused music isn't another app).
     */
    fun onPlayerGaveWay() {
        if (started && trailers == 0) yielded = true
    }
}
