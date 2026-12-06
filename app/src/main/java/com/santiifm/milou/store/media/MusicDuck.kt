package com.santiifm.milou.store.media

import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.santiifm.milou.store.audio.TrailerHold
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The store's music yields to a video playing with sound ([MediaReducer.audible]): one hold on it
 * ([com.santiifm.milou.store.audio.StoreMusic.trailerSound]) from when the viewer shows the video until it ends,
 * errors, is muted, or the viewer closes or moves to a picture. The music has faded and let go of the audio focus by the
 * time the video's sound starts, so the WebView taking the focus isn't another app's. A pause keeps the hold, so the
 * music doesn't pump in and out around it; a mute lets the music come back (the video is silent then).
 */
class MusicDuck(private val hold: () -> TrailerHold) {
    private var held: TrailerHold? = null

    /** Whether a video is heard now. */
    fun audible(on: Boolean) {
        if (on && held == null) held = hold()
        if (!on) {
            held?.end()
            held = null
        }
    }

    /** Whether it holds the music now. */
    val holding: Boolean get() = held != null

    /** Follows the store's [state] until cancelled. */
    suspend fun follow(state: Flow<StoreState>) {
        state.map { MediaReducer.audible(it) }.distinctUntilChanged().collect { audible(it) }
    }

    companion object {
        /**
         * For [activity]'s life: follows [state] on the main thread; the hold goes with the activity (a recreated
         * store takes it again if the video still plays).
         */
        fun attach(activity: ComponentActivity, state: Flow<StoreState>, hold: () -> TrailerHold): MusicDuck {
            val duck = MusicDuck(hold)
            activity.lifecycleScope.launch { duck.follow(state) }
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) = duck.audible(false)
            })
            return duck
        }
    }
}
