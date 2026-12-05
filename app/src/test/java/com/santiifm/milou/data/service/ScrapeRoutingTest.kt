package com.santiifm.milou.data.service

import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.model.Console
import com.santiifm.milou.data.model.Manufacturer
import com.santiifm.milou.data.model.UrlEntry
import com.santiifm.milou.data.service.NpsTestList.row
import com.santiifm.milou.data.service.NpsTestList.tsv
import com.santiifm.milou.data.service.NpsTestList.zrif
import com.santiifm.milou.data.state.RescanStateHolder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Which scraper a console's source goes to ([DatabaseScrapingService.scrapeManufacturer]): a NoPayStation list (`.tsv`)
 * to [NpsTsvScrapingService], magnets and `.torrent` links to the torrent scraper and everything else to upstream's
 * directory-listing scraper, as before. The sources are on a local port.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScrapeRoutingTest {
    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    private val pages = TestPages()

    @After
    fun tearDown() {
        pages.close()
        db.close()
    }

    /** The torrent scraper over the test database. Nothing here may start a torrent session: the route says so. */
    private val torrents by lazy {
        val registry = TorrentHandleRegistry(app) { error("the torrent scraper has it") }
        TorrentScrapingService(
            TorrentMetadataFetcher(registry), TorrentFileIndexer(), db.downloadableFileDao(), RescanStateHolder(), registry,
        )
    }

    /** The app's scrapers over the test database, put together as the app's object graph does it. */
    private val scraping by lazy {
        DatabaseScrapingService_Factory.create(
            { db.downloadableFileDao() }, { torrents }, { NpsTsvScrapingService(db.psnContentDao()) },
        ).get()
    }

    private fun consoles() = runBlocking {
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
        db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
        db.consoleDao().insertConsole(ConsoleEntity(PSX, "Playstation", "sony", "[]"))
    }

    /** Scrapes one source of one console; returns the files inserted and the errors reported. */
    private fun scrape(consoleId: String, name: String, url: String): Pair<Int, List<String>> = runBlocking {
        val errors = ArrayList<String>()
        val (files, _) = scraping.scrapeManufacturer(
            Manufacturer("sony", "Sony", listOf(Console(consoleId, name, listOf(UrlEntry(url))))), errors::add,
        )
        files to errors
    }

    @Test
    fun `the app's object graph gives the scrapers the TSV one`() {
        val nps = NpsTsvScrapingService(db.psnContentDao())

        val made = DatabaseScrapingService_Factory.create({ db.downloadableFileDao() }, { torrents }, { nps }).get()

        assertSame(nps, made.npsTsvScrapingService)
    }

    @Test
    fun `tsv links are NoPayStation lists, and nothing else is`() {
        for (url in listOf(
            "https://nopaystation.com/tsv/PSV_GAMES.tsv",
            "http://example.com/lists/psv_games.TSV",
            "https://nopaystation.com/tsv/PSV_GAMES.tsv?v=2",
        )) assertTrue(url, NpsTsvScrapingService.handles(url))
        for (url in listOf(
            "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=list.tsv",
            "https://example.com/Sony.torrent",
            "https://myrient.erista.me/files/No-Intro/Sony%20-%20PlayStation%20Portable/",
            "https://example.com/tsv/",
            "ftp://example.com/PSV_GAMES.tsv",
            "file:///sdcard/PSV_GAMES.tsv",
            "not a link.tsv",
        )) assertFalse(url, NpsTsvScrapingService.handles(url))
    }

    @Test
    fun `a PS Vita list goes to the TSV scraper`() = runBlocking {
        consoles()
        pages.serve(
            "/tsv/PSV_GAMES.tsv",
            tsv(
                row("PCSA00011", "US", "Gravity Rush™", zrif(11), contentId = "UP9000-PCSA00011_00-PDUSAP1648614961", size = "1522876960"),
                row("PCSE00999", "US", "100% Orange Juice", zrif(12)),
                row("PCSE00997", "US", "Odd 50%41 Name", zrif(14)),
                row("PCSE00998", "US", "Card Only", zrif(13), link = "CART ONLY"),
            ),
        )

        val (files, errors) = scrape(VITA, "Playstation Vita", pages.url("/tsv/PSV_GAMES.tsv"))

        assertEquals(emptyList<String>(), errors)
        assertEquals(3, files)
        val gravity = db.browseDao().byFileName(VITA, "Gravity Rush (USA).pkg")!!
        assertEquals("Gravity Rush", gravity.title)
        assertEquals("|USA|", gravity.regions)
        assertEquals("http://zeus.dl.playstation.net/cdn/fake/PCSA00011.pkg", gravity.downloadUrl)
        assertEquals(1_522_876_960L, gravity.fileSize)
        assertEquals("pkg", gravity.fileExtension)
        assertEquals("GAME", gravity.contentType)
        assertFalse("an HTTP file, not a torrent", gravity.isTorrent)
        val content = db.psnContentDao().byFileId(gravity.id)!!
        assertEquals("PCSA00011", content.titleId)
        assertEquals("UP9000-PCSA00011_00-PDUSAP1648614961", content.contentId)
        assertEquals(zrif(11), content.zrif)
        db.openHelper.readableDatabase.query("SELECT tag FROM downloadable_file_tags WHERE fileId = ${gravity.id} ORDER BY tag").use { c ->
            assertEquals(listOf("Game", "USA"), generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList())
        }
        db.openHelper.readableDatabase
            .query("SELECT rowid FROM downloadable_files_fts WHERE downloadable_files_fts MATCH 'gravity'")
            .use { assertEquals("searchable", 1, it.count) }

        // A '%' in a name survives the HTTP files' URL-decoding of their names, even one that looks like an escape.
        val juice = db.browseDao().byFileName(VITA, "100%25 Orange Juice (USA).pkg")!!
        assertEquals("100% Orange Juice (USA).pkg", juice.leafName)
        assertEquals("100% Orange Juice", juice.title)
        val odd = db.browseDao().byFileName(VITA, "Odd 50%2541 Name (USA).pkg")!!
        assertEquals("Odd 50%41 Name (USA).pkg", odd.leafName)
        assertEquals("Odd 50%41 Name", odd.title)
        assertEquals(3, db.psnContentDao().count())
    }

    @Test
    fun `magnets still go to the torrent scraper`() {
        consoles()

        val (files, errors) = scrape(PSX, "Playstation", "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567")

        assertEquals(0, files)
        assertEquals(listOf("Failed to scrape Playstation: the torrent scraper has it"), errors)
        assertEquals(0, runBlocking { db.psnContentDao().count() })
    }

    @Test
    fun `a directory listing still goes to the HTML scraper`() {
        consoles()
        pages.serve(
            "/files/",
            """<html><body><table><tr><td class="link"><a href="Game%20%28USA%29.zip" title="Game (USA).zip">""" +
                """Game (USA).zip</a></td><td class="size">1.0 MiB</td></tr></table></body></html>""",
            type = "text/html; charset=utf-8",
        )

        val (files, errors) = scrape(PSX, "Playstation", pages.url("/files/"))

        assertEquals(emptyList<String>(), errors)
        assertEquals(1, files)
        val game = runBlocking { db.browseDao().byFileName(PSX, "Game%20%28USA%29.zip") }!!
        assertEquals(pages.url("/files/Game%20%28USA%29.zip"), game.downloadUrl)
        assertEquals("Game", game.title)
        assertEquals(0, runBlocking { db.psnContentDao().count() })
    }

    private companion object {
        const val VITA = "sony_playstation_vita"
        const val PSX = "sony_playstation"
    }
}
