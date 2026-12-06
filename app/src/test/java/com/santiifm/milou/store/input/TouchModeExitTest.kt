package com.santiifm.milou.store.input

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** After a tap the key window leaves touch mode, so Android doesn't spend the next D-pad press on leaving it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TouchModeExitTest {
    private fun touched(): Activity {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setContentView(View(activity).apply { isFocusable = true })
        shadowOf(Looper.getMainLooper()).idle()
        // What a touch's ViewRootImpl does on its down (Robolectric's touches skip it): the window is in touch mode.
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(activity.window.decorView)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, true)
        assertTrue("touch mode before the test", activity.window.decorView.isInTouchMode)
        return activity
    }

    private fun event(action: Int): MotionEvent {
        val t = SystemClock.uptimeMillis()
        return MotionEvent.obtain(t, t, action, 10f, 10f, 0)
    }

    @Test
    fun `a touch's end leaves touch mode`() {
        val activity = touched()

        TouchModeExit.after(event(MotionEvent.ACTION_UP), activity)
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse(activity.window.decorView.isInTouchMode)
    }

    @Test
    fun `not in the middle of a touch`() {
        val activity = touched()

        TouchModeExit.after(event(MotionEvent.ACTION_DOWN), activity)
        TouchModeExit.after(event(MotionEvent.ACTION_MOVE), activity)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.window.decorView.isInTouchMode)
        assertTrue(TouchModeExit.ends(MotionEvent.ACTION_CANCEL))
    }

    @Test
    fun `both screens' windows do it`() {
        val sources = "src/main/java/com/santiifm/milou/store"
        for (file in listOf("StoreActivity.kt", "screen2/CompanionPresentation.kt")) {
            val text = File("$sources/$file").readText()
            assertTrue(file, Regex("""override fun dispatchTouchEvent\(ev: MotionEvent\): Boolean = super\.dispatchTouchEvent\(ev\)\.also \{ TouchModeExit\.after\(ev, (this|activity)\) \}""").containsMatchIn(text))
        }
    }
}
