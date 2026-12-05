package com.santiifm.milou.store

import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Looper
import android.view.Display
import android.view.View
import androidx.activity.ComponentActivity
import com.santiifm.milou.store.screen2.CompanionHost
import com.santiifm.milou.store.screen2.FLAG_TRUSTED
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

/**
 * The store's bottom screen goes on the second screen while the store is in front and the second-screen switch is
 * on. [StoreActivity] is a Hilt activity, which these tests' plain application can't start, so the same
 * [StoreBottom.attach] runs on a plain activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33, 35])
class StoreBottomTest {
    class BottomActivity : ComponentActivity() {
        lateinit var host: CompanionHost

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContentView(View(this))
            host = StoreBottom.attach(this, enabled, state, null) { sent += it }
        }
    }

    companion object {
        val enabled = MutableStateFlow(true)
        val state = MutableStateFlow(StoreState())
        val sent = mutableListOf<StoreInput>()
    }

    private var bottomId = Display.INVALID_DISPLAY

    @Before
    fun setUp() {
        enabled.value = true
        state.value = StoreFixtures.loaded()
        sent.clear()
        bottomId = ShadowDisplayManager.addDisplay("w538dp-h468dp")
        val displays = RuntimeEnvironment.getApplication().getSystemService(DisplayManager::class.java)
        shadowOf(displays.getDisplay(bottomId)).setFlags(Display.FLAG_PRESENTATION or FLAG_TRUSTED)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun start(): ActivityController<BottomActivity> =
        Robolectric.buildActivity(BottomActivity::class.java).setup().also { idle() }

    @Test
    fun `the store's bottom screen is on the second screen while the store is in front`() {
        val controller = start()
        val window = controller.get().host.window
        assertNotNull("shown", window)
        assertEquals(bottomId, window!!.displayId)

        controller.pause().stop()
        idle()
        assertNull("leaving the store gives the bottom screen back", controller.get().host.window)

        controller.restart().start().resume()
        idle()
        assertNotNull("back with the store", controller.get().host.window)
    }

    @Test
    fun `the second-screen switch turns it off and on`() {
        enabled.value = false
        val controller = start()
        assertNull("off in Settings", controller.get().host.window)

        enabled.value = true
        idle()
        assertNotNull(controller.get().host.window)

        enabled.value = false
        idle()
        assertNull(controller.get().host.window)
    }
}
