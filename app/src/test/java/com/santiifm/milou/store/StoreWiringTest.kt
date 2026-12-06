package com.santiifm.milou.store

import androidx.lifecycle.ViewModelProvider
import com.santiifm.milou.AppGraphApplication
import com.santiifm.milou.MainActivity
import com.santiifm.milou.store.effects.CatalogBackend
import com.santiifm.milou.store.meta.MediaStoreMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * How the store's parts meet in the app's real Hilt graph ([AppGraphApplication]): what [StoreActivity]'s view model
 * is given. Only onCreate runs, over an empty database, so nothing is fetched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AppGraphApplication::class)
class StoreWiringTest {
    private fun field(of: Any, name: String): Any =
        of.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(of)!!

    /** The backend of the store's view model, as the graph made it. */
    private fun <T> withBackend(block: (CatalogBackend) -> T): T {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        try {
            val vm = ViewModelProvider(controller.get())[StoreViewModel::class.java]
            return block(field(field(vm, "controller"), "backend") as CatalogBackend)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `the store's game facts and popularity come from the media index`() = withBackend { backend ->
        assertTrue(field(backend, "metaSource") is MediaStoreMeta)
    }

    @Test
    fun `the store started first starts the app's start-up work`() {
        // The work's steps go to the main dispatcher: queued there and never run, so nothing is scanned or fetched.
        Dispatchers.setMain(StandardTestDispatcher())
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        try {
            val work = controller.get().startupWork
            assertFalse(work.hasStarted)
            controller.start()
            assertTrue("seed, recovery, scan, queue, store games, scrape", work.hasStarted)
        } finally {
            controller.stop().destroy()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `only the store asks for the media index, never the daily app`() {
        val root = File("src/main/java/com/santiifm/milou")
        val users = root.walk().filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readText().let { t -> NAMES.any { it in t } } }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .toList()
        assertTrue(users.toString(), "store/meta/MediaRepository.kt" in users)
        assertEquals(emptyList<String>(), users.filterNot { it.startsWith("store/") })
    }

    private companion object {
        val NAMES = listOf("MediaRepository", "MediaStoreMeta", "StoreMetaSource", "ensureMeta")
    }
}
