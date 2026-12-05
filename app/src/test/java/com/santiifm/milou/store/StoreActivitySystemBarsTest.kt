package com.santiifm.milou.store

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The store hides the status and navigation bars, and hides them again after they were shown (a swipe from the edge,
 * the shade): on resume and when the window gets its focus back. [StoreActivity] is a Hilt activity, which these
 * tests' plain application can't start, so the same [StoreBars.attach] runs on a plain activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoreActivitySystemBarsTest {
    class BarsActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContentView(View(this))
            StoreBars.attach(this)
        }
    }

    /** The bar types the window asks to show (the window's insets controller's requested visibility). */
    private fun requestedVisible(a: Activity): Int {
        val c = a.window.insetsController!!
        return c.javaClass.getMethod("getRequestedVisibleTypes").invoke(c) as Int
    }

    private val bars = WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()

    private fun barsHidden(a: Activity) = requestedVisible(a) and bars == 0

    private fun barsShown(a: Activity) = requestedVisible(a) and bars == bars

    private fun swipeBarsIn(a: Activity) {
        WindowInsetsControllerCompat(a.window, a.window.decorView).show(WindowInsetsCompat.Type.systemBars())
        assertTrue("the bars show (the test can see them)", barsShown(a))
    }

    @Test
    fun `the bars are hidden once the store is up`() {
        val a = Robolectric.buildActivity(BarsActivity::class.java).setup().get()
        assertTrue(barsHidden(a))
    }

    @Test
    fun `the bars are hidden again after resume`() {
        val controller = Robolectric.buildActivity(BarsActivity::class.java).setup()
        val a = controller.get()
        swipeBarsIn(a)
        controller.pause().stop().restart().start().resume()
        assertTrue(barsHidden(a))
    }

    @Test
    fun `the bars are hidden again when the window gets its focus back`() {
        val controller = Robolectric.buildActivity(BarsActivity::class.java).setup()
        val a = controller.get()
        swipeBarsIn(a)
        controller.windowFocusChanged(false)
        assertFalse("losing the focus leaves them", barsHidden(a))
        controller.windowFocusChanged(true)
        assertTrue(barsHidden(a))
    }

    @Test
    fun `a swipe shows the bars only for a moment`() {
        val a = Robolectric.buildActivity(BarsActivity::class.java).setup().get()
        assertTrue(
            WindowInsetsControllerCompat(a.window, a.window.decorView).systemBarsBehavior ==
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
        )
    }
}
