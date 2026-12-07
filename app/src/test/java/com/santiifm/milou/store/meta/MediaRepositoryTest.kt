package com.santiifm.milou.store.meta

import android.content.Context
import androidx.room.Room
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.core.media.MediaRecord
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.store.catalog.StoreBuildEntity
import com.santiifm.milou.store.catalog.StoreGameEntity
import com.santiifm.milou.store.catalog.StoreGameKeyEntity
import com.santiifm.milou.store.model.GameKey
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections

/**
 * [MediaRepository] against a local server standing in for raw.githubusercontent.com, on an in-memory database with
 * store games: the first need fetches and imports, a week later a 304 keeps the file, a failure or something that
 * isn't an index keeps the last one, and a new file or new store games are imported again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: MilouDatabase
    private lateinit var server: IndexServer
    private lateinit var dir: File
    private var now = 1_765_000_000_000L
    private lateinit var media: MediaRepository

    private val dante = MediaRecord(
        id = 1001, name = "Dante's Inferno", year = 2010, genres = listOf("Action", "Adventure"),
        developer = "Artificial Mind and Movement", publisher = "Electronic Arts", players = 1, videoId = "Dante000001",
        titleShot = "t.png", shots = listOf("s1.png", "s2.jpg"), box = "b.jpg", overview = "Nine circles.",
        poster = "f.jpg",
    )
    private val loco = MediaRecord(id = 7094, name = "LocoRoco", year = 2006, genres = listOf("Platform"))
    private val v1 = index(dante, loco)

    @Before
    fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        db.consoleDao().insertConsoles(
            listOf(
                ConsoleEntity(PSP, "Playstation Portable", "sony", "[]"),
                ConsoleEntity(ROMPACKS, "Proper Romsets", "rompacks", "[]"),
            )
        )
        storeGames(builtAt = 1, "Dante's Inferno", "Unknown Homebrew")
        server = IndexServer()
        server.serve("psp.json.gz", gz(v1), "\"v1\"")
        dir = tmp.newFolder("media-index")
        media = MediaRepository(dir, db.gameMetaDao(), { db.consoleDao().getConsoleById(it)?.name }, server.base, { now })
    }

    @After
    fun tearDown() {
        server.close()
        db.close()
    }

    @Test
    fun `the first need fetches the console's file and imports its games`() = runBlocking {
        assertTrue(media.ensure(PSP))

        val meta = media.meta(GameKey(PSP, "dante's inferno"))!!
        assertEquals(1001L, meta.launchBoxId)
        assertEquals(listOf("Action", "Adventure"), meta.genres)
        assertEquals(2010, meta.year)
        assertEquals("Artificial Mind and Movement", meta.developer)
        assertEquals("Electronic Arts", meta.publisher)
        assertEquals(1, meta.players)
        assertEquals("Dante000001", meta.videoId)
        assertEquals(listOf(IMG + "s1.png", IMG + "s2.jpg"), meta.shots)
        assertEquals(IMG + "t.png", meta.titleShot)
        assertEquals(IMG + "b.jpg", meta.box)
        assertEquals(IMG + "f.jpg", meta.poster)
        assertEquals("Nine circles.", meta.overview)
        assertNull("no LaunchBox game for it", media.meta(GameKey(PSP, "unknown homebrew")))
        assertEquals(meta, media.observe(GameKey(PSP, "dante's inferno")).first())
        assertEquals(listOf("/psp.json.gz If-None-Match=null"), server.requests)
        assertArrayEquals(gz(v1), File(dir, "psp.json.gz").readBytes())
    }

    @Test
    fun `within a week the server isn't asked again`() = runBlocking {
        media.ensure(PSP)
        now += MediaRepository.REFRESH_MS - 1
        assertTrue(media.ensure(PSP))
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `a week later an unchanged file is a 304, and the file stays`() = runBlocking {
        media.ensure(PSP)
        now += MediaRepository.REFRESH_MS
        assertTrue(media.ensure(PSP))

        assertEquals("/psp.json.gz If-None-Match=\"v1\"", server.requests.last())
        assertEquals(304, server.answers.last())
        assertArrayEquals(gz(v1), File(dir, "psp.json.gz").readBytes())
        assertEquals("Artificial Mind and Movement", media.meta(GameKey(PSP, "dante's inferno"))?.developer)

        now += MediaRepository.REFRESH_MS - 1
        media.ensure(PSP)
        assertEquals("the 304 counts as a check", 2, server.requests.size)
    }

    @Test
    fun `a failed refresh keeps the last file and its games, and isn't retried at once`() = runBlocking {
        media.ensure(PSP)
        now += MediaRepository.REFRESH_MS
        server.failWith = 500
        assertTrue(media.ensure(PSP))
        assertEquals("Electronic Arts", media.meta(GameKey(PSP, "dante's inferno"))?.publisher)
        assertArrayEquals(gz(v1), File(dir, "psp.json.gz").readBytes())

        media.ensure(PSP)
        assertEquals(2, server.requests.size)
        now += MediaRepository.RETRY_MS
        media.ensure(PSP)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `something that isn't the platform's index never replaces the last one`() = runBlocking {
        media.ensure(PSP)
        for (wrong in listOf("<html>Too many requests</html>".toByteArray(), gz(v1.copy(platform = "nds")))) {
            now += MediaRepository.REFRESH_MS
            server.serve("psp.json.gz", wrong, "\"wrong\"")
            assertTrue(media.ensure(PSP))
            assertArrayEquals(gz(v1), File(dir, "psp.json.gz").readBytes())
            assertEquals(1001L, media.meta(GameKey(PSP, "dante's inferno"))?.launchBoxId)
        }
        assertFalse("nothing half-written is left", File(dir, "psp.json.gz.part").exists())
    }

    @Test
    fun `a file an app that read less checked is asked about again at once, and imported with what it has now`() = runBlocking {
        media.ensure(PSP)
        // As the app before the posters left it: no "reads", and the file without them.
        val state = File(dir, "psp.state")
        state.writeText(state.readLines().filterNot { it.startsWith("reads=") }.joinToString(System.lineSeparator()))
        server.serve("psp.json.gz", gz(index(dante.copy(poster = "new.jpg"), loco)), "\"v2\"")
        now += 1

        assertTrue(media.ensure(PSP))
        assertEquals("/psp.json.gz If-None-Match=\"v1\"", server.requests.last())
        assertEquals(IMG + "new.jpg", media.meta(GameKey(PSP, "dante's inferno"))?.poster)
        now += 1
        media.ensure(PSP)
        assertEquals("then a week as before", 2, server.requests.size)
    }

    @Test
    fun `an index fetched by an older app is reimported even when its ETag is unchanged`() = runBlocking {
        val title = "Unknown Homebrew"
        val edition = v1.copy(overrides = mapOf(title.lowercase() to dante.id), editionYears = mapOf(title.lowercase() to 2024))
        server.serve("psp.json.gz", gz(edition), "\"edition\"")
        media.ensure(PSP)
        val dao = db.gameMetaDao()
        val imported = dao.importOf(PSP)!!
        // The old reader used the bare digest and didn't import the edition year.
        dao.replaceConsole(PSP, emptyList(), imported.copy(indexSha256 = imported.indexSha256.substringBefore(':')))
        val state = File(dir, "psp.state")
        state.writeText(state.readText().replace("reads=${MediaRepository.READS}", "reads=2"))
        assertTrue(media.ensure(PSP))
        assertEquals(304, server.answers.last())
        assertEquals(2024, media.meta(GameKey(PSP, title.lowercase()))?.year)
    }

    @Test
    fun `a changed file is imported again`() = runBlocking {
        media.ensure(PSP)
        now += MediaRepository.REFRESH_MS
        server.serve("psp.json.gz", gz(index(dante.copy(developer = "Visceral Games"), loco)), "\"v2\"")
        assertTrue(media.ensure(PSP))
        assertEquals("Visceral Games", media.meta(GameKey(PSP, "dante's inferno"))?.developer)
    }

    @Test
    fun `store games built again are matched again, without the network`() = runBlocking {
        media.ensure(PSP)
        storeGames(builtAt = 2, "Dante's Inferno", "Unknown Homebrew", "LocoRoco")
        assertTrue(media.ensure(PSP))
        assertEquals(2006, media.meta(GameKey(PSP, "locoroco"))?.year)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `store games of one LaunchBox game have their console built again, once for a file`() = runBlocking {
        // "Dante's Inferno" and "Dantes Inferno": two titles, one game, built before the file was there.
        storeGames(builtAt = 1, "Dante's Inferno", "Dantes Inferno")
        val rebuilt = ArrayList<String>()
        var groups = true
        media = MediaRepository(dir, db.gameMetaDao(), { db.consoleDao().getConsoleById(it)?.name }, server.base, { now }) {
            rebuilt += it
            if (groups) storeGames(builtAt = 2, "Dante's Inferno", alias = "dantes inferno") else storeGames(3, "Dante's Inferno", "Dantes Inferno")
            true
        }

        assertTrue(media.ensure(PSP))
        assertEquals(listOf(PSP), rebuilt)
        assertEquals("what the build made is imported", 1, db.gameMetaDao().importOf(PSP)!!.matched)
        assertEquals(1001L, media.meta(GameKey(PSP, "dante's inferno"))?.launchBoxId)
        assertEquals("the other title's key finds the game's facts", 1001L, media.meta(GameKey(PSP, "dantes inferno"))?.launchBoxId)

        // The same file never builds the console again, even when a build didn't group them.
        groups = false
        storeGames(builtAt = 4, "Dante's Inferno", "Dantes Inferno")
        assertTrue(media.ensure(PSP))
        assertEquals(listOf(PSP), rebuilt)
        assertEquals(2, db.gameMetaDao().importOf(PSP)!!.matched)
    }

    @Test
    fun `without network and without a file there is nothing, until a later try works`() = runBlocking {
        server.failWith = 503
        assertFalse(media.ensure(PSP))
        assertNull(media.meta(GameKey(PSP, "dante's inferno")))

        server.failWith = null
        now += MediaRepository.RETRY_MS
        assertTrue(media.ensure(PSP))
        assertEquals(2010, media.meta(GameKey(PSP, "dante's inferno"))?.year)
    }

    @Test
    fun `the games LaunchBox users rated most come first, only store games with ratings`() = runBlocking {
        server.serve("psp.json.gz", gz(index(dante.copy(ratings = 12), loco.copy(ratings = 40))), "\"rated\"")
        storeGames(builtAt = 1, "Dante's Inferno", "Unknown Homebrew", "LocoRoco")
        media.ensure(PSP)
        val dao = db.gameMetaDao()
        assertEquals(listOf(GameKey(PSP, "locoroco"), GameKey(PSP, "dante's inferno")), dao.mostRated(10))
        assertEquals(listOf(GameKey(PSP, "locoroco")), dao.mostRated(1))

        // Built again without LocoRoco: its row stays until the next import, but the store no longer has the game.
        storeGames(builtAt = 2, "Dante's Inferno")
        assertEquals(listOf(GameKey(PSP, "dante's inferno")), dao.mostRated(10))

        server.serve("psp.json.gz", gz(index(dante, loco)), "\"unrated\"")
        now += MediaRepository.REFRESH_MS
        media.ensure(PSP)
        assertEquals("no ratings, no popularity", emptyList<GameKey>(), dao.mostRated(10))
    }

    @Test
    fun `a console whose platform has no index asks nothing`() = runBlocking {
        assertFalse(media.ensure(ROMPACKS))
        assertFalse(media.ensure("not_a_console"))
        assertEquals(emptyList<String>(), server.requests)
    }

    @Test
    fun `a console added by hand finds its platform's index by its name`() = runBlocking {
        db.consoleDao().insertConsoles(listOf(ConsoleEntity("custom_1", "PSP", "custom", "[]")))
        assertEquals("psp", media.platformOf("custom_1"))
    }

    /** [titles] as [PSP]'s store games, built at [builtAt]. */
    /** [titles] as store games; [alias], a key of the first (another title of it). */
    private suspend fun storeGames(builtAt: Long, vararg titles: String, alias: String? = null) {
        val games = titles.mapIndexed { i, title ->
            StoreGameEntity(PSP, title.lowercase(), title, title, i + 1L, "|USA|", 1, 0, 1, 1, 0, false)
        }
        val keys = listOfNotNull(alias?.let { StoreGameKeyEntity(PSP, it, titles[0].lowercase()) })
        db.storeGamesDao().replaceConsole(PSP, games, keys, StoreBuildEntity(PSP, titles.size, titles.size.toLong(), 1, builtAt))
    }

    private fun index(vararg games: MediaRecord) = MediaIndexFile(
        platform = "psp", launchBox = listOf("Sony PSP", "Sony PSP Minis"), imageBase = IMG,
        keys = mapOf("dantes inferno" to 1001L, "locoroco" to 7094L), overrides = emptyMap(),
        games = games.associateBy { it.id },
    )

    private fun gz(index: MediaIndexFile) = ByteArrayOutputStream().also { index.writeGz(it) }.toByteArray()

    /** Files by path, each with an ETag; a matching If-None-Match gets a 304. */
    private class IndexServer : AutoCloseable {
        private val files = Collections.synchronizedMap(HashMap<String, Pair<ByteArray, String>>())
        @Volatile var failWith: Int? = null
        /** "<path> If-None-Match=<value>" per request. */
        val requests: MutableList<String> = Collections.synchronizedList(ArrayList())
        val answers: MutableList<Int> = Collections.synchronizedList(ArrayList())

        private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                val path = exchange.requestURI.path
                val tag = exchange.requestHeaders.getFirst("If-None-Match")
                requests += "$path If-None-Match=$tag"
                val file = files[path.removePrefix("/")]
                val code = when {
                    failWith != null -> failWith!!
                    file == null -> 404
                    tag != null && tag == file.second -> 304
                    else -> 200
                }
                answers += code
                if (code == 200) {
                    exchange.responseHeaders.add("ETag", file!!.second)
                    exchange.sendResponseHeaders(200, file.first.size.toLong())
                    exchange.responseBody.write(file.first)
                } else {
                    exchange.sendResponseHeaders(code, -1)
                }
                exchange.close()
            }
            start()
        }

        val base get() = "http://127.0.0.1:${server.address.port}/"

        fun serve(path: String, body: ByteArray, etag: String) {
            files[path] = body to etag
        }

        override fun close() = server.stop(0)
    }

    private companion object {
        const val PSP = "sony_playstation_portable"
        const val ROMPACKS = "rompacks_proper_romsets"
        const val IMG = "https://images.launchbox-app.com/"
    }
}
