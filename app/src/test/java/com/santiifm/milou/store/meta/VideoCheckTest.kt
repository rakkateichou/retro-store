package com.santiifm.milou.store.meta

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Collections

/** [VideoCheck] against a local server standing in for YouTube's oEmbed endpoint. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoCheckTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: MilouDatabase
    private var now = 1_765_000_000_000L
    private var validated = true
    /** oEmbed's status per video id (200 when not listed). */
    private val answers = HashMap<String, Int>()
    /** The `url` parameter of each request. */
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/oembed") { exchange ->
            val query = exchange.requestURI.rawQuery.split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
            val url = query.getValue("url")
            asked += url
            val code = if (query["format"] == "json") answers[url.substringAfter("v=")] ?: 200 else 400
            if (code == 200) {
                val body = """{"type":"video","title":"A trailer"}""".toByteArray()
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.write(body)
            } else {
                exchange.sendResponseHeaders(code, -1)
            }
            exchange.close()
        }
        start()
    }
    private lateinit var check: VideoCheck

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        check = VideoCheck(db.gameMetaDao(), { validated }, "http://127.0.0.1:${server.address.port}/oembed", { now })
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
    }

    @Test
    fun `a playable video is believed for 30 days, then asked about again`() = runBlocking {
        assertTrue(check.playable(OK))
        assertEquals(listOf("https://www.youtube.com/watch?v=$OK"), asked)

        now += VideoCheck.TTL_MS - 1
        assertTrue(check.playable(OK))
        assertEquals(1, asked.size)

        now += 1
        assertTrue(check.playable(OK))
        assertEquals(2, asked.size)
    }

    @Test
    fun `a video that's gone is never offered or asked about again`() = runBlocking {
        for ((id, code) in listOf(DELETED to 404, PRIVATE to 403, NOT_EMBEDDABLE to 401)) {
            answers[id] = code
            assertFalse(id, check.playable(id))
        }
        assertEquals(3, asked.size)
        answers.clear()
        now += 10 * VideoCheck.TTL_MS
        assertFalse(check.playable(DELETED))
        assertFalse(check.playable(PRIVATE))
        assertEquals(3, asked.size)
    }

    @Test
    fun `without a validated network nothing is offered and nothing asked`() = runBlocking {
        assertTrue(check.playable(OK))
        validated = false
        assertFalse("not even a video known to play", check.playable(OK))
        assertFalse(check.playable(OTHER))
        assertEquals(1, asked.size)
    }

    @Test
    fun `no answer offers nothing this time and asks again next time`() = runBlocking {
        answers[OK] = 503
        assertFalse(check.playable(OK))
        answers.remove(OK)
        assertTrue(check.playable(OK))
        assertEquals(2, asked.size)

        server.stop(0)
        assertFalse("no connection", check.playable(OTHER))
    }

    @Test
    fun `a video the player couldn't play is never offered again`() = runBlocking {
        assertTrue(check.playable(OK))
        check.markDead(OK)
        assertFalse(check.playable(OK))
        assertEquals(1, asked.size)
    }

    @Test
    fun `something that isn't a YouTube id is never asked about`() = runBlocking {
        assertFalse(check.playable("../../etc"))
        assertFalse(check.playable("abc&url=x"))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `the app may read whether the active network is validated, and does`() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions!!.contains(Manifest.permission.ACCESS_NETWORK_STATE))

        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        assertFalse("connected, not validated (a captive portal)", VideoCheck.validatedNetwork(context))
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        assertTrue(VideoCheck.validatedNetwork(context))
    }

    private companion object {
        const val OK = "Dante000001"
        const val OTHER = "Other000001"
        const val DELETED = "Gone0000001"
        const val PRIVATE = "Priv0000001"
        const val NOT_EMBEDDABLE = "NoEmbed0001"
    }
}
