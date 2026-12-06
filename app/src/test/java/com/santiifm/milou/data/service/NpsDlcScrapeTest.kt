package com.santiifm.milou.data.service

import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.model.Console
import com.santiifm.milou.data.model.UrlEntry
import com.santiifm.milou.data.service.NpsTestList.row
import com.santiifm.milou.data.service.NpsTestList.tsv
import com.santiifm.milou.data.service.NpsTestList.zrif
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * NoPayStation's DLC list, scraped beside the games' list it sits next to (`PSV_DLCS.tsv` for `PSV_GAMES.tsv`): its
 * DLC go into `psn_dlc` by their games' title ids, so a game's catalog file finds its DLC through its `psn_content`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NpsDlcScrapeTest {
    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    private val pages = TestPages()
    private val dao = db.psnContentDao()
    private val nps = NpsTsvScrapingService(dao, { NpsTsvScrapingService.connect(it) }, 2, 0)
    private val console = Console(VITA, "Playstation Vita", emptyList())

    @After
    fun tearDown() {
        pages.close()
        db.close()
    }

    private val dlcHeader = listOf(
        "Title ID", "Region", "Name", "PKG direct link", "zRIF", "Content ID", "Last Modification Date", "File Size", "SHA256",
    )

    private fun dlcRow(titleId: String, name: String, contentId: String, zrif: String) = listOf(
        titleId, "US", name, "http://zeus.dl.playstation.net/cdn/fake/$contentId.pkg", zrif, contentId, "2019-03-04 11:49:55",
        "102400", "",
    )

    private fun scrape(path: String) = runBlocking { nps.scrapeAndInsert(UrlEntry(pages.url(path)), console) }

    private fun setUpConsole() = runBlocking {
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
        db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
    }

    @Test
    fun `the DLC list beside the games' is read, each DLC linked to its game by title id`() = runBlocking {
        setUpConsole()
        pages.serve("/tsv/PSV_GAMES.tsv", tsv(row("PCSA00011", "US", "Gravity Rush", zrif(1), contentId = "UP9000-PCSA00011_00-PDUSAP1648614961")))
        pages.serve(
            "/tsv/PSV_DLCS.tsv",
            tsv(
                dlcRow("PCSA00011", "Gravity Rush: Costume Pack", "UP9000-PCSA00011_00-GRAVITYDLC000001", zrif(2)),
                dlcRow("PCSA00011", "No Licence", "UP9000-PCSA00011_00-GRAVITYDLC000002", "MISSING"),
                dlcRow("PCSA00015", "WipEout Pack", "UP9000-PCSA00015_00-WIPEOUTDLC000001", zrif(3)),
                columns = dlcHeader,
            ),
        )
        ShadowLog.clear()

        scrape("/tsv/PSV_GAMES.tsv")

        val game = db.browseDao().byFileName(VITA, "Gravity Rush (USA).pkg")!!
        val titleId = dao.byFileId(game.id)!!.titleId
        val dlc = dao.dlcOf(VITA, titleId)
        assertEquals(listOf("Gravity Rush - Costume Pack"), dlc.map { it.name })
        assertEquals("UP9000-PCSA00011_00-GRAVITYDLC000001", dlc.single().contentId)
        assertEquals("GRAVITYDLC000001", dlc.single().folder)
        assertEquals(zrif(2), dlc.single().zrif)
        assertEquals(102_400L, dlc.single().fileSize)
        assertEquals("another game's DLC is its own", listOf("WipEout Pack"), dao.dlcOf(VITA, "PCSA00015").map { it.name })
        val logged = ShadowLog.getLogs().joinToString("\n") { it.msg.orEmpty() }
        assertTrue(logged, logged.contains("Playstation Vita: 2 DLC from the NoPayStation DLC list; left out: 1 without a licence"))

        // A rescan replaces them; a DLC list that can't be read leaves them, and the games, as they were.
        pages.serve("/tsv/PSV_DLCS.tsv", tsv(dlcRow("PCSA00011", "New Pack", "UP9000-PCSA00011_00-GRAVITYDLC000003", zrif(4)), columns = dlcHeader))
        scrape("/tsv/PSV_GAMES.tsv")
        assertEquals(listOf("New Pack"), dao.dlcOf(VITA, "PCSA00011").map { it.name })
        assertEquals(1, dao.dlcCount())
        pages.serve("/tsv/PSV_DLCS.tsv", "not a list")
        val (files, _) = scrape("/tsv/PSV_GAMES.tsv")
        assertEquals(1, files)
        assertEquals(listOf("New Pack"), dao.dlcOf(VITA, "PCSA00011").map { it.name })
    }

    @Test
    fun `only a games list has a DLC list beside it`() {
        assertEquals("https://nopaystation.com/tsv/PSV_DLCS.tsv", NpsTsvScrapingService.dlcListOf("https://nopaystation.com/tsv/PSV_GAMES.tsv"))
        assertEquals("http://127.0.0.1:1/a/PSV_DLCS.tsv", NpsTsvScrapingService.dlcListOf("http://127.0.0.1:1/a/psv_games.TSV"))
        assertNull(NpsTsvScrapingService.dlcListOf("https://nopaystation.com/tsv/PSV_DLCS.tsv"))
        assertNull(NpsTsvScrapingService.dlcListOf("https://example.com/lists/vita.tsv"))
    }

    @Test
    fun `a games list without a DLC list beside it still scrapes, at once`() = runBlocking {
        setUpConsole()
        pages.serve("/only/PSV_GAMES.tsv", tsv(row("PCSA00011", "US", "Gravity Rush", zrif(1))))

        val (files, _) = scrape("/only/PSV_GAMES.tsv")

        assertEquals(1, files)
        assertEquals(0, dao.dlcCount())
    }

    @Test
    fun `a DLC's zRIF is never logged and never in its toString`() = runBlocking {
        setUpConsole()
        pages.serve("/z/PSV_GAMES.tsv", tsv(row("PCSA00011", "US", "Gravity Rush", zrif(1))))
        pages.serve(
            "/z/PSV_DLCS.tsv",
            tsv(
                dlcRow("PCSA00011", "Pack", "UP9000-PCSA00011_00-GRAVITYDLC000001", zrif(5)),
                dlcRow("PCSA00011", "Pack Again", "UP9000-PCSA00011_00-GRAVITYDLC000001", zrif(6)),
                dlcRow("PCSA00011", "Odd", "UP9000-PCSA00099_00-GRAVITYDLC000002", zrif(7)),
                columns = dlcHeader,
            ),
        )
        ShadowLog.clear()

        scrape("/z/PSV_GAMES.tsv")

        val logged = ShadowLog.getLogs().joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" }
        val rows = dao.dlcOf(VITA, "PCSA00011")
        assertEquals(zrif(5), rows.single().zrif)
        for (z in listOf(zrif(5), zrif(6), zrif(7))) {
            assertTrue("zRIF in the log:\n$logged", !logged.contains(z))
            assertTrue("zRIF in a row's toString(): $rows", rows.none { it.toString().contains(z) })
        }
    }

    private companion object {
        const val VITA = "sony_playstation_vita"
    }
}
