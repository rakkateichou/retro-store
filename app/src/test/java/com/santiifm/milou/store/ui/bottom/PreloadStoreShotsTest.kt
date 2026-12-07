package com.santiifm.milou.store.ui.bottom

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.serviceLoaderEnabled
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaStrip
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreloadStoreShotsTest {
    @get:Rule val rule = createComposeRule()
    private var server: HttpServer? = null
    private var imageLoader: ImageLoader? = null

    @After
    @OptIn(DelicateCoilApi::class)
    fun tearDown() {
        imageLoader?.let {
            SingletonImageLoader.reset()
            it.shutdown()
        }
        server?.stop(0)
    }

    @Test
    @OptIn(DelicateCoilApi::class)
    fun `the neighboring game's visible screenshot is a memory hit on its first selection`() {
        val context = RuntimeEnvironment.getApplication()
        val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = http
        http.createContext("/preview.png") { exchange ->
            exchange.responseHeaders.add("Content-Type", "image/png")
            exchange.sendResponseHeaders(200, png.size.toLong())
            exchange.responseBody.use { it.write(png) }
        }
        http.start()
        val url = "http://127.0.0.1:${http.address.port}/preview.png"
        val loads = CopyOnWriteArrayList<DataSource>()
        val errors = CopyOnWriteArrayList<Throwable>()
        val loader = ImageLoader.Builder(context).serviceLoaderEnabled(false).components {
            add(OkHttpNetworkFetcherFactory())
            add(Interceptor { chain ->
                chain.proceed().also {
                    if (it is SuccessResult && chain.request.data == url) loads += it.dataSource
                    if (it is ErrorResult) errors += it.throwable
                }
            })
        }.build()
        imageLoader = loader
        SingletonImageLoader.setUnsafe(loader)

        var state by mutableStateOf(StoreFixtures.loaded())
        val neighbor = state.data.shelves.first().items[1]
        rule.setContent {
            PreloadStoreShots(state, { if (it.id == neighbor.id) GameMedia(shots = listOf(url)) else null }) {
                state = StoreReducer.reduce(state, it).state
            }
            val item = StoreReducer.current(state)!!
            MediaColumn(item, MediaStrip.items(state.data, item.gameKey), loaded = false, onTile = {}, onFailed = {})
        }
        rule.waitUntil(10_000) { loads.isNotEmpty() || errors.isNotEmpty() }
        errors.firstOrNull()?.let { throw it }
        assertEquals(StoreFixtures.shelves.first().items.first().id, StoreReducer.current(state)?.id)
        rule.runOnIdle { state = StoreReducer.reduce(state, StoreInput.Press(Button.RIGHT, atMs = 500)).state }
        rule.waitForIdle()
        assertEquals(neighbor.id, StoreReducer.current(state)?.id)
        rule.onNodeWithTag("bottom:media:shot", useUnmergedTree = true).assertExists()
        rule.waitUntil(10_000) { loads.size >= 2 || errors.isNotEmpty() }
        errors.firstOrNull()?.let { throw it }
        assertEquals(DataSource.MEMORY_CACHE, loads.last())
    }

    @Test
    fun `preload covers precisely the reachable neighbors on scrolled shelves`() {
        var state = StoreFixtures.loaded()
        for (button in listOf(Button.RIGHT, Button.RIGHT, Button.DOWN, Button.RIGHT, Button.RIGHT)) {
            state = StoreReducer.reduce(state, StoreInput.Press(button, atMs = 1000)).state
            val reachable = listOf(Button.LEFT, Button.RIGHT, Button.UP, Button.DOWN).map {
                StoreReducer.current(StoreReducer.reduce(state, StoreInput.Press(it, atMs = 2000)).state)
            } + StoreReducer.current(state)
            assertEquals(reachable.filterIsInstance<StoreItem.OfGame>().toSet(), nearbyGames(state.data.shelves, state.store).toSet())
        }
    }
}
