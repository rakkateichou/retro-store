package com.santiifm.milou.store.effects

import android.content.Context
import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.meta.GameMetaImportEntity
import com.santiifm.milou.store.meta.LaunchBoxMedia
import com.santiifm.milou.store.meta.VideoCheck
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.MediaEffect
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.MediaStrip
import com.santiifm.milou.store.state.PlayerEvent
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TapTarget
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.emptyFlow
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
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections

/**
 * A video the player finds gone is stored dead (`video_checks`): the store never offers it or asks oEmbed about it
 * again, in this session or the next. Other failures (a network error, a player that never gets ready) skip it for
 * this session only. The reducer, the media effects and [LaunchBoxMedia] over an in-memory database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeadVideoCacheTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: MilouDatabase
    private var now = 1_765_000_000_000L
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/oembed") { exchange ->
            asked += exchange.requestURI.rawQuery
            val body = """{"type":"video"}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.write(body)
            exchange.close()
        }
        start()
    }
    private lateinit var source: LaunchBoxMedia
    private var state = StoreState()
    private var clock = 1_000L

    @Before
    fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        db.consoleDao().insertConsoles(listOf(ConsoleEntity(PSP, "PlayStation Portable", "sony", "[]")))
        db.gameMetaDao().replaceConsole(
            PSP,
            listOf(
                GameMetaEntity(
                    consoleId = PSP, titleKey = "locoroco", lbId = 1, genres = "", year = null, developer = null,
                    publisher = null, players = null, overview = null, videoId = VIDEO, shots = "|a.png|b.png|",
                    titleShot = null, box = null,
                ),
            ),
            GameMetaImportEntity(PSP, "psp", "sha", 1, "https://images.launchbox-app.com/", 1, now),
        )
        val check = VideoCheck(db.gameMetaDao(), { true }, "http://127.0.0.1:${server.address.port}/oembed", { now })
        source = LaunchBoxMedia(db.gameMetaDao(), check, { _, _ -> null }, emptyFlow())
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
    }

    /** [input] through the reducer, its media effects run to their end. */
    private suspend fun send(input: StoreInput): Unit = coroutineScope {
        val r = StoreReducer.reduce(state, input)
        state = r.state
        val effects = MediaEffects(source, this, { state }) { state = StoreReducer.reduce(state, it).state }
        r.effects.filterIsInstance<MediaEffect>().forEach(effects::run)
    }

    private suspend fun press(vararg buttons: Button) = buttons.forEach {
        clock += 400
        send(StoreInput.Press(it, atMs = clock))
    }

    /** A new store (the next session, or this one's start) opening LocoRoco's page, its Load effect run: the strip's items. */
    private suspend fun nextSession(): List<MediaItem> = coroutineScope {
        val tap = StoreInput.Tap(TapTarget.ShelfItem("FEATURED:Featured", LOCOROCO.id))
        val opened = StoreReducer.reduce(StoreFixtures.loaded(), tap)
        state = opened.state
        val effects = MediaEffects(source, this, { state }) { state = StoreReducer.reduce(state, it).state }
        effects.run(opened.effects.filterIsInstance<MediaEffect.Load>().single())
    }.let { MediaStrip.items(state.data, LOCOROCO.gameKey) }

    /** LocoRoco's page open, its video playing in the viewer. */
    private suspend fun playing() {
        assertEquals(MediaItem.Video(VIDEO), nextSession().first())
        press(Button.DOWN, Button.A)
        send(MediaInput.Player(VIDEO, PlayerEvent.Playing))
        assertTrue(MediaReducer.audible(state))
    }

    @Test
    fun `a video the player finds gone is never offered or asked about again`() = runBlocking {
        playing()
        assertEquals(1, asked.size)
        send(MediaInput.Player(VIDEO, PlayerEvent.Error(gone = true)))
        assertFalse(db.gameMetaDao().videoCheck(VIDEO)!!.playable)
        assertEquals("on to the first shot", MediaItem.Shot("https://images.launchbox-app.com/a.png"), MediaReducer.viewed(state))

        now += 100 * VideoCheck.TTL_MS
        val items = nextSession()
        assertTrue(items.isNotEmpty())
        assertTrue("no video tile", items.none { it is MediaItem.Video })
        assertEquals("oEmbed isn't asked again", 1, asked.size)
    }

    @Test
    fun `a video that fails otherwise is skipped this session only`() = runBlocking {
        playing()
        send(MediaInput.Player(VIDEO, PlayerEvent.Error(gone = false)))
        assertTrue("believed playable still", db.gameMetaDao().videoCheck(VIDEO)!!.playable)
        assertTrue("not in this session's strip", MediaStrip.items(state.data, LOCOROCO.gameKey).none { it is MediaItem.Video })
        assertEquals("offered next session", MediaItem.Video(VIDEO), nextSession().first())
    }

    @Test
    fun `a player that never gets ready skips the video this session only`() = runBlocking {
        playing()
        send(MediaInput.Player(VIDEO, PlayerEvent.Stalled))
        assertTrue(db.gameMetaDao().videoCheck(VIDEO)!!.playable)
        assertTrue(MediaStrip.items(state.data, LOCOROCO.gameKey).none { it is MediaItem.Video })
        assertEquals(MediaItem.Video(VIDEO), nextSession().first())
    }

    @Test
    fun `only a gone video makes the effect`() {
        val effects = { e: PlayerEvent -> runBlocking { playing() }; StoreReducer.reduce(state, MediaInput.Player(VIDEO, e)).effects }
        assertEquals(listOf<Effect>(MediaEffect.VideoGone(VIDEO)), effects(PlayerEvent.Error(gone = true)))
        assertTrue(effects(PlayerEvent.Error(gone = false)).isEmpty())
        assertTrue(effects(PlayerEvent.Stalled).isEmpty())
    }

    private companion object {
        const val PSP = "sony_playstation_portable"
        const val VIDEO = "pFKpyScxv0k"
        val LOCOROCO = StoreItem.OfGame(StoreFixtures.game(PSP, "LocoRoco"))
    }
}
