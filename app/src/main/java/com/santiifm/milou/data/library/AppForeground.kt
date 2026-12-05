package com.santiifm.milou.data.library

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: whether one of the app's activities is started (the daily app's or the store's), from the process's
 * lifecycle. Android 10+ lets an app start another app's activity only then, which is when the PS Vita installer
 * hands a game to Vita3K ([VitaInstaller]). It goes false 0.7 s after the last activity stops.
 */
@Singleton
class AppForeground internal constructor(owner: () -> LifecycleOwner) {
    @Inject constructor() : this({ ProcessLifecycleOwner.get() })

    private val _inFront = MutableStateFlow(false)
    val inFront: StateFlow<Boolean> = _inFront.asStateFlow()

    init {
        // The process's lifecycle is observed on the main thread.
        val observe = Runnable {
            val lifecycle = owner().lifecycle
            lifecycle.addObserver(LifecycleEventObserver { _, _ -> _inFront.value = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) })
        }
        if (Looper.myLooper() == Looper.getMainLooper()) observe.run() else Handler(Looper.getMainLooper()).post(observe)
    }
}
