package com.santiifm.milou.store

import android.media.AudioManager
import androidx.activity.ComponentActivity
import com.santiifm.milou.AppGraphApplication
import com.santiifm.milou.MainActivity
import com.santiifm.milou.store.audio.MusicKeeper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The store's music belongs to the store: [StoreActivity] attaches it when it is created (and keeps the host for the
 * trailers' holds), and the daily app ([MainActivity]) stays silent. Both activities run with the app's real Hilt
 * graph ([AppGraphApplication]); only onCreate runs, so nothing plays and nothing is fetched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AppGraphApplication::class)
class StoreMusicAttachTest {
    /** The activity's music keeper ([com.santiifm.milou.store.audio.StoreMusicHost.attach] puts it there). */
    private fun hasMusic(activity: ComponentActivity): Boolean {
        val store = activity.viewModelStore
        return store.keys().any { store[it] is MusicKeeper }
    }

    @Test
    fun `the store attaches its music when it is created`() {
        val controller = Robolectric.buildActivity(StoreActivity::class.java).create()
        val store = controller.get()
        try {
            assertTrue("the music lives with the store", hasMusic(store))
            assertNotNull("the host is kept for the trailers", store.music)
            assertEquals("the volume buttons set the media volume", AudioManager.STREAM_MUSIC, store.volumeControlStream)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `the daily app stays silent`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val main = controller.get()
        try {
            assertFalse(hasMusic(main))
            assertNotEquals(AudioManager.STREAM_MUSIC, main.volumeControlStream)
        } finally {
            controller.destroy()
        }
    }
}
