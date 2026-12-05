package com.santiifm.milou.data.library

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Whether the app is in front: only then does the PS Vita installer start Vita3K (Android blocks it otherwise). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppForegroundTest {
    private val process = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test
    fun `in front while an activity of the app is started, not before nor after`() {
        process.registry.currentState = Lifecycle.State.CREATED
        val foreground = AppForeground { process }

        assertFalse(foreground.inFront.value)
        process.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        assertTrue(foreground.inFront.value)
        process.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(foreground.inFront.value)
        process.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        assertTrue("paused but still visible", foreground.inFront.value)
        process.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        assertFalse(foreground.inFront.value)
    }
}
