package com.santiifm.milou.store.ui.bottom

import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.SearchZone
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.TapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomViewTest {
    private val ff7 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VII", size = CatalogFixtures.FF7_USA_SIZE)
    private val ff7Versions = VersionGrouper.group(CatalogFixtures.FF7.map { (n, s, src) -> CatalogFixtures.file(n, s, src) })

    private val VITA = "sony_playstation_vita"

    private fun press(s: StoreState, vararg buttons: Button) = buttons.fold(s) { acc, b -> StoreReducer.reduce(acc, StoreInput.Press(b)).state }

    @Test
    fun `a game's page gives the install panel`() {
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff7))))
        s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ff7.key, ff7Versions, null)).state
        val panel = (BottomView.of(s) as BottomView.Install).panel
        assertEquals("Final Fantasy VII", panel.title)
        assertEquals(listOf("USA"), panel.versions?.map { it.label })
        assertEquals(ff7Versions.others.size, panel.others)
        assertTrue("FF7 has files that aren't versions", panel.others > 0)
        assertEquals(CatalogFixtures.FF7_USA_SIZE, (panel.action as ActionState.Get).size)
    }

    @Test
    fun `the install panel waits for the versions, without making any up`() {
        val s = StoreFixtures.loaded().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff7))))
        assertNull((BottomView.of(s) as BottomView.Install).panel.versions)
    }

    @Test
    fun `the install panel marks the version X selected`() {
        val ct = StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger", versions = 2)
        val two = VersionGrouper.group(
            listOf(
                CatalogFixtures.file("Chrono Trigger (USA).sfc", 4_194_304, consoleId = StoreFixtures.SNES),
                CatalogFixtures.file("Chrono Trigger (Japan).sfc", 3_145_728, consoleId = StoreFixtures.SNES),
            ),
        )
        var s = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ct))))
        s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ct.key, two, null)).state
        fun selected(s: StoreState) = (BottomView.of(s) as BottomView.Install).panel.versions!!.indexOfFirst { it.selected }
        assertEquals(0, selected(s))
        s = press(s, Button.X)
        assertEquals(1, selected(s))
        assertEquals(3_145_728L, ((BottomView.of(s) as BottomView.Install).panel.action as ActionState.Get).size)
    }

    @Test
    fun `the install panel says where the selected version installs, or where the library has it`() {
        val ff8 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VIII", versions = 2)
        val two = VersionGrouper.group(
            listOf("USA", "Japan").flatMap { region ->
                (1..2).map { CatalogFixtures.file("Final Fantasy VIII ($region) (Disc $it).7z", 400_000_000) }
            },
        )
        val facts = GameFacts(
            installsTo = "ROMs/psx/Final Fantasy VIII (USA)",
            installed = mapOf("Final Fantasy VIII (Japan)" to "ROMs/psx/FF8 JP.m3u"),
            installsToOf = mapOf(
                "Final Fantasy VIII (USA)" to "ROMs/psx/Final Fantasy VIII (USA)",
                "Final Fantasy VIII (Japan)" to "ROMs/psx/Final Fantasy VIII (Japan)",
            ),
        )
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(ff8))))
        s = StoreReducer.reduce(s, StoreInput.VersionsLoaded(ff8.key, two, facts)).state
        fun panel(s: StoreState) = (BottomView.of(s) as BottomView.Install).panel
        assertEquals(listOf("USA", "Japan"), panel(s).versions?.map { it.label })
        assertEquals("ROMs/psx/Final Fantasy VIII (USA)", panel(s).installsTo)
        assertNull(panel(s).installedIn)
        s = press(s, Button.X)
        assertEquals("ROMs/psx/Final Fantasy VIII (Japan)", panel(s).installsTo)
        assertEquals("ROMs/psx/FF8 JP.m3u", panel(s).installedIn)
    }

    @Test
    fun `a console's page says where its games go, as the library maps it`() {
        val consoles = listOf(
            StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 12, installsTo = "Emulation/roms/my psp"),
            StoreConsole(VITA, "PlayStation Vita", "VITA", 3, installsTo = null),
        )
        fun panel(consoleId: String, loaded: Boolean): ConsolePanelModel {
            val s = StoreReducer.reduce(
                StoreState(),
                StoreInput.CatalogLoaded(emptyList(), emptyList(), if (loaded) consoles else emptyList(), emptyList(), emptyList()),
            ).state.copy(stack = listOf(Page.ConsolePage(consoleId)))
            return (BottomView.of(s) as BottomView.Console).console
        }
        assertEquals("Emulation/roms/my psp", panel(StoreFixtures.PSP, loaded = true).folder)
        assertNull("its emulator installs them", panel(VITA, loaded = true).folder)
        assertEquals("a guess until the consoles are loaded", "ROMs/psp", panel(StoreFixtures.PSP, loaded = false).folder)
    }

    @Test
    fun `the selected version's tile is always on the screen, in whole rows`() {
        assertEquals(0..5, InstallPanelModel.shownVersions(8, 0))
        assertEquals("the selected row in the middle", 2..7, InstallPanelModel.shownVersions(12, 4))
        assertEquals("the last rows", 2..7, InstallPanelModel.shownVersions(8, 7))
        assertEquals(2..6, InstallPanelModel.shownVersions(7, 6))
        assertEquals(0..1, InstallPanelModel.shownVersions(2, 1))
        assertEquals("one column beside the similar games: three rows", 4..6, InstallPanelModel.shownVersions(8, 5, cols = 1))
        assertEquals(0..2, InstallPanelModel.shownVersions(8, 0, cols = 1))
        for (count in 1..20) for (sel in 0 until count) {
            val r = InstallPanelModel.shownVersions(count, sel)
            assertTrue("$count/$sel: $r", sel in r && r.first % 2 == 0 && r.first >= 0 && r.last < count)
            val rows = (count + 1) / 2
            assertEquals("$count/$sel: $r, as many rows as fit", minOf(InstallPanelModel.SHOWN / 2, rows), (r.count() + 1) / 2)
            assertTrue("$count/$sel: $r ends with a row", r.last == count - 1 || r.last % 2 == 1)
        }
    }

    @Test
    fun `a shelf gives the details of the game under the cursor`() {
        var s = StoreFixtures.loaded()
        s = press(s, Button.DOWN, Button.DOWN) // the PlayStation Portable shelf
        val first = (BottomView.of(s) as BottomView.Details).details
        assertEquals(StoreReducer.current(s), first.item)
        assertEquals(StoreReducer.current(s)?.parts?.title, first.title)
        s = press(s, Button.RIGHT)
        val next = (BottomView.of(s) as BottomView.Details).details
        assertEquals(StoreReducer.current(s), next.item)
        assertTrue("the details follow the cursor", next.item != first.item)
    }

    @Test
    fun `search gives the keyboard, with the controller's key while it types on them`() {
        var s = StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Tap(TapTarget.Search)).state
        var k = (BottomView.of(s) as BottomView.Keyboard).keyboard
        assertEquals(StoreReducer.KEYS, k.keys)
        assertNull("no key is the controller's while it's on the field", k.focus)
        assertNull("nothing to open before a word is typed", k.topResult)
        s = s.copy(stack = s.stack.dropLast(1) + (s.top as Page.SearchPage).copy(zone = SearchZone.KEYS, keyRow = 2, keyCol = 3))
        k = (BottomView.of(s) as BottomView.Keyboard).keyboard
        assertEquals(2 to 3, k.focus)
        for (ch in "chrono") s = StoreReducer.reduce(s, StoreInput.Typed(ch)).state
        val found = listOf(StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger")), StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Cross")))
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("chrono", found)).state
        k = (BottomView.of(s) as BottomView.Keyboard).keyboard
        assertEquals("chrono", k.query)
        assertEquals("Chrono Trigger", k.topResult?.parts?.title)
        assertEquals(2, k.resultCount)
    }

    @Test
    fun `the Downloads tab gives the strip in the tab's order, with the cursor's download marked`() {
        fun dl(title: String, phase: DownloadPhase, position: Int = 0) = GameDownload(
            key = GameKey(StoreFixtures.PSP, title.lowercase()), name = "$title (USA)", phase = phase,
            progress = 0.25f, doneBytes = 250_000_000L, totalBytes = 1_000_000_000L, position = position, speed = 0f,
            files = emptyList(),
        )
        var s = StoreReducer.reduce(
            StoreFixtures.loaded(),
            StoreInput.DownloadsChanged(listOf(dl("LocoRoco", DownloadPhase.DOWNLOADING), dl("Daxter", DownloadPhase.QUEUED, 1))),
        ).state
        s = s.copy(tab = Tab.DOWNLOADS)
        var strip = (BottomView.of(s) as BottomView.Downloads).strip
        assertEquals("LocoRoco", strip.current?.title)
        assertEquals("25% · 0.25 GB of 1.00 GB", strip.current?.line)
        assertEquals(listOf("LocoRoco", "Daxter"), strip.items.map { it.title })
        s = press(s, Button.DOWN)
        strip = (BottomView.of(s) as BottomView.Downloads).strip
        assertEquals("Daxter", strip.current?.title)
        assertEquals("#1 in line", strip.current?.line)
        assertEquals("the rows stay where they are", listOf("LocoRoco", "Daxter"), strip.items.map { it.title })
    }

    @Test
    fun `the strip shows the rows around the cursor`() {
        assertEquals(0 until 3, DownloadsStripModel.shown(3, 2, rows = 5))
        assertEquals(0 until 5, DownloadsStripModel.shown(8, 0, rows = 5))
        assertEquals(2 until 7, DownloadsStripModel.shown(8, 4, rows = 5))
        assertEquals(3 until 8, DownloadsStripModel.shown(8, 7, rows = 5))
        assertEquals("no cursor: the first rows", 0 until 6, DownloadsStripModel.shown(8, -1, rows = 6))
    }

    private val desc = "A rolling, singing planet of LocoRoco wakes up to an attack from the Moja troop."

    @Test
    fun `the details have the game's meta line and description`() {
        var s = StoreFixtures.loaded()
        val item = StoreReducer.current(s)!!
        s = StoreReducer.reduce(
            s, StoreInput.MetaLoaded(mapOf(item.gameKey!! to GameMeta("Platformer", "2006", "Japan Studio", "Sony", desc))),
        ).state
        val d = (BottomView.of(s) as BottomView.Details).details
        assertEquals("Platformer · 2006 · Japan Studio / Sony", d.meta)
        assertEquals(desc, d.description)
        val none = (BottomView.of(StoreFixtures.loaded()) as BottomView.Details).details
        assertNull(none.meta)
        assertNull(none.description)
    }

    @Test
    fun `the keyboard's head says what Search finds, the top result, or that nothing matches, and its hints follow the pad`() {
        val consoles = listOf(StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 1_843), StoreConsole(StoreFixtures.SNES, "Super Nintendo", "SNES", 3_512))
        var s = StoreReducer.reduce(StoreState(), StoreInput.CatalogLoaded(StoreFixtures.featured, StoreFixtures.shelves, consoles, emptyList(), emptyList())).state
        s = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.Search)).state
        fun k() = (BottomView.of(s) as BottomView.Keyboard).keyboard
        assertEquals(KeyboardHead.Prompt(1_843 + 3_512), k().head)
        assertEquals(listOf("A" to "Use the keys", "▼" to "Consoles", "B" to "Close"), k().hints)

        for (ch in "chrono") s = StoreReducer.reduce(s, StoreInput.Typed(ch)).state
        assertEquals("the first results are on their way", KeyboardHead.Waiting, k().head)
        val trigger = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger"))
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("chrono", listOf(trigger, StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Cross"))))).state
        s = StoreReducer.reduce(s, StoreInput.MetaLoaded(mapOf(trigger.gameKey!! to GameMeta(year = "1995")))).state
        assertEquals(KeyboardHead.Top(trigger, "Super Nintendo · 1995", more = 1), k().head)
        assertEquals(listOf("A" to "Use the keys", "▼" to "Results", "B" to "Close"), k().hints)

        s = StoreReducer.reduce(s, StoreInput.Typed('x')).state
        s = StoreReducer.reduce(s, StoreInput.SearchLoaded("chronox", emptyList())).state
        assertEquals(KeyboardHead.NoMatches, k().head)
        assertEquals(listOf("A" to "Use the keys", "B" to "Close"), k().hints)

        s = s.copy(stack = s.stack.dropLast(1) + (s.top as Page.SearchPage).copy(zone = SearchZone.KEYS))
        assertEquals(listOf("A" to "Type", "X" to "Delete", "Y" to "Space", "B" to "Done"), k().hints)
    }

    private fun dl(title: String, phase: DownloadPhase, position: Int = 0) = GameDownload(
        key = GameKey(StoreFixtures.PSP, title.lowercase()), name = "$title (USA)", phase = phase,
        progress = 0.25f, doneBytes = 250_000_000L, totalBytes = 1_000_000_000L, position = position, speed = 0f,
        files = emptyList(),
    )

    @Test
    fun `the panels have the mini strip of the first download, but not for their own game`() {
        var s = StoreReducer.reduce(
            StoreFixtures.loaded(),
            StoreInput.DownloadsChanged(listOf(dl("Daxter", DownloadPhase.QUEUED, 1), dl("LocoRoco", DownloadPhase.DOWNLOADING))),
        ).state
        val strip = BottomView.miniStrip(s, BottomView.of(s))!!
        assertEquals("the one downloading, before the one in line", "LocoRoco", strip.item.parts.title)
        assertEquals("25%", strip.percent)
        assertEquals(1, strip.more)

        val loco = s.data.downloadRows.flatMap { it.items }.first { it.parts.title == "LocoRoco" }
        val page = s.copy(stack = listOf(Page.GamePage(loco)))
        assertNull("the game's own page shows its download", BottomView.miniStrip(page, BottomView.of(page)))

        assertNull(BottomView.miniStrip(s.copy(tab = Tab.DOWNLOADS), BottomView.of(s.copy(tab = Tab.DOWNLOADS))))
        s = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.Search)).state
        assertNull(BottomView.miniStrip(s, BottomView.of(s)))
        assertNull("nothing under way", BottomView.miniStrip(StoreFixtures.loaded(), BottomView.of(StoreFixtures.loaded())))
    }

    @Test
    fun `a console's page gives its panel, with the game under the cursor`() {
        val games = listOf("Chrono Trigger", "EarthBound", "Super Metroid").map { StoreFixtures.game(StoreFixtures.SNES, it) }
        var s = StoreFixtures.loaded().copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES)))
        s = StoreReducer.reduce(s, StoreInput.ConsoleLoaded(StoreFixtures.SNES, 0, games, complete = true)).state
        var c = (BottomView.of(s) as BottomView.Console).console
        assertEquals(StoreFixtures.SNES, c.consoleId)
        assertEquals("Chrono Trigger", c.game?.title)
        s = s.copy(stack = listOf(Page.ConsolePage(StoreFixtures.SNES, cursor = 1)))
        c = (BottomView.of(s) as BottomView.Console).console
        assertEquals("EarthBound", c.game?.title)
    }
}
