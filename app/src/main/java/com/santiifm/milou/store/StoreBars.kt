package com.santiifm.milou.store

import android.app.Activity
import android.view.ViewTreeObserver
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner

/**
 * The store is full screen: no status bar and no navigation bar. A swipe from the edge shows them for a moment
 * (transient), and they are hidden again whenever the store comes back (resume) or gets the window's focus back (after
 * the notification shade, a dialog of another app, the bars' own swipe).
 */
object StoreBars {
    fun <A> attach(activity: A) where A : Activity, A : LifecycleOwner {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        hide(activity)
        activity.lifecycle.addObserver(
            LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) hide(activity) },
        )
        activity.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(
            ViewTreeObserver.OnWindowFocusChangeListener { hasFocus -> if (hasFocus) hide(activity) },
        )
    }

    fun hide(activity: Activity) {
        val window = activity.window
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
