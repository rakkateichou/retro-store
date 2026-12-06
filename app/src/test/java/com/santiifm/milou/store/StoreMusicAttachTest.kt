package com.santiifm.milou.store

import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.ComponentActivity
import com.santiifm.milou.AppGraphApplication
import com.santiifm.milou.MainActivity
import com.santiifm.milou.store.audio.MusicKeeper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * The store's music belongs to the store: the app's activity, [MainActivity], is the store and attaches it when it is
 * created (and keeps the host for the trailers' holds); no other activity plays it. The activity runs with the app's
 * real Hilt graph ([AppGraphApplication]); only onCreate runs, so nothing plays and nothing is fetched.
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
    fun `the app's activity is the store and attaches its music when it is created`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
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
    fun `the music attaches only where the store runs`() {
        // The store's activity is the only code that attaches it (comments may name the call)...
        fun code(file: File) = file.readText().replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""//[^\n]*"""), "")
        val attaching = listOf("src/main/java", "src/debug/java").flatMap { dir ->
            File(dir).walk().filter { it.isFile && it.extension == "kt" && "StoreMusicHost.attach(" in code(it) }
                .map { it.invariantSeparatorsPath.substringAfter("$dir/") }.toList()
        }
        assertEquals(listOf("com/santiifm/milou/store/StoreActivity.kt"), attaching)

        // ...and the app's one activity that is a store is its launcher's (the dev build's tools are not).
        val context = RuntimeEnvironment.getApplication()
        val activities = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES)
            .activities.orEmpty().map { it.name }
        assertTrue(activities.toString(), activities.size > 1)
        val stores = activities.filter { StoreActivity::class.java.isAssignableFrom(Class.forName(it)) }
        assertEquals(listOf(MainActivity::class.java.name), stores)
    }
}
