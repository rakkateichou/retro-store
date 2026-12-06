package com.santiifm.milou.store.ui.bottom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.TextClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import com.santiifm.milou.store.input.HandUp
import androidx.compose.ui.test.performClick
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bottom screen as the Thor's 538 x 468 dp display shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w538dp-h468dp-land")
class InstallPanelTest {
    @get:Rule
    val rule = createComposeRule()

    private val ff7 = StoreFixtures.game(StoreFixtures.PSX, "Final Fantasy VII", size = CatalogFixtures.FF7_USA_SIZE)
    private val ff7Versions = VersionGrouper.group(CatalogFixtures.FF7.map { (n, s, src) -> CatalogFixtures.file(n, s, src) })
    private val ct = StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger", versions = 2)
    private val ctVersions = VersionGrouper.group(
        listOf(
            CatalogFixtures.file("Chrono Trigger (USA).sfc", 4_194_304, consoleId = StoreFixtures.SNES),
            CatalogFixtures.file("Chrono Trigger (Japan).sfc", 3_145_728, consoleId = StoreFixtures.SNES),
        ),
    )

    private val sent = mutableListOf<StoreInput>()
    private var state by mutableStateOf(StoreState())

    /** Shows [start] on the bottom screen; every input is recorded and reduced, as the activity's model does. */
    private fun show(start: StoreState) {
        state = start
        rule.setContent {
            RetroStoreTheme {
                StoreBottomScreen(state) { input ->
                    sent += input
                    state = StoreReducer.reduce(state, input).state
                }
            }
        }
    }

    /** [game]'s page with its [versions], and [similar] games like it once found (null: still being found). */
    private fun page(game: Game, versions: GameVersions, similar: List<Game>? = emptyList()): StoreState {
        val s = StoreFixtures.loaded().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(game))))
        val loaded = StoreReducer.reduce(s, StoreInput.VersionsLoaded(game.key, versions, null)).state
        return if (similar == null) loaded else StoreReducer.reduce(loaded, StoreInput.SimilarLoaded(game.key, similar)).state
    }

    @Test
    fun `a page opening comes up from below as the details go, and going back brings them down from above`() {
        val shelf = StoreFixtures.loaded()
        show(shelf)
        rule.waitForIdle()
        val restTop = rule.onNodeWithTag("bottom:details").fetchSemanticsNode().positionInRoot.y
        rule.mainClock.autoAdvance = false
        state = page(ct, ctVersions)
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(120)
        rule.onNodeWithTag("bottom:details").assertExists()
        val rising = rule.onNodeWithTag("bottom:install").fetchSemanticsNode().positionInRoot.y
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onAllNodesWithTag("bottom:details").assertCountEquals(0)
        val installTop = rule.onNodeWithTag("bottom:install").fetchSemanticsNode().positionInRoot.y
        assertTrue("from below: $rising vs $installTop", rising > installTop + 2f)

        rule.mainClock.autoAdvance = false
        state = StoreReducer.reduce(state, StoreInput.Press(Button.B, atMs = 50_000)).state
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(120)
        rule.onNodeWithTag("bottom:install").assertExists()
        val coming = rule.onNodeWithTag("bottom:details").fetchSemanticsNode().positionInRoot.y
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue("from above: $coming vs $restTop", coming < restTop - 2f)
        assertEquals(restTop, rule.onNodeWithTag("bottom:details").fetchSemanticsNode().positionInRoot.y, 0.5f)
    }

    @Test
    fun `a game tapped in the waterfall flies up off the screen, then its page opens, handed up to the top screen`() {
        show(page(ct, ctVersions, similar = listOf(ff7)))
        rule.waitForIdle()
        val tile = rule.onAllNodesWithTag("similar:${StoreItem.OfGame(ff7).id}")[0]
        val before = tile.fetchSemanticsNode().boundsInRoot
        rule.mainClock.autoAdvance = false
        tile.performClick()
        rule.mainClock.advanceTimeBy(150)
        val flying = rule.onNodeWithTag("similar:flying").fetchSemanticsNode().boundsInRoot
        assertTrue("on its way up: $flying vs $before", flying.top < before.top)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals(StoreItem.OfGame(ff7).id, (state.top as Page.GamePage).item.id)
        val up = HandUp.take(StoreItem.OfGame(ff7).id, android.os.SystemClock.uptimeMillis())
        assertTrue("handed up: $up", up != null)
        // The waterfall is the bottom screen's left half: its tiles' middles are left of the screen's.
        assertTrue(up!!.mmX < 0f)
        assertTrue(up.wMm > 5f)
    }

    @Test
    fun `a tapped game flies along the line to where its game stands on the top screen, not just up`() {
        // The open page's game stands far left on the top screen: the tile goes up and to the left, toward it.
        HandUp.target(-60f, 30f)
        try {
            show(page(ct, ctVersions, similar = listOf(ff7)))
            rule.waitForIdle()
            val tile = rule.onAllNodesWithTag("similar:${StoreItem.OfGame(ff7).id}")[0]
            val before = tile.fetchSemanticsNode().positionInRoot
            rule.mainClock.autoAdvance = false
            tile.performClick()
            rule.mainClock.advanceTimeBy(200)
            val flying = rule.onNodeWithTag("similar:flying").fetchSemanticsNode()
            val at = flying.positionInRoot
            val size = flying.size
            // Its middle, grown about it: where it would be without the scale (the layer scales about its centre).
            val up = before.y - at.y
            val left = before.x - at.x
            assertTrue("on its way up: $at vs $before", up > 5f)
            assertTrue("and left, toward the top screen's game: $at vs $before (size $size)", left > 0.05f * up)
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            val handed = HandUp.take(StoreItem.OfGame(ff7).id, android.os.SystemClock.uptimeMillis())!!
            // It meets the top screen further left than it left this one.
            val dm = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics
            val mmPerPx = 25.4f / (if (dm.xdpi >= 100f) dm.xdpi else 160f * dm.density)
            val root = rule.onRoot().fetchSemanticsNode().size.width
            val leftFrom = (before.x + size.width / 2f - root / 2f) * mmPerPx
            assertTrue("meets the top screen left of where it was: $handed vs $leftFrom mm", handed.mmX < leftFrom - 1f)
        } finally {
            HandUp.reset()
        }
    }

    @Test
    fun `the install panel's model has no media`() {
        val fields = InstallPanelModel::class.java.declaredFields.map { it.name.lowercase() }
        for (banned in listOf("media", "screenshot", "titlescreen", "image", "video", "trailer")) {
            assertTrue("the install panel has a $banned field: $fields", fields.none { banned in it })
        }
    }

    @Test
    fun `a game page shows its versions, the other files and hold-to-Get, and no media row`() {
        show(page(ff7, ff7Versions))
        rule.onNodeWithTag("bottom:install").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:version").assertCountEquals(1)
        rule.onNodeWithText("USA").assertIsDisplayed()
        rule.onAllNodesWithText("1.38 GB").assertCountEquals(2) // the tile and Get
        rule.onNodeWithText("+${ff7Versions.others.size} other files").assertIsDisplayed()
        rule.onAllNodesWithText("Next").assertCountEquals(0) // one version: nothing for X to go to
        rule.onNodeWithTag("bottom:hold").assertIsDisplayed() // within 468 dp
        for (media in listOf("Screenshot", "Title screen", "Trailer")) {
            rule.onAllNodesWithText(media, substring = true, ignoreCase = true).assertCountEquals(0)
        }
        rule.onAllNodesWithTag("bottom:media").assertCountEquals(0)
        rule.onAllNodesWithTag("bottom:turntable").assertCountEquals(0)
    }

    @Test
    fun `while the similar games are being found their half is kept, so Get never comes up across the whole screen`() {
        show(page(ct, ctVersions, similar = null))
        val pending = (BottomView.of(state) as BottomView.Install).panel
        assertEquals(1, pending.cols)
        val beside = rule.onNodeWithTag("bottom:hold").fetchSemanticsNode().boundsInRoot.width

        // None found: the column takes the whole screen.
        state = StoreReducer.reduce(state, StoreInput.SimilarLoaded(ct.key, emptyList())).state
        rule.waitForIdle()
        assertEquals(2, (BottomView.of(state) as BottomView.Install).panel.cols)
        assertTrue(rule.onNodeWithTag("bottom:hold").fetchSemanticsNode().boundsInRoot.width > beside)

        // Some found: as wide as while they were being found.
        state = StoreReducer.reduce(page(ct, ctVersions, similar = null), StoreInput.SimilarLoaded(ct.key, listOf(ff7))).state
        rule.waitForIdle()
        assertEquals(beside, rule.onNodeWithTag("bottom:hold").fetchSemanticsNode().boundsInRoot.width, 0.5f)
    }

    @Test
    fun `the pad's cursor on the page's action shows on the bottom screen's Get, with A, and Right takes it to Remove`() {
        show(page(ct, ctVersions))
        val glyph = hasText("A") and hasAnyAncestor(hasTestTag("bottom:hold"))
        rule.onAllNodes(glyph, useUnmergedTree = true).assertCountEquals(1)

        // An installed game: Remove beside it, where Right takes the cursor (and A no longer gets).
        val dante = StoreFixtures.game(StoreFixtures.PSP, "Dante's Inferno", owned = true)
        val v = VersionGrouper.group(listOf(CatalogFixtures.file("Dante's Inferno (USA).zip", 1_000, consoleId = StoreFixtures.PSP)))
        val owned = v.copy(versions = v.versions.map { it.copy(inLibrary = true, present = it.discs.map { d -> d.fileName }.toSet()) })
        state = page(dante, owned)
        rule.waitForIdle()
        assertTrue((BottomView.of(state) as BottomView.Install).panel.actionFocused)
        state = StoreReducer.reduce(state, StoreInput.Press(Button.RIGHT)).state
        rule.waitForIdle()
        val panel = (BottomView.of(state) as BottomView.Install).panel
        assertTrue(panel.onRemove)
        assertTrue(!panel.actionFocused)
    }

    @Test
    fun `tapping a version selects it, and Get takes its size`() {
        show(page(ct, ctVersions))
        rule.onNodeWithText("Next").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:version").assertCountEquals(2)
        rule.onNodeWithText("Japan").performClick()
        rule.waitForIdle()
        assertEquals(StoreInput.Tap(TapTarget.Version(1)), sent.single())
        assertEquals(1, (state.top as Page.GamePage).version)
        val action = (BottomView.of(state) as BottomView.Install).panel.action as ActionState.Get
        assertEquals(3_145_728L, action.size)
    }

    @Test
    fun `with many versions, the selected one stays on the screen`() {
        val regions = listOf("USA", "Europe", "Japan", "France", "Germany", "Spain", "Italy", "Korea")
        val game = StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger", versions = regions.size)
        val many = VersionGrouper.group(
            regions.mapIndexed { i, r -> CatalogFixtures.file("Chrono Trigger ($r).sfc", 4_000_000L + i, consoleId = StoreFixtures.SNES) },
        )
        assertEquals(regions.size, many.versions.size)
        show(page(game, many))
        rule.onAllNodesWithTag("bottom:version").assertCountEquals(InstallPanelModel.SHOWN)
        val last = many.versions.last().label
        rule.onAllNodesWithText(last).assertCountEquals(0)
        state = state.copy(stack = listOf((state.top as Page.GamePage).copy(version = regions.size - 1)))
        rule.waitForIdle()
        rule.onNodeWithText(last).assertIsDisplayed()
        rule.onAllNodesWithText(many.versions.first().label).assertCountEquals(0)
    }

    @Test
    fun `the keyboard types into Search`() {
        show(StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Tap(TapTarget.Search)).state)
        rule.onNodeWithTag("bottom:keyboard").assertIsDisplayed()
        rule.onNodeWithTag("key:c").performClick()
        rule.onNodeWithTag("key:h").performClick()
        rule.onNodeWithTag("key:go").assertIsDisplayed() // the last row is on the screen
        rule.waitForIdle()
        assertEquals("ch", (state.top as Page.SearchPage).query)
        rule.onNodeWithTag("key:bk").performClick()
        rule.waitForIdle()
        assertEquals("c", (state.top as Page.SearchPage).query)
    }

    @Test
    fun `a hold gets the game, and a brush doesn't`() {
        show(page(ff7, ff7Versions))
        rule.mainClock.autoAdvance = false
        val hold = rule.onNodeWithTag("bottom:hold")
        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(200)
        hold.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        assertTrue("a brush sent ${sent.toList()}", sent.none { it is StoreInput.Tap && it.target is TapTarget.Get })
        rule.onNodeWithText("Keep holding").assertExists()

        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        hold.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        assertEquals(listOf<StoreInput>(StoreInput.Tap(TapTarget.Get(StoreItem.OfGame(ff7).id))), sent.filter { it is StoreInput.Tap && it.target is TapTarget.Get })
    }

    private fun brush() {
        val hold = rule.onNodeWithTag("bottom:hold")
        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(200)
        hold.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
    }

    @Test
    fun `Keep holding goes after a moment`() {
        show(page(ff7, ff7Versions))
        rule.mainClock.autoAdvance = false
        brush()
        rule.onNodeWithText("Keep holding").assertExists()
        rule.mainClock.advanceTimeBy(KEEP_HOLDING_MS)
        rule.onAllNodesWithText("Keep holding").assertCountEquals(0)
        rule.onNodeWithText("Hold to get").assertExists()
    }

    @Test
    fun `the pad moving to another game takes Keep holding away`() {
        show(StoreFixtures.loaded())
        rule.mainClock.autoAdvance = false
        brush()
        rule.onNodeWithText("Keep holding").assertExists()
        val before = StoreReducer.current(state)
        state = StoreReducer.reduce(state, StoreInput.Press(Button.RIGHT)).state
        assertTrue("the cursor moved", StoreReducer.current(state) != before)
        rule.mainClock.advanceTimeBy(50)
        rule.onAllNodesWithText("Keep holding").assertCountEquals(0)
        rule.onNodeWithText("Hold to get").assertExists()
    }

    @Test
    fun `a hold under way when the pad moves to another game gets neither`() {
        show(StoreFixtures.loaded())
        rule.mainClock.autoAdvance = false
        val hold = rule.onNodeWithTag("bottom:hold")
        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        state = StoreReducer.reduce(state, StoreInput.Press(Button.RIGHT)).state
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("bottom:hold").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        assertTrue("a hold sent ${sent.toList()}", sent.none { it is StoreInput.Tap && it.target is TapTarget.Get })
    }

    @Test
    fun `on Downloads, a hold cancels the download under the cursor`() {
        val loco = GameDownload(
            key = GameKey(StoreFixtures.PSP, "locoroco"), name = "LocoRoco (USA)", phase = DownloadPhase.DOWNLOADING,
            progress = 0.25f, doneBytes = 250_000_000L, totalBytes = 1_000_000_000L, position = 0, speed = 0f, files = emptyList(),
        )
        val s = StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.DownloadsChanged(listOf(loco))).state
        show(s.copy(tab = Tab.DOWNLOADS))
        rule.onNodeWithTag("bottom:downloads").assertIsDisplayed()
        rule.onNodeWithText("Hold to cancel").assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        val hold = rule.onNodeWithTag("bottom:hold")
        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        hold.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        val id = StoreItem.idOf(loco.key)
        assertEquals(listOf<StoreInput>(StoreInput.Tap(TapTarget.Cancel(id))), sent)
        assertEquals(
            listOf<Effect>(Effect.Cancel(loco.key)),
            StoreReducer.reduce(s.copy(tab = Tab.DOWNLOADS), sent.single()).effects.filterIsInstance<Effect.Cancel>(),
        )
    }

    @Test
    fun `a game on its way into Vita3K has no hold-to-Cancel, as nothing of the app's runs for it`() {
        fun installing(inVita3k: Boolean) = GameDownload(
            key = ff7.key, name = "Final Fantasy VII (USA)", phase = DownloadPhase.INSTALLING, progress = 1f, doneBytes = 1_000L,
            totalBytes = 1_000L, position = 0, speed = 0f, files = emptyList(), inVita3k = inVita3k,
        )
        show(StoreReducer.reduce(page(ff7, ff7Versions), StoreInput.DownloadsChanged(listOf(installing(inVita3k = true)))).state)
        rule.onNodeWithTag("bottom:install").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:hold").assertCountEquals(0)
        rule.onAllNodesWithText("Hold to cancel").assertCountEquals(0)

        // The app's own install of a game is cancelled with a hold.
        state = StoreReducer.reduce(state, StoreInput.DownloadsChanged(listOf(installing(inVita3k = false)))).state
        rule.waitForIdle()
        rule.onNodeWithTag("bottom:hold").assertIsDisplayed()
        rule.onNodeWithText("Hold to cancel").assertExists()
    }

    @Test
    fun `with many downloads, the strip keeps their order and fits the screen, the cursor's row and hold-to-Cancel on it`() {
        val titles = listOf("LocoRoco", "Patapon", "Daxter", "Lumines", "WipEout Pure", "Echochrome", "Jeanne", "Ridge Racer")
        val list = titles.mapIndexed { i, t ->
            GameDownload(
                key = GameKey(StoreFixtures.PSP, t.lowercase()), name = "$t (USA)",
                phase = if (i == 0) DownloadPhase.DOWNLOADING else DownloadPhase.QUEUED, progress = 0.25f,
                doneBytes = 250_000_000L, totalBytes = 1_000_000_000L, position = i, speed = 0f, files = emptyList(),
            )
        }
        var s = StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.DownloadsChanged(list)).state.copy(tab = Tab.DOWNLOADS)
        val all = s.data.downloadRows.flatMap { it.items }
        s = StoreReducer.reduce(s, StoreInput.Tap(TapTarget.DownloadItem(all[6].id, open = false))).state
        show(s)
        val strip = (BottomView.of(state) as BottomView.Downloads).strip
        assertEquals(6, strip.focused)
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val rows = rule.onAllNodesWithTag("bottom:strip-row").fetchSemanticsNodes()
        assertEquals(DownloadsStripModel.ROWS_WITH_HOLD, rows.size)
        for (row in rows) assertTrue("a row past the screen: ${row.boundsInRoot} in $root", row.boundsInRoot.bottom <= root.bottom)
        assertTrue("in the tab's order", rows.zipWithNext().all { (a, b) -> a.boundsInRoot.top < b.boundsInRoot.top })
        rule.onNodeWithText(strip.current!!.title).assertIsDisplayed()
        val hold = rule.onNodeWithTag("bottom:hold").fetchSemanticsNode().boundsInRoot
        assertTrue("hold-to-Cancel past the screen: $hold", hold.bottom <= root.bottom)
        assertTrue("hold-to-Cancel under the rows", hold.top > rows.last().boundsInRoot.bottom)

        rule.onNodeWithText(strip.items[3].title).performClick()
        rule.waitForIdle()
        val tapped = (BottomView.of(state) as BottomView.Downloads).strip
        assertEquals("a tap moves the cursor, not the rows", strip.items, tapped.items)
        assertEquals(3, tapped.focused)
    }

    @Test
    fun `every key is 46 dp wide, all of them on the screen, and the hints are over them`() {
        show(StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Tap(TapTarget.Search)).state)
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val px = with(rule.density) { 46.dp.toPx() }
        for (key in StoreReducer.KEYS.flatten().filterNot { it == "sp" || it == "go" }) {
            val b = rule.onNodeWithTag("key:$key").fetchSemanticsNode().boundsInRoot
            assertEquals("key $key's width", px, b.width, 1f)
            assertTrue("key $key past the screen: $b in $root", b.left >= root.left && b.right <= root.right && b.bottom <= root.bottom)
        }
        rule.onNodeWithText("Use the keys").assertIsDisplayed()
        rule.onNodeWithText("Search games").assertIsDisplayed()
    }

    private fun loco(phase: DownloadPhase) = GameDownload(
        key = GameKey(StoreFixtures.PSP, "locoroco"), name = "LocoRoco (USA)", phase = phase, progress = 0.4f,
        doneBytes = 400_000_000L, totalBytes = 1_000_000_000L, position = 0, speed = 0f, files = emptyList(),
    )

    @Test
    fun `the details show the meta line and description, and the mini strip of a download under them, all on the screen`() {
        var s = StoreFixtures.loaded()
        val item = StoreReducer.current(s)!!
        val long = "A futuristic anti-gravity racer. ".repeat(20)
        s = StoreReducer.reduce(s, StoreInput.MetaLoaded(mapOf(item.gameKey!! to GameMeta("Racing", "2005", "Studio Liverpool", description = long)))).state
        s = StoreReducer.reduce(s, StoreInput.DownloadsChanged(listOf(loco(DownloadPhase.DOWNLOADING)))).state
        show(s)
        rule.onNodeWithText("Racing · 2005 · Studio Liverpool").assertIsDisplayed()
        // It takes the room the rest leaves, in whole lines: more than the four it had (the owner's ask).
        rule.onNodeWithTag("bottom:description:text").assertIsDisplayed()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val hold = rule.onNodeWithTag("bottom:hold").fetchSemanticsNode().boundsInRoot
        val strip = rule.onNodeWithTag("bottom:ministrip").fetchSemanticsNode().boundsInRoot
        val text = rule.onNodeWithTag("bottom:description:text").fetchSemanticsNode().boundsInRoot
        val room = rule.onNodeWithTag("bottom:description").fetchSemanticsNode().boundsInRoot
        val line = with(rule.density) { Retro.body.lineHeight.toPx() }
        assertTrue("room for more than four lines: ${room.height / line}", room.height >= 5f * line)
        assertTrue("it runs down to the action: $room, $hold", hold.top - room.bottom <= 12f)
        val shown = rule.onNodeWithTag("bottom:description:text").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        assertTrue("more words than four lines held: ${shown.length}", shown.length > TextClip.words(long, 4 * TextClip.LINE_CHARS).length + TextClip.LINE_CHARS / 2)
        assertTrue("the description runs into the action: $text, $hold", text.bottom <= hold.top)
        assertTrue("the action runs into the strip: $hold, $strip", hold.bottom <= strip.top)
        assertTrue("the strip is past the screen: $strip in $root", strip.bottom <= root.bottom)
        rule.onNodeWithText("40%").assertIsDisplayed()

        rule.onNodeWithTag("bottom:ministrip").performClick()
        rule.waitForIdle()
        assertEquals(Tab.DOWNLOADS, state.tab)
    }

    @Test
    fun `a shelf's game shows its details with the turntable's place`() {
        show(StoreFixtures.loaded())
        rule.onNodeWithTag("bottom:details").assertIsDisplayed()
        rule.onNodeWithTag("bottom:turntable").assertIsDisplayed()
        rule.onAllNodesWithText(StoreReducer.current(state)!!.parts.title).onFirst().assertExists()
    }
}
