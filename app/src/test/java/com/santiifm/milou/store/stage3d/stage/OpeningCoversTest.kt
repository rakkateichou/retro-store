package com.santiifm.milou.store.stage3d.stage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.disk.DiskCache
import com.santiifm.milou.core.covers.ArtworkIndex
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.state.StoreFixtures
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpeningCoversTest {
    @OptIn(DelicateCoilApi::class)
    @Test
    fun `cold start restores the finished case and the next discovery cartridge without fetching either`() = runTest {
        val context: Context = RuntimeEnvironment.getApplication()
        val disk = DiskCache.Builder().directory(File(context.cacheDir, "fronts").toOkioPath()).build()
        // Draw and decode on Robolectric's test thread, including the work Coil schedules itself.
        val io = StandardTestDispatcher(testScheduler)
        val loader = ImageLoader.Builder(context).coroutineContext(io).diskCache(disk).build()
        SingletonImageLoader.setUnsafe(loader)
        try {
            val file = File(context.cacheDir, "my front.png")
            val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val featured = StoreFixtures.game("sony_playstation", "Opening disc")
            val discover = StoreFixtures.game("nintendo_super_nintendo_entertainment_system", "Opening cart")
            var plannedSeed: Long? = null
            val local = ArtworkIndex.local(file.parentFile)
            val first = OpeningCovers(context, { _, _ -> local.find("my front") }, { plannedSeed = it; listOf(discover) }, io)
            first.start(this)
            first.featured(this, listOf(featured))
            first.prepareNext(listOf(featured))

            val next = OpeningCovers(context, { _, _ -> error("network lookup on restart") }, { emptyList() }, io)
            next.start(this)
            assertEquals(plannedSeed, next.seed)
            for (game in listOf(featured, discover)) {
                val item = StoreItem.OfGame(game)
                val px = SceneLayout.pxFor(item.consoleId, SizeMode.MIX)
                val print = next.front(item, px)!!.await()!!
                assertTrue(Color.blue(print.getPixel(print.width / 2, print.height / 2)) > 180)
                assertNull(next.front(item, px * 2))
                assertNull(next.front(StoreItem.OfGame(game.copy(defaultRegions = listOf("Japan"))), px))
            }
        } finally {
            SingletonImageLoader.reset()
            loader.shutdown()
            disk.shutdown()
        }
    }
}
