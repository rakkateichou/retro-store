package com.santiifm.milou.store.state

import com.santiifm.milou.data.library.VitaDlcFile
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.Dlc
import com.santiifm.milou.store.model.DlcBlock
import com.santiifm.milou.store.model.GameDlc
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.VersionDlc
import com.santiifm.milou.store.ui.bottom.InstallPanelModel
import com.santiifm.milou.store.ui.top.GamePageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A PS Vita game's DLC on its page (both screens), as the reducer drives it: the rows, the cursor, Get, and why not. */
class DlcFlowTest {
    private val vita = "sony_playstation_vita"
    private val gravity = StoreFixtures.game(vita, "Gravity Rush", owned = true)
    private val versions: GameVersions = VersionGrouper.group(listOf(CatalogFixtures.file("Gravity Rush (USA).pkg", 1_000, consoleId = vita)))
        .let { g -> g.copy(versions = g.versions.map { it.copy(inLibrary = true, present = it.discs.map { d -> d.fileName }.toSet()) }) }
    private val costume = Dlc("UP9000-PCSA00011_00-GRCOSTUME0000001", "Costume Pack", 50_000_000, "GRCOSTUME0000001")
    private val mission = Dlc("UP9000-PCSA00011_00-GRMISSION0000001", "Extra Mission", 120_000_000, "GRMISSION0000001")

    private fun dlc(block: DlcBlock? = null, installed: Set<String> = emptySet()) =
        GameDlc(mapOf(versions.default!!.key to VersionDlc(listOf(costume, mission), block, installed)))

    /** Gravity Rush's page, its versions and DLC loaded. */
    private fun page(dlc: GameDlc? = dlc()): StoreState =
        StoreReducer.open(StoreState(), StoreItem.OfGame(gravity)).state
            .input(StoreInput.VersionsLoaded(gravity.key, versions, null, dlc))

    private fun StoreState.press(b: Button) = StoreReducer.reduce(this, StoreInput.Press(b))
    private fun StoreState.go(vararg b: Button) = b.fold(this) { s, x -> s.press(x).state }
    private fun StoreState.input(i: StoreInput) = StoreReducer.reduce(this, i).state
    private fun StoreState.tap(t: TapTarget) = StoreReducer.reduce(this, StoreInput.Tap(t))

    private val StoreState.page get() = top as Page.GamePage
    private val StoreState.model get() = GamePageModel.of(this, page)
    private val StoreState.panel get() = InstallPanelModel.of(this, page)

    @Test
    fun `Down from the action goes onto the DLC, A gets the one under the cursor, Up goes back`() {
        var s = page()
        val rows = s.model.dlc!!.rows
        assertEquals(listOf("Costume Pack", "Extra Mission"), rows.map { it.dlc.name })
        assertEquals(listOf(ActionState.Get(50_000_000), ActionState.Get(120_000_000)), rows.map { it.action })
        assertTrue("the cursor starts on the action", s.model.actionFocused)

        s = s.go(Button.DOWN)
        assertEquals(0, s.model.dlc!!.focused)
        assertFalse(s.model.actionFocused)
        assertEquals("the bottom screen's hold is the DLC's", costume, s.panel.dlc!!.current!!.dlc)
        assertEquals(listOf(Effect.GetDlc(vita, costume.contentId)), s.press(Button.A).effects)

        s = s.go(Button.DOWN)
        assertEquals(listOf(Effect.GetDlc(vita, mission.contentId)), s.press(Button.A).effects)
        val right = s.go(Button.RIGHT)
        assertFalse("Right doesn't go onto Remove from a DLC", right.page.onRemove)
        assertEquals(1, right.page.dlc)

        s = s.go(Button.UP, Button.UP)
        assertEquals(-1, s.page.dlc)
        assertTrue(s.model.actionFocused)
        assertTrue("A on the action is the game's own again", s.press(Button.A).effects.none { it is Effect.GetDlc })
    }

    @Test
    fun `with screenshots, Down from the action goes onto them, Down again onto the DLC, Up back the same way`() {
        var s = page().input(MediaInput.Loaded(gravity.key, GameMedia(shots = listOf("https://images.launchbox-app.com/shot.png"))))
        s = s.go(Button.DOWN)
        assertTrue("the screenshots first, as on any page", s.page.media.onStrip)
        assertEquals(-1, s.model.dlc!!.focused)
        s = s.go(Button.DOWN)
        assertEquals(0, s.page.dlc)
        assertFalse(s.page.media.onStrip)
        s = s.go(Button.DOWN, Button.DOWN)
        assertEquals("the last row is the end", 1, s.page.dlc)
        s = s.go(Button.UP, Button.UP)
        assertTrue("from the first row back onto the screenshots", s.page.media.onStrip)
        s = s.go(Button.UP)
        assertTrue(s.model.actionFocused)
    }

    @Test
    fun `a DLC Vita3K has shows as installed, and A gets nothing`() {
        val s = page(dlc(installed = setOf(costume.folder))).go(Button.DOWN)
        assertEquals(ActionState.Installed, s.model.dlc!!.rows[0].action)
        assertEquals(emptyList<Effect>(), s.press(Button.A).effects)
    }

    @Test
    fun `until Vita3K has the game the rows show their sizes only, and the page says why`() {
        val s = page(dlc(block = DlcBlock.NO_GAME)).go(Button.DOWN)
        val m = s.model.dlc!!
        assertEquals(listOf(null, null), m.rows.map { it.action })
        assertEquals("DLC can be added once Vita3K has the game", m.note)
        assertEquals(m.note, s.panel.dlc!!.note)
        assertEquals(emptyList<Effect>(), s.press(Button.A).effects)
        assertEquals(emptyList<Effect>(), s.tap(TapTarget.GetDlc(costume.contentId)).effects)
    }

    @Test
    fun `a DLC's download shows on its row, not as the game's download`() {
        val item = DownloadItemModel(
            name = "Costume Pack", fileName = "Costume Pack [${costume.contentId}].pkg", downloadSpeed = 1f, progress = 0.5f,
            fileSize = 50_000_000, downloadedBytes = 25_000_000, status = DownloadStatus.DOWNLOADING, consoleId = vita,
            source = VitaDlcFile.SOURCE,
        )
        val s = page().input(StoreInput.DownloadsChanged(GameDownload.fold(listOf(item)), GameDownload.dlc(listOf(item))))

        assertEquals("not a game in Downloads", emptyList<GameDownload>(), s.data.downloads)
        assertEquals(ActionState.Installed, s.model.action)
        val row = s.model.dlc!!.rows[0].action as ActionState.Progress
        assertEquals(0.5f, row.progress, 0.001f)
        assertEquals(listOf(Effect.CancelDlc(costume.contentId)), s.tap(TapTarget.CancelDlc(costume.contentId)).effects)
    }

    @Test
    fun `on the bottom screen a tap moves the cursor and only a hold gets`() {
        var s = page()
        s = s.tap(TapTarget.DlcRow(1, gets = false)).state
        assertEquals(1, s.page.dlc)
        assertEquals(emptyList<Effect>(), s.tap(TapTarget.DlcRow(1, gets = false)).effects)
        assertEquals("the top screen's tap on the cursor's row gets it", listOf(Effect.GetDlc(vita, mission.contentId)), s.tap(TapTarget.DlcRow(1)).effects)
        assertEquals(listOf(Effect.GetDlc(vita, costume.contentId)), s.tap(TapTarget.GetDlc(costume.contentId)).effects)
    }

    @Test
    fun `a game without DLC has no rows, and Down goes to the strip as before`() {
        var s = page(dlc = null).input(MediaInput.Loaded(gravity.key, GameMedia(shots = listOf("https://images.launchbox-app.com/shot.png"))))
        assertNull(s.model.dlc)
        assertNull(s.panel.dlc)
        s = s.go(Button.DOWN)
        assertEquals(0, s.page.media.tile)
    }
}
