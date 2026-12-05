package com.santiifm.milou.store

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.santiifm.milou.store.effects.StoreBackend
import com.santiifm.milou.store.effects.StoreController
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.plus
import javax.inject.Inject

/**
 * The store's one state, shared by both screens (activity-scoped: the top screen's activity and the bottom screen's
 * Presentation get the same instance). Inputs are reduced at once on the caller's thread; the work they ask for runs
 * on IO and comes back as more inputs.
 */
@HiltViewModel
class StoreViewModel @Inject constructor(backend: StoreBackend) : ViewModel() {
    private val _state = MutableStateFlow(StoreState())
    val state: StateFlow<StoreState> = _state.asStateFlow()

    private val leaves = Channel<Unit>(Channel.CONFLATED)

    /** B with nowhere to go back to: the activity finishes. */
    val leave = leaves.receiveAsFlow()

    private val lock = Any()

    private val controller = StoreController(
        backend = backend,
        scope = viewModelScope + Dispatchers.IO,
        state = { _state.value },
        dispatch = ::dispatch,
    )

    init {
        controller.start()
    }

    fun dispatch(input: StoreInput) {
        val effects = synchronized(lock) {
            val result = StoreReducer.reduce(_state.value, input)
            _state.value = result.state
            result.effects
        }
        for (effect in effects) {
            if (effect == Effect.Leave) leaves.trySend(Unit) else controller.run(effect)
        }
    }
}
