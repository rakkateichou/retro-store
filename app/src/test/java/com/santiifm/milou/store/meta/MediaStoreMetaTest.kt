package com.santiifm.milou.store.meta

import android.content.Context
import androidx.room.Room
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.core.media.MediaRecord
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.store.catalog.StoreBuildEntity
import com.santiifm.milou.store.catalog.StoreGameEntity
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections

/**
 * [MediaStoreMeta], the store's side of the media index, over an in-memory database: a game page's facts, the games a
 * search names by genre or maker, and a console's index fetched when the store first shows its games (and nothing,
 * without an error, while the index isn't published).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaStoreMetaTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var db: MilouDatabase
    private lateinit var server: HttpServer
    private val served = Collections.synchronizedMap(HashMap<String, ByteArray>())
    private val requests: MutableList<String> = Collections.synchronizedList(ArrayList())
    private var now = 1_765_000_000_000L
    private lateinit var source: MediaStoreMeta

    @Before
    fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, MilouDatabase::class.java).build()
        db.consoleDao().insertConsoles(
            listOf(ConsoleEntity(PSP, "Playstation Portable", "sony", "[]"), ConsoleEntity(PSX, "Playstation", "sony", "[]"))
        )
        storeGames(PSP, "Dante's Inferno", "LocoRoco", "Persona 3 Portable", "God of War - Chains of Olympus", "Homebrew")
        storeGames(PSX, "Ape Escape")
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                requests += exchange.requestURI.path
                val body = served[exchange.requestURI.path.removePrefix("/")]
                if (body == null) {
                    exchange.sendResponseHeaders(404, -1)
                } else {
                    exchange.responseHeaders.add("ETag", "\"1\"")
                    exchange.sendResponseHeaders(200, body.size.toLong())
                    exchange.responseBody.write(body)
                }
                exchange.close()
            }
            start()
        }
        val media = MediaRepository(
            tmp.newFolder("media-index"), db.gameMetaDao(), { db.consoleDao().getConsoleById(it)?.name },
            "http://127.0.0.1:${server.address.port}/", { now },
        )
        source = MediaStoreMeta(db.gameMetaDao(), media)
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
    }

    @Test
    fun `a game page's facts are its main genre, its year, its makers and its overview`() = runBlocking {
        facts(
            PSP,
            row("dante's inferno", "|Action|Adventure|", 2010, "Artificial Mind and Movement", "Electronic Arts", "Nine circles."),
            row("locoroco", "|Platform|", 2006, "SCE Japan Studio", null, null),
            row("homebrew", "", null, " ", "", "  "),
        )
        facts(PSX, row("ape escape", "|Platform|", 1999, "SCE Japan Studio", "Sony Computer Entertainment", "Monkeys."))

        val meta = source.meta(
            listOf(key(PSP, "dante's inferno"), key(PSP, "locoroco"), key(PSP, "homebrew"), key(PSP, "persona 3 portable"),
                key(PSX, "ape escape"), key(PSX, "locoroco")),
        )

        assertEquals(
            GameMeta("Action", "2010", "Artificial Mind and Movement", "Electronic Arts", "Nine circles."),
            meta[key(PSP, "dante's inferno")],
        )
        assertEquals(GameMeta("Platform", "2006", "SCE Japan Studio", null, null), meta[key(PSP, "locoroco")])
        assertEquals("Monkeys.", meta[key(PSX, "ape escape")]?.description)
        assertEquals(
            "a row that says nothing, a game without a row, and another console's game of the same title are left out",
            setOf(key(PSP, "dante's inferno"), key(PSP, "locoroco"), key(PSX, "ape escape")), meta.keys,
        )
    }

    @Test
    fun `a search names games by a genre, a developer or a publisher, the most rated first`() = runBlocking {
        facts(
            PSP,
            row("dante's inferno", "|Action|Adventure|", 2010, "Artificial Mind and Movement", "Electronic Arts", null, ratings = 12),
            row("locoroco", "|Platform|", 2006, "SCE Japan Studio", "Sony Computer Entertainment", null, ratings = 40),
            row("persona 3 portable", "|Role-Playing|", 2009, "Atlus", "Atlus", null, ratings = 30),
            row("god of war - chains of olympus", "|Action|", 2008, "Ready at Dawn", "Sony Computer Entertainment", null, ratings = 50),
            row("not in the store any more", "|Action|", 2008, "Atlus", "Atlus", null, ratings = 99),
        )
        val dante = key(PSP, "dante's inferno")
        val loco = key(PSP, "locoroco")
        val persona = key(PSP, "persona 3 portable")
        val gow = key(PSP, "god of war - chains of olympus")

        assertEquals("a genre, the most rated first", listOf(gow, dante), source.search("action", 10))
        assertEquals("a later genre, by its start", listOf(dante), source.search("Adv", 10))
        assertEquals("a developer", listOf(persona), source.search("atlus", 10))
        assertEquals("a later word of a developer", listOf(dante), source.search("mind", 10))
        assertEquals("a later word of a developer", listOf(loco), source.search("japan", 10))
        assertEquals("a publisher", listOf(gow, loco), source.search("  sony   computer ", 10))
        assertEquals("what players call a genre", listOf(persona), source.search("RPG", 10))
        assertEquals("the limit", listOf(gow), source.search("action", 1))
        assertEquals("the middle of a word isn't a match", emptyList<GameKey>(), source.search("venture", 10))
        assertEquals("too short to search the facts", emptyList<GameKey>(), source.search("ac", 10))
        assertEquals("LIKE's wildcards are taken as they are", emptyList<GameKey>(), source.search("a_t", 10))
        assertEquals(emptyList<GameKey>(), source.search("%ction", 10))
        assertEquals("the most rated", listOf(gow, loco, persona), source.mostRated(3))
    }

    @Test
    fun `a console's facts come once its index is published, and nothing fails before`() = runBlocking {
        val dante = key(PSP, "dante's inferno")
        source.ensure(PSP)
        assertEquals("asked for the console's index", listOf("/psp.json.gz"), requests)
        assertEquals("no index yet: no facts", emptyMap<GameKey, GameMeta>(), source.meta(listOf(dante)))
        assertEquals(emptyList<GameKey>(), source.mostRated(10))
        assertEquals(emptyList<GameKey>(), source.search("action", 10))

        source.ensure(PSP)
        assertEquals("not asked again at once after a failure", 1, requests.size)

        served["psp.json.gz"] = gz(
            MediaIndexFile(
                platform = "psp", launchBox = listOf("Sony PSP"), imageBase = "https://images.launchbox-app.com/",
                keys = mapOf("dantes inferno" to 1001L), overrides = emptyMap(),
                games = mapOf(
                    1001L to MediaRecord(
                        id = 1001, name = "Dante's Inferno", year = 2010, genres = listOf("Action", "Adventure"),
                        developer = "Visceral Games", publisher = "Electronic Arts", overview = "Nine circles.", ratings = 12,
                    ),
                ),
            ),
        )
        now += MediaRepository.RETRY_MS
        source.ensure(PSP)
        assertEquals(
            GameMeta("Action", "2010", "Visceral Games", "Electronic Arts", "Nine circles."),
            source.meta(listOf(dante))[dante],
        )
        assertEquals(listOf(dante), source.mostRated(10))
        assertEquals(listOf(dante), source.search("visceral", 10))
    }

    private fun key(consoleId: String, titleKey: String) = GameKey(consoleId, titleKey)

    private fun row(
        titleKey: String, genres: String, year: Int?, developer: String?, publisher: String?, overview: String?,
        ratings: Int? = null,
    ) = GameMetaEntity(
        consoleId = "", titleKey = titleKey, lbId = titleKey.hashCode().toLong(), genres = genres, year = year,
        developer = developer, publisher = publisher, players = 1, overview = overview, videoId = null, shots = "",
        titleShot = null, box = null, ratings = ratings,
    )

    /** [rows] as [consoleId]'s imported facts. */
    private suspend fun facts(consoleId: String, vararg rows: GameMetaEntity) = db.gameMetaDao().replaceConsole(
        consoleId, rows.map { it.copy(consoleId = consoleId) },
        GameMetaImportEntity(consoleId, "psp", "sha", 1, "https://images.launchbox-app.com/", rows.size, now),
    )

    private suspend fun storeGames(consoleId: String, vararg titles: String) {
        val games = titles.mapIndexed { i, title ->
            StoreGameEntity(consoleId, title.lowercase(), title, title, i + 1L, "|USA|", 1, 0, 1, 1, 0, false)
        }
        db.storeGamesDao().replaceConsole(
            consoleId, games, emptyList(), StoreBuildEntity(consoleId, titles.size, titles.size.toLong(), 1, 1),
        )
    }

    private fun gz(index: MediaIndexFile) = ByteArrayOutputStream().also { index.writeGz(it) }.toByteArray()

    private companion object {
        const val PSP = "sony_playstation_portable"
        const val PSX = "sony_playstation"
    }
}
