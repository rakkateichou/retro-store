package com.santiifm.milou.store.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Retro Store: the store's background music. Applies [MusicPolicy] to a [MusicPlayer] with fades: in over 1.5 s when
 * the store comes to the front (and after a trailer, 0.8 s after it ends), out over 250 ms when it leaves, 400 ms
 * for a trailer, at once when the screen goes off or another app takes the sound. Silent, it lets go of the audio
 * focus; switched off, of the player too.
 *
 * Lives as long as the store activity, across recreations ([StoreMusicHost] keeps it in a ViewModel), on the main
 * thread: [scope] runs the fades on it, [now] is its clock in ms. [outroScope] runs the last fade after [release],
 * when [scope] may be gone with the store. [newPlayer] makes the player when it's first needed, given what to call
 * when the player stops by itself.
 */
class StoreMusic(
    musicOn: StateFlow<Boolean>,
    musicVolume: StateFlow<Int>,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val outroScope: CoroutineScope = scope,
    private val newPlayer: (onGaveWay: () -> Unit) -> MusicPlayer,
) {
    private val policy = MusicPolicy().apply {
        enabled = musicOn.value
        volume = musicVolume.value
    }

    private var player: MusicPlayer? = null

    /** Started and not stopped since: playing, or fading in or out. */
    var playerActive = false
        private set

    /** Where the music is going: on (playing or fading in) or off (silent or fading out). */
    private var heading = false
    private var fade = 0f
    private var job: Job? = null
    private var released = false

    init {
        scope.launch { musicOn.collect { setEnabled(it) } }
        scope.launch { musicVolume.collect { setVolume(it) } }
    }

    fun onStart(otherAppPlaying: Boolean, screenOn: Boolean) {
        policy.screenOn = screenOn
        policy.onStart(otherAppPlaying)
        apply()
    }

    /** Silent because another app was playing when the store came to the front ([MusicPolicy.yielded]). */
    val yielded: Boolean get() = policy.yielded

    /** The other app's music went quiet right after the store came to the front: the store's music plays after all. */
    fun onOtherAppStopped() {
        policy.otherAppStopped()
        apply()
    }

    fun onStop(changingConfigurations: Boolean) {
        policy.onStop(changingConfigurations)
        apply(fadeOutMs = LEAVE_FADE_MS)
    }

    fun onScreen(on: Boolean) {
        policy.screenOn = on
        apply(fadeOutMs = 0)
    }

    /**
     * A trailer plays with sound: the music fades out until it ends, and with several, until the last ends. Call
     * [TrailerHold.end] when it ends, is muted or its page closes; once is enough, more do nothing.
     */
    fun trailerSound(): TrailerHold {
        policy.trailerStarted()
        apply(fadeOutMs = TRAILER_FADE_MS)
        return TrailerHold {
            policy.trailerEnded()
            apply(resumeDelayMs = AFTER_TRAILER_MS)
        }
    }

    /**
     * The activity is gone for good: the player goes, and nothing plays again. Leaving with B or Back stops the
     * activity (the leave fade starts) and destroys it straight after: while the music can still be heard, it fades
     * out over [LEAVE_FADE_MS] on [outroScope] first, rather than being cut.
     */
    fun release() {
        released = true
        job?.cancel()
        heading = false
        if (player != null && playerActive && fade > 0f) {
            job = outroScope.launch {
                ramp(0f, LEAVE_FADE_MS)
                releasePlayer()
            }
        } else {
            releasePlayer()
        }
    }

    private fun setEnabled(on: Boolean) {
        if (policy.enabled == on) return
        policy.enabled = on
        apply(fadeOutMs = LEAVE_FADE_MS)
    }

    private fun setVolume(step: Int) {
        if (policy.volume == step) return
        policy.volume = step
        apply(fadeOutMs = LEAVE_FADE_MS)
    }

    private fun gaveWay() {
        policy.onPlayerGaveWay()
        apply(fadeOutMs = 0)
    }

    /** Moves the player toward what the policy wants now. */
    private fun apply(fadeOutMs: Long = LEAVE_FADE_MS, resumeDelayMs: Long = 0) {
        if (released) return
        val want = policy.shouldPlay
        if (want == heading) {
            updateVolume()
            if (!want && !playerActive && !policy.enabled) releasePlayer()
            return
        }
        heading = want
        job?.cancel()
        job = scope.launch {
            if (want) {
                if (!playerActive) {
                    if (resumeDelayMs > 0) delay(resumeDelayMs)
                    val p = player ?: newPlayer(::gaveWay).also { player = it }
                    fade = 0f
                    updateVolume()
                    p.start()
                    playerActive = true
                }
                ramp(1f, FADE_IN_MS)
            } else {
                ramp(0f, fadeOutMs)
                player?.stop()
                playerActive = false
                if (!policy.enabled) releasePlayer()
            }
        }
    }

    /** Fades from where the fade is now to [target] over [ms], a frame at a time. */
    private suspend fun ramp(target: Float, ms: Long) {
        val from = fade
        val t0 = now()
        while (true) {
            val elapsed = now() - t0
            val f = if (ms <= 0 || from == target) 1f else (elapsed.toFloat() / ms).coerceIn(0f, 1f)
            fade = FadeCurve.between(from, target, f)
            updateVolume()
            if (f >= 1f) return
            delay((ms - elapsed).coerceIn(1, FRAME_MS)) // the last frame lands on the end
        }
    }

    private fun updateVolume() {
        player?.volume = FadeCurve.userGain(policy.volume) * fade
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        playerActive = false
        fade = 0f
    }

    companion object {
        const val FADE_IN_MS = 1_500L
        const val LEAVE_FADE_MS = 250L
        const val TRAILER_FADE_MS = 400L
        const val AFTER_TRAILER_MS = 800L
        const val FRAME_MS = 16L
    }
}

/** A trailer's hold on the music, from [StoreMusic.trailerSound]. */
class TrailerHold internal constructor(private val onEnd: () -> Unit) {
    private var ended = false

    /** The trailer ended, was muted or closed: the music may come back. */
    fun end() {
        if (ended) return
        ended = true
        onEnd()
    }
}
