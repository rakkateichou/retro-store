package com.santiifm.milou.store

import androidx.lifecycle.ViewModelProvider
import com.santiifm.milou.AppGraphApplication
import com.santiifm.milou.MainActivity
import com.santiifm.milou.store.effects.AppSettings
import com.santiifm.milou.store.screen2.CompanionPrefs
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.SettingsSection
import com.santiifm.milou.store.state.StoreInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * The settings page in the app's real graph: a press on the page goes through the reducer and the settings
 * controller into the store's own preferences, which the music and the bottom screen read, and comes back as the
 * page's values (the round trip of StorePrefs).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AppGraphApplication::class)
class StoreSettingsWiringTest {
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var vm: StoreViewModel

    @Before
    fun setUp() {
        // The start-up work's steps go to the main dispatcher: queued there and never run.
        Dispatchers.setMain(StandardTestDispatcher())
        controller = Robolectric.buildActivity(MainActivity::class.java).create()
        vm = ViewModelProvider(controller.get())[StoreViewModel::class.java]
    }

    @After
    fun tearDown() {
        controller.destroy()
        Dispatchers.resetMain()
    }

    private fun press(vararg buttons: Button) = buttons.forEach { vm.dispatch(StoreInput.Press(it)) }

    /** Waits for the settings controller (on IO) to bring the values in. */
    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!check()) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertTrue("timed out waiting for $what", System.currentTimeMillis() < until)
            Thread.sleep(20)
        }
    }

    @Test
    fun `the music's volume and switch set on the page are the music's own settings, and come back to the page`() {
        val prefs = StorePrefs(controller.get())
        waitFor("the settings") { vm.state.value.data.settings.loaded }
        assertEquals(prefs.musicVolume.value, vm.state.value.data.settings.musicVolume)

        press(Button.START, Button.R1, Button.R1)
        assertEquals(SettingsSection.SOUND, vm.state.value.settings!!.section)
        press(Button.DOWN, Button.LEFT, Button.LEFT, Button.UP, Button.A)

        assertEquals("the music's own preferences, at once", 5, prefs.musicVolume.value)
        assertFalse(prefs.musicOn.value)
        assertEquals("kept for the next start", 5, StorePrefs(controller.get()).musicVolume.value)
        waitFor("the values to come back") { vm.state.value.data.settings.let { it.musicVolume == 5 && !it.musicOn } }
    }

    @Test
    fun `the bottom screen's switch is the one the bottom screen follows`() {
        press(Button.START, Button.R1, Button.R1, Button.DOWN, Button.DOWN, Button.A)
        assertFalse(controller.get().screenPrefs.enabled.value)
        assertFalse(CompanionPrefs(controller.get()).enabled.value)
    }

    @Test
    fun `the settings page's work runs in the graph's settings`() {
        val backend = vm.javaClass.getDeclaredField("settingsController").apply { isAccessible = true }.get(vm)
            .let { c -> c.javaClass.getDeclaredField("backend").apply { isAccessible = true }.get(c) }
        assertTrue(backend is AppSettings)
    }
}
