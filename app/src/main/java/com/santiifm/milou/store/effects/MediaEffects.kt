package com.santiifm.milou.store.effects

import android.util.Log
import com.santiifm.milou.store.meta.LaunchBoxMedia
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaEffect
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Where the game pages' media strips come from: the media index ([LaunchBoxMedia]). */
interface StoreMediaSource {
    /**
     * [key]'s media for its page ([coverName]: the name its box art is found by, for libretro's pictures), or null
     * when there is nothing to look in: its console's media index isn't there (yet).
     */
    suspend fun media(key: GameKey, coverName: String): GameMedia?

    /** The player found [videoId] gone (deleted, private, not embeddable): never offered again. */
    suspend fun videoGone(videoId: String)

    /** Emits when the media may have changed (a media index import), and once at the start. */
    val changes: Flow<Unit>

    companion object {
        /** No media: every strip stays empty. */
        val NONE = object : StoreMediaSource {
            override suspend fun media(key: GameKey, coverName: String): GameMedia? = null
            override suspend fun videoGone(videoId: String) = Unit
            override val changes: Flow<Unit> = emptyFlow()
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreMediaModule {
    @Binds
    abstract fun bindStoreMedia(impl: LaunchBoxMedia): StoreMediaSource
}

/**
 * Runs the media strip's effects in [scope] (the store controller's, on IO) and reports back with [dispatch]: a game
 * page's media when it opens, again for the open pages after a media index import, and the videos found gone.
 */
class MediaEffects(
    private val source: StoreMediaSource,
    private val scope: CoroutineScope,
    private val state: () -> StoreState,
    private val dispatch: (StoreInput) -> Unit,
) {
    fun start() {
        scope.launch {
            // Its first is the state at the start: nothing is open yet.
            source.changes.drop(1).conflate().collect {
                for (page in state().stack.filterIsInstance<Page.GamePage>().distinctBy { it.item.id }) {
                    val key = page.item.gameKey ?: continue
                    load(key, page.item.coverName)
                }
                delay(StoreController.RELOAD_GAP_MS)
            }
        }
    }

    fun run(effect: MediaEffect) {
        when (effect) {
            is MediaEffect.Load -> scope.launch { load(effect.key, effect.coverName) }
            is MediaEffect.VideoGone -> scope.launch { guard("video") { source.videoGone(effect.videoId) } }
        }
    }

    /**
     * [key]'s media; a lookup that fails is taken as none, so the bottom screen shows the game's box art rather than
     * nothing on and on (its column waits for the media, not showing the box art first).
     */
    private suspend fun load(key: GameKey, coverName: String) {
        var media: GameMedia? = null
        guard("media") { media = source.media(key, coverName) }
        dispatch(MediaInput.Loaded(key, media))
    }

    private suspend fun guard(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what failed", e)
        }
    }

    private companion object {
        const val TAG = "MediaEffects"
    }
}
