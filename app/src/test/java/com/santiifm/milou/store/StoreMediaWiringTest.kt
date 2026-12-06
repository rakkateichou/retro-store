package com.santiifm.milou.store

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import com.santiifm.milou.AppGraphApplication
import com.santiifm.milou.MainActivity
import com.santiifm.milou.store.meta.LaunchBoxMedia
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The media strip in the app's real Hilt graph ([AppGraphApplication]): the store's media come from the media index,
 * and the store's music waits while a game's video plays with sound. Only onCreate runs, over an empty database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AppGraphApplication::class)
class StoreMediaWiringTest {
    private fun field(of: Any, name: String): Any =
        of.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(of)!!

    @Test
    fun `the game pages' media come from the media index`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        try {
            val vm = ViewModelProvider(controller.get())[StoreViewModel::class.java]
            val effects = field(field(vm, "controller"), "media")
            assertTrue(field(effects, "source") is LaunchBoxMedia)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `the store's music waits while a video is in the viewer with sound`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val store = controller.get()
        try {
            val vm = ViewModelProvider(store)[StoreViewModel::class.java]
            until("the empty store's first load") { vm.state.value.data.loaded }
            vm.dispatch(StoreInput.CatalogLoaded(StoreFixtures.featured, StoreFixtures.shelves, emptyList(), emptyList(), emptyList()))
            vm.dispatch(StoreInput.Press(Button.A, atMs = 1_000))
            val key = (vm.state.value.top as Page.GamePage).item.gameKey!!
            // The page's own load: nothing, the index isn't there.
            until("the page's media load") { key in vm.state.value.data.media.games }
            vm.dispatch(MediaInput.Loaded(key, GameMedia(VIDEO, emptyList(), null)))
            vm.dispatch(StoreInput.Press(Button.DOWN, atMs = 1_400))
            vm.dispatch(StoreInput.Press(Button.A, atMs = 1_800))
            idle()
            assertTrue("from the viewer's opening, before the WebView takes the audio focus", store.duck.holding)
            vm.dispatch(MediaInput.Player(VIDEO, PlayerEvent.Playing))
            idle()
            assertTrue(store.duck.holding)
            vm.dispatch(StoreInput.Press(Button.B, atMs = 2_200))
            idle()
            assertFalse("closed: the music may come back", store.duck.holding)
        } finally {
            controller.destroy()
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            idle()
            Thread.sleep(10)
        }
    }

    private companion object {
        const val VIDEO = "pFKpyScxv0k"
    }
}
