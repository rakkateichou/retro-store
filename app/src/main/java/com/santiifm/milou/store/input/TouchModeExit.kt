package com.santiifm.milou.store.input

import android.app.Activity
import android.view.MotionEvent

/**
 * Leaves touch mode as soon as a touch ends, so the next D-pad press moves the cursor. In touch mode Android spends a
 * window's first D-pad press on leaving it (ViewRootImpl's checkForLeavingTouchModeAndConsume, before the activity's
 * dispatchKeyEvent sees the key), so after a tap on either screen (the Thor's two share touch mode) the first press
 * did nothing. This is what Compose's `requestInputMode(InputMode.Keyboard)` does: `requestFocusFromTouch()` on the
 * key window's view. Touch still works the same; the next touch enters touch mode again.
 */
object TouchModeExit {
    fun ends(action: Int): Boolean = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL

    /** After [event] in any of the store's windows: [activity]'s window (the one that takes the keys) leaves touch mode. */
    fun after(event: MotionEvent, activity: Activity) {
        if (!ends(event.actionMasked)) return
        val decor = activity.window?.decorView ?: return
        decor.post { if (decor.isInTouchMode) decor.requestFocusFromTouch() }
    }
}
