package com.santiifm.milou

import android.app.Activity
import android.content.Intent
import android.view.WindowInsets
import androidx.lifecycle.ViewModelStore
import com.santiifm.milou.store.StoreActivity
import com.santiifm.milou.store.StoreViewModel
import com.santiifm.milou.store.state.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The app is Retro Store: the launcher's activity, [MainActivity], opens the store, full screen, and the old screens
 * (Browse and the rest, in a NavHost) are gone. It runs with the app's real Hilt graph ([AppGraphApplication]) over an
 * empty database; the start-up work's steps are queued on the main dispatcher and never run.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AppGraphApplication::class)
class MainActivityHostsStoreTest {
    @Before
    fun holdTheStartUpWork() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun names(store: ViewModelStore) = store.keys().mapNotNull { store[it]?.javaClass?.name }

    /** The bar types the window asks to show (its insets controller's requested visibility). */
    private fun requestedVisible(a: Activity): Int {
        val c = a.window.insetsController!!
        return c.javaClass.getMethod("getRequestedVisibleTypes").invoke(c) as Int
    }

    @Test
    fun `the launcher's activity is the store, with no NavHost and no bars`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val main = controller.get()
        try {
            shadowOf(android.os.Looper.getMainLooper()).idle() // the first frame: the content is composed
            assertTrue("it is the store's activity", StoreActivity::class.java.isInstance(main))
            val models = names(main.viewModelStore)
            assertTrue("the store's state: $models", StoreViewModel::class.java.name in models)
            // A NavHost keeps its back stack in a NavControllerViewModel of the activity's store.
            assertEquals("no NavHost: $models", emptyList<String>(), models.filter { "Nav" in it.substringAfterLast('.') })
            val bars = WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
            assertEquals("no status or navigation bar", 0, requestedVisible(main) and bars)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /** What the store's Search has in its field, or null when it isn't open. */
    private fun searched(a: Activity): String? {
        val vm = androidx.lifecycle.ViewModelProvider(a as MainActivity)[StoreViewModel::class.java]
        return (vm.state.value.top as? Page.SearchPage)?.query
    }

    @Test
    fun `another app opens the store with a game to look for, also while it runs`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent().putExtra(StoreActivity.EXTRA_SEARCH, "Gravity Rush")).setup()
        try {
            assertEquals("Gravity Rush", searched(controller.get()))
            controller.newIntent(Intent().putExtra(StoreActivity.EXTRA_SEARCH, "Persona 4"))
            assertEquals("Persona 4", searched(controller.get()))
            controller.newIntent(Intent())
            assertEquals("opened without one, it stays as it was", "Persona 4", searched(controller.get()))
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
