package com.santiifm.milou.data.service

import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.model.Console
import com.santiifm.milou.data.model.Manufacturer
import com.santiifm.milou.data.model.UrlEntry
import com.santiifm.milou.data.service.NpsTestList.HEADER
import com.santiifm.milou.data.service.NpsTestList.row
import com.santiifm.milou.data.service.NpsTestList.tsv
import com.santiifm.milou.data.service.NpsTestList.zrif
import com.santiifm.milou.data.state.RescanStateHolder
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
import org.robolectric.shadows.ShadowLog
import java.io.ByteArrayOutputStream
import java.io.PrintStream

/**
 * A zRIF is a game's licence: it is never logged and never put in a URL (research/vita.md 7.3). A PS Vita list goes
 * through the scrapers the way a start-up scrape sends it, with rows that are read, rows that are left out, a list that
 * isn't one, a server error and a failed insert; everything logged (logcat and the console), every error message
 * shown and every catalog link and name is then searched for the fake zRIFs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ZrifNotLoggedTest {
    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    private val pages = TestPages()
    private val console = ByteArrayOutputStream()
    private val out = System.out
    private val err = System.err

    @Before
    fun setUp() {
        ShadowLog.clear()
        val tee = PrintStream(console, true)
        System.setOut(tee)
        System.setErr(tee)
    }

    @After
    fun tearDown() {
        System.setOut(out)
        System.setErr(err)
        pages.close()
        db.close()
    }

    @Test
    fun `no zRIF reaches the log, the console, an error message or a link`() = runBlocking {
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
        db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
        pages.serve(
            "/ok/PSV_GAMES.tsv",
            tsv(
                row("PCSA00011", "US", "Gravity Rush", zrif(1)),
                row("PCSA00015", "US", "WipEout 2048", zrif(2)),
                row("PCSE00003", "US", "No Link", zrif(3), link = "MISSING"),
                row("PCSE00004", "US", "Card Only", zrif(4), link = "CART ONLY"),
                row("PCSA00011", "US", "Gravity Rush", zrif(5)),
                row("PCSE00006", "US", "Odd Content", zrif(6), contentId = "UP9000/PCSE00006"),
                row("??", "US", "Odd Title", zrif(7)),
            ),
        )
        pages.serve("/broken/PSV_GAMES.tsv", tsv(row("PCSE00008", "US", "Broken", zrif(8)).take(5), columns = HEADER.take(5)))
        pages.serve("/gone/PSV_GAMES.tsv", "Server error: ${zrif(9)}", status = 500)
        pages.serve("/elsewhere/PSV_GAMES.tsv", tsv(row("PCSE00010", "US", "Nowhere", zrif(10))))
        // The DLC lists beside the games': one read (a DLC left out as another game's), one a server error.
        pages.serve(
            "/ok/PSV_DLCS.tsv",
            tsv(
                row("PCSA00011", "US", "Costume Pack", zrif(11), contentId = "UP9000-PCSA00011_00-GRAVITYDLC000001"),
                row("PCSA00011", "US", "Odd Pack", zrif(12), contentId = "UP9000-PCSA00099_00-GRAVITYDLC000002"),
            ),
        )
        pages.serve("/dlcgone/PSV_GAMES.tsv", tsv(row("PCSE00020", "US", "Lone Game", zrif(13))))
        pages.serve("/dlcgone/PSV_DLCS.tsv", "Server error: ${zrif(14)}", status = 500)
        val zrifs = (1..14).map(::zrif)

        val registry = TorrentHandleRegistry(app) { error("no torrent here") }
        val scraping = DatabaseScrapingService(
            db.downloadableFileDao(),
            TorrentScrapingService(TorrentMetadataFetcher(registry), TorrentFileIndexer(), db.downloadableFileDao(), RescanStateHolder(), registry),
        ).apply { npsTsvScrapingService = NpsTsvScrapingService(db.psnContentDao(), { NpsTsvScrapingService.connect(it) }, 2, 0) }
        val errors = ArrayList<String>()
        suspend fun scrape(consoleId: String, path: String) = scraping.scrapeManufacturer(
            Manufacturer("sony", "Sony", listOf(Console(consoleId, "Playstation Vita", listOf(UrlEntry(pages.url(path)))))),
            errors::add,
        )

        scrape(VITA, "/ok/PSV_GAMES.tsv")
        scrape(VITA, "/broken/PSV_GAMES.tsv")
        scrape(VITA, "/gone/PSV_GAMES.tsv")
        scrape(VITA, "/dlcgone/PSV_GAMES.tsv") // the games are read, the DLC list isn't: logged, not an error
        scrape("sony_not_in_the_database", "/elsewhere/PSV_GAMES.tsv") // the insert fails: no such console

        // The scrapes did what they should, so there was something to leak.
        assertEquals(listOf(zrif(1), zrif(2)), listOf("PCSA00011", "PCSA00015").map { db.psnContentDao().byTitleId(it).single().zrif })
        assertEquals(errors.toString(), 3, errors.size)
        assertTrue(errors[0], errors[0].startsWith("Failed to scrape Playstation Vita: Not a NoPayStation list: no \"Content ID\" column"))
        assertTrue(errors[1], errors[1].startsWith("Failed to scrape Playstation Vita: HTTP 500 from http://"))
        assertTrue(errors[2], errors[2].contains("FOREIGN KEY constraint failed"))
        val logged = ShadowLog.getLogs().joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" }
        assertTrue(logged, logged.contains("Playstation Vita: 2 titles from the NoPayStation list; left out: 2 without a PKG, 1 with an odd title id, 1 with an odd content id, 1 repeated"))

        System.out.flush()
        val printed = console.toString()
        val links = db.openHelper.readableDatabase.query("SELECT downloadUrl || ' ' || fileName || ' ' || name FROM downloadable_files").use { c ->
            generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
        }
        val rows = db.psnContentDao().byTitleId("PCSA00011") + db.psnContentDao().byTitleId("PCSA00015") +
            db.psnContentDao().dlcOf(VITA, "PCSA00011")
        assertEquals("the DLC list was read", listOf(zrif(11)), db.psnContentDao().dlcOf(VITA, "PCSA00011").map { it.zrif })
        for (z in zrifs) {
            assertFalse("zRIF in the log:\n$logged", logged.contains(z))
            assertFalse("zRIF on the console:\n$printed", printed.contains(z))
            assertFalse("zRIF in an error message: $errors", errors.any { it.contains(z) })
            assertFalse("zRIF in a link or name: $links", links.any { it.contains(z) })
            assertFalse("zRIF in a row's toString(): $rows", rows.any { it.toString().contains(z) })
        }
    }

    private companion object {
        const val VITA = "sony_playstation_vita"
    }
}
