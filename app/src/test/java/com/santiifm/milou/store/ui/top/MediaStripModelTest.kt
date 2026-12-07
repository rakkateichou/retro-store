package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.model.ScreenShape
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
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * A game page's media strip from the media index ([LaunchBoxMedia] over an in-memory database, a local server standing
 * in for YouTube's oEmbed) to its tiles ([MediaStripModel]): the order, the console's shapes, and the strip absent
 * when there is nothing to show (no index yet, no pictures, the video unplayable or gone).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaStripModelTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: MilouDatabase
    private var validated = true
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
    private lateinit var check: VideoCheck
    private lateinit var source: LaunchBoxMedia

    /** libretro's box art by cover name; and the names it was asked about. */
    private val boxes = HashMap<String, String>()
    private val libretroAsked = mutableListOf<String>()

    @Before
    fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        db.consoleDao().insertConsoles(listOf(PSP, SNES).map { ConsoleEntity(it, it, "x", "[]") })
        check = VideoCheck(db.gameMetaDao(), { validated }, "http://127.0.0.1:${server.address.port}/oembed", { 1_765_000_000_000L })
        source = LaunchBoxMedia(db.gameMetaDao(), check, { _, name -> libretroAsked += name; boxes[name] }, emptyFlow())
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
    }

    @Test
    fun `shelf pictures can load before a trailer check including the libretro fallback`() = runBlocking {
        index(PSP, row("locoroco", video = VIDEO, shots = listOf("a.png")))
        boxes["LocoRoco (USA)"] = BOX
        val key = StoreFixtures.game(PSP, "LocoRoco").key
        val pictures = source.pictures(key, "LocoRoco (USA)")!!
        assertNull(pictures.video)
        assertEquals(listOf("$IMAGES/a.png", BOX.replace("/Named_Boxarts/", "/Named_Snaps/")), pictures.shots)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `the video first, then up to six gameplay shots, then the title screen`() = runBlocking {
        index(PSP, row("locoroco", video = VIDEO, shots = (1..8).map { "s$it.png" }, title = "t.png"))
        val m = strip(PSP, "LocoRoco")!!
        val expected = listOf(MediaItem.Video(VIDEO)) + (1..6).map { MediaItem.Shot("$IMAGES/s$it.png") } +
            MediaItem.Shot("$IMAGES/t.png", title = true)
        assertEquals(expected, m.tiles.map { it.item })
        assertEquals("YouTube's thumbnail", "https://i.ytimg.com/vi/$VIDEO/mqdefault.jpg", m.tiles[0].item.image)
        assertEquals("the video's tile is 185 x 104", 185f, m.tiles[0].width)
        assertEquals("the PSP's screen shape", 184f, m.tiles[1].width)
        assertFalse("the PSP isn't pixel art", m.tiles.any { it.pixel })
        assertEquals("on Get", -1, m.focused)
        assertTrue("LaunchBox has enough: libretro isn't asked", libretroAsked.isEmpty())
    }

    @Test
    fun `no strip while the console's media index isn't there, and nothing asked about`() = runBlocking {
        boxes["Chrono Trigger (USA)"] = BOX
        assertNull(source.media(StoreItem.OfGame(StoreFixtures.game(SNES, "Chrono Trigger")).gameKey!!, "Chrono Trigger (USA)"))
        assertNull(strip(SNES, "Chrono Trigger"))
        assertTrue("no libretro", libretroAsked.isEmpty())
        assertTrue("no oEmbed", asked.isEmpty())
    }

    @Test
    fun `no strip for a game with nothing to show`() = runBlocking {
        index(PSP, row("locoroco"), row("wipeout pure", video = VIDEO))
        validated = false
        assertNull("no pictures, no LaunchBox entry, no libretro box", strip(PSP, "Patapon"))
        assertNull("no pictures", strip(PSP, "LocoRoco"))
        assertNull("only a video that can't be offered now", strip(PSP, "WipEout Pure"))
    }

    @Test
    fun `the video's tile is hidden without a validated network`() = runBlocking {
        index(PSP, row("locoroco", video = VIDEO, shots = listOf("a.png", "b.png")))
        validated = false
        val m = strip(PSP, "LocoRoco")!!
        assertEquals(listOf("$IMAGES/a.png", "$IMAGES/b.png"), m.tiles.map { it.item.image })
        assertTrue(asked.isEmpty())
        validated = true
        assertEquals("back with the network", MediaItem.Video(VIDEO), strip(PSP, "LocoRoco")!!.tiles[0].item)
    }

    @Test
    fun `the video's tile is hidden once the video is known to be gone`() = runBlocking {
        index(PSP, row("locoroco", video = VIDEO, shots = listOf("a.png", "b.png")))
        check.markDead(VIDEO)
        val m = strip(PSP, "LocoRoco")!!
        assertTrue(m.tiles.none { it.item is MediaItem.Video })
        assertTrue("not asked about again", asked.isEmpty())
    }

    @Test
    fun `the video's tile goes when the store learns this session that it is gone`() = runBlocking {
        index(PSP, row("locoroco", video = VIDEO, shots = listOf("a.png", "b.png")))
        val state = page(PSP, "LocoRoco")
        val dead = state.copy(data = state.data.copy(media = state.data.media.copy(deadVideos = setOf(VIDEO))))
        assertTrue(MediaStripModel.of(dead, dead.top as Page.GamePage)!!.tiles.none { it.item is MediaItem.Video })
    }

    @Test
    fun `libretro's snap and title screen when LaunchBox has fewer than two pictures`() = runBlocking {
        index(PSP, row("locoroco", shots = listOf("a.png")), row("patapon", shots = listOf("a.png", "b.png")))
        boxes["LocoRoco (USA)"] = BOX
        boxes["Patapon (USA)"] = BOX
        val m = strip(PSP, "LocoRoco", "LocoRoco (USA)")!!
        assertEquals(
            listOf("$IMAGES/a.png", "$LIBRETRO/Named_Snaps/x.png", "$LIBRETRO/Named_Titles/x.png"),
            m.tiles.map { it.item.image },
        )
        assertEquals(listOf("LocoRoco (USA)"), libretroAsked)
        // A game LaunchBox doesn't know: libretro's alone.
        boxes["Daxter (USA)"] = BOX
        assertEquals(
            listOf(MediaItem.Shot("$LIBRETRO/Named_Snaps/x.png"), MediaItem.Shot("$LIBRETRO/Named_Titles/x.png", title = true)),
            strip(PSP, "Daxter", "Daxter (USA)")!!.tiles.map { it.item },
        )
        // Two of LaunchBox's: enough, libretro isn't asked.
        libretroAsked.clear()
        assertEquals(listOf("$IMAGES/a.png", "$IMAGES/b.png"), strip(PSP, "Patapon", "Patapon (USA)")!!.tiles.map { it.item.image })
        assertTrue(libretroAsked.isEmpty())
    }

    @Test
    fun `pixel consoles' shots scale without smoothing, at their screen's shape`() = runBlocking {
        index(SNES, row("chrono trigger", video = VIDEO, shots = listOf("a.png", "b.png")))
        val m = strip(SNES, "Chrono Trigger")!!
        assertEquals("a TV's 4:3 until the shot has loaded", 139f, m.tiles[1].width)
        assertTrue(m.tiles[1].pixel)
        assertFalse("YouTube's thumbnail is smoothed", m.tiles[0].pixel)
    }

    @Test
    fun `screenshot tiles take the console's screen shape`() {
        val widths = mapOf(
            SNES to 139f, "nintendo_gameboy_advance" to 156f, PSP to 184f, "nintendo_nintendo_ds" to 69f,
            "nintendo_nintendo_3ds" to 87f, "sony_playstation" to 139f, "someone_unknown" to 139f,
        )
        for ((console, w) in widths) assertEquals(console, w, MediaStripModel.shotWidth(console))
    }

    @Test
    fun `a loaded shot shows at the shape the game showed at`() {
        // A TV console's capture at 4:3 whatever its pixels, or 16:9 when it is that wide.
        assertEquals(4f / 3, ScreenShape.shot(SNES, 256, 224), 1e-4f)
        assertEquals(4f / 3, ScreenShape.shot("sony_playstation_2", 640, 512), 1e-4f)
        assertEquals(4f / 3, ScreenShape.shot("sony_playstation", 3072, 2520), 1e-4f)
        assertEquals(16f / 9, ScreenShape.shot("sony_playstation_2", 1920, 1080), 1e-4f)
        // A handheld's pixels are square: its own shape (a DS shot of one screen, of both).
        assertEquals(256f / 192, ScreenShape.shot("nintendo_nintendo_ds", 256, 192), 1e-4f)
        assertEquals(256f / 384, ScreenShape.shot("nintendo_nintendo_ds", 256, 384), 1e-4f)
        assertEquals(400f / 240, ScreenShape.shot("nintendo_nintendo_3ds", 400, 240), 1e-4f)
        assertEquals(480f / 272, ScreenShape.shot(PSP, 480, 272), 1e-4f)
    }

    @Test
    fun `a picture that doesn't load takes its tile away, and the last one the strip`() = runBlocking {
        index(PSP, row("locoroco", shots = listOf("a.png", "b.png")))
        var s = page(PSP, "LocoRoco")
        s = StoreReducer.reduce(s, MediaInput.ImageFailed("$IMAGES/a.png")).state
        assertEquals(listOf("$IMAGES/b.png"), MediaStripModel.of(s, s.top as Page.GamePage)!!.tiles.map { it.item.image })
        s = StoreReducer.reduce(s, MediaInput.ImageFailed("$IMAGES/b.png")).state
        assertNull(MediaStripModel.of(s, s.top as Page.GamePage))
    }

    /** [consoleId]'s game [title]'s page, its media loaded from [source]. */
    private suspend fun page(consoleId: String, title: String, coverName: String = title): StoreState {
        val item = StoreItem.OfGame(StoreFixtures.game(consoleId, title))
        val opened = StoreReducer.open(StoreFixtures.loaded(), item).state
        val media = source.media(item.gameKey!!, coverName)
        return StoreReducer.reduce(opened, MediaInput.Loaded(item.gameKey!!, media)).state
    }

    private suspend fun strip(consoleId: String, title: String, coverName: String = title): MediaStripModel? {
        val s = page(consoleId, title, coverName)
        return MediaStripModel.of(s, s.top as Page.GamePage)
    }

    private fun row(titleKey: String, video: String? = null, shots: List<String> = emptyList(), title: String? = null) = GameMetaEntity(
        consoleId = "", titleKey = titleKey, lbId = titleKey.hashCode().toLong(), genres = "", year = null,
        developer = null, publisher = null, players = null, overview = null, videoId = video,
        shots = if (shots.isEmpty()) "" else shots.joinToString("|", "|", "|"), titleShot = title, box = null,
    )

    private suspend fun index(consoleId: String, vararg rows: GameMetaEntity) = db.gameMetaDao().replaceConsole(
        consoleId, rows.map { it.copy(consoleId = consoleId) },
        GameMetaImportEntity(consoleId, "psp", "sha", 1, "$IMAGES/", rows.size, 1L),
    )

    private companion object {
        const val PSP = "sony_playstation_portable"
        const val SNES = "nintendo_super_nintendo_entertainment_system"
        const val VIDEO = "pFKpyScxv0k"
        const val IMAGES = "https://images.launchbox-app.com"
        const val LIBRETRO = "https://thumbnails.libretro.com/Sony - PlayStation Portable"
        const val BOX = "$LIBRETRO/Named_Boxarts/x.png"
    }
}
