package com.santiifm.milou.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.santiifm.milou.store.effects.SettingsBackend
import com.santiifm.milou.store.effects.SettingsController
import com.santiifm.milou.store.effects.StoreBackend
import com.santiifm.milou.store.effects.StoreController
import com.santiifm.milou.store.effects.StoreMediaSource
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.SettingsEffect
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.stage3d.stage.OpeningCovers
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import javax.inject.Inject

/**
 * The store's one state, shared by both screens (activity-scoped: the top screen's activity and the bottom screen's
 * Presentation get the same instance). Inputs are reduced at once on the caller's thread; the work they ask for runs
 * on IO and comes back as more inputs.
 */
@HiltViewModel
class StoreViewModel @Inject constructor(
    backend: StoreBackend,
    settings: SettingsBackend,
    media: StoreMediaSource,
    val openingCovers: OpeningCovers,
) : ViewModel() {
    private val _state = MutableStateFlow(StoreState())
    val state: StateFlow<StoreState> = _state.asStateFlow()

    private val leaves = Channel<Unit>(Channel.CONFLATED)

    /** B with nowhere to go back to: the activity finishes. */
    val leave = leaves.receiveAsFlow()

    private val asks = Channel<SettingsEffect.Ask>(Channel.BUFFERED)

    /** What the settings page asks of the activity: the folder picker, the system's all files access page. */
    val settingsAsks = asks.receiveAsFlow()

    private val lock = Any()

    private val controller = StoreController(
        backend = backend,
        scope = viewModelScope + Dispatchers.IO,
        state = { _state.value },
        dispatch = ::dispatch,
        mediaSource = media,
        seed = openingCovers.seed,
        onFeatured = { openingCovers.featured(viewModelScope, it) },
    )

    private val settingsController = SettingsController(settings, viewModelScope + Dispatchers.IO, ::dispatch)

    init {
        openingCovers.start(viewModelScope)
        controller.start()
        settingsController.start()
        viewModelScope.launch {
            state.first { it.data.featured.isNotEmpty() || it.data.shelves.isNotEmpty() }
            try {
                openingCovers.prepareNext(backend.featured(openingCovers.nextSeed))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("OpeningCovers", "Could not preload the next visit", e)
            }
        }
    }

    fun dispatch(input: StoreInput) {
        val effects = synchronized(lock) {
            val result = StoreReducer.reduce(_state.value, input)
            _state.value = result.state
            result.effects
        }
        for (effect in effects) {
            when (effect) {
                Effect.Leave -> leaves.trySend(Unit)
                is SettingsEffect.Ask -> asks.trySend(effect)
                is SettingsEffect -> settingsController.run(effect)
                else -> controller.run(effect)
            }
        }
    }
}
