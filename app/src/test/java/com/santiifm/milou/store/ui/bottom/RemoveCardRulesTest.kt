package com.santiifm.milou.store.ui.bottom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.RemoveEffect
import com.santiifm.milou.store.state.RemoveFixtures
import com.santiifm.milou.store.state.RemoveInput
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import com.santiifm.milou.ui.companion.CompanionWindowRulesTest
import com.santiifm.milou.ui.companion.KEEP_HOLDING_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The bottom screen's side of removing (#24): Remove beside Installed, and the confirmation as an inline card of the
 * panel (this screen's window never takes the focus: no dialog), confirmed with a hold, like everything here that
 * starts or stops something. [CompanionWindowRulesTest] covers the card's source.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w538dp-h468dp-land")
class RemoveCardRulesTest {
    @get:Rule
    val rule = createComposeRule()

    private val psp = StoreFixtures.PSP
    private val dante = StoreFixtures.game(psp, "Dante's Inferno", owned = true)
    private val scope = RemovalScope.Title(psp, "Dante's Inferno")
    private val plan = RemoveFixtures.plan(scope, kept = listOf("psp/Dante's Inferno (USA).sav"))

    private val sent = mutableListOf<StoreInput>()
    private val effects = mutableListOf<Effect>()
    private var state by mutableStateOf(StoreState())

    private fun show(start: StoreState) {
        state = start
        rule.setContent {
            RetroStoreTheme {
                StoreBottomScreen(state) { input ->
                    sent += input
                    val r = StoreReducer.reduce(state, input)
                    effects += r.effects
                    state = r.state
                }
            }
        }
    }

    private fun installed(): StoreState {
        val s = StoreReducer.reduce(
            StoreState(),
            StoreInput.CatalogLoaded(StoreFixtures.featured, StoreFixtures.shelves, emptyList(), listOf(dante), emptyList()),
        ).state
        val v = VersionGrouper.group(listOf(CatalogFixtures.file("Dante's Inferno (USA).zip", 1_000, consoleId = psp)))
        val marked = v.copy(versions = v.versions.map { it.copy(inLibrary = true, present = it.discs.map { d -> d.fileName }.toSet()) })
        return StoreReducer.reduce(s, StoreInput.VersionsLoaded(dante.key, marked, null)).state
    }

    private fun page() = StoreReducer.open(installed(), StoreItem.OfGame(dante)).state

    /** The confirmation of [plan] open over Dante's page. */
    private fun asking(): StoreState {
        val s = StoreReducer.reduce(page(), StoreInput.Tap(RemoveTap.Ask(StoreItem.OfGame(dante).id))).state
        return StoreReducer.reduce(s, RemoveInput.Planned(scope, plan, RemoveFixtures.summary(plan))).state
    }

    @Test
    fun `the card's source is where the window rules look, and they pass`() {
        assertTrue(File("src/main/java/com/santiifm/milou/store/ui/bottom/RemoveCard.kt").exists())
        CompanionWindowRulesTest().`the companion's code uses nothing that needs an activity or opens a window`()
    }

    @Test
    fun `an installed game's page has Remove beside Installed, and a tap on it asks`() {
        show(page())
        rule.onNodeWithText("Installed").assertIsDisplayed()
        rule.onNodeWithTag("bottom:remove-ask").assertIsDisplayed()
        rule.onNodeWithTag("bottom:remove-ask").performClick()
        rule.waitForIdle()
        assertEquals(StoreInput.Tap(RemoveTap.Ask(StoreItem.OfGame(dante).id)), sent.single())
        assertEquals(listOf<Effect>(RemoveEffect.Plan(scope)), effects)
        rule.onNodeWithTag("bottom:remove").assertIsDisplayed()
    }

    @Test
    fun `no Remove for a game the library doesn't have, nor on a Store shelf`() {
        val loco = StoreFixtures.game(psp, "LocoRoco")
        show(StoreReducer.open(installed(), StoreItem.OfGame(loco)).state)
        rule.onAllNodesWithTag("bottom:remove-ask").assertCountEquals(0)
        state = installed().copy(stack = emptyList())
        rule.waitForIdle()
        rule.onNodeWithTag("bottom:details").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:remove-ask").assertCountEquals(0)
    }

    @Test
    fun `the Library's game has X Remove, beside its Installed, on the screen`() {
        var s = installed().copy(tab = Tab.LIBRARY)
        val row = s.data.libraryRows.indexOfFirst { it.consoleId == psp }
        s = s.copy(library = s.library.copy(row = row, rowKey = s.data.libraryRows[row].key))
        show(s)
        rule.onNodeWithTag("bottom:remove-ask").assertIsDisplayed()
        rule.onNodeWithText("X").assertIsDisplayed()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val ask = rule.onNodeWithTag("bottom:remove-ask").fetchSemanticsNode().boundsInRoot
        val installed = rule.onNodeWithText("Installed").fetchSemanticsNode().boundsInRoot
        assertTrue("past the screen: $ask in $root", ask.right <= root.right && ask.bottom <= root.bottom)
        assertTrue("Installed is cut: $installed, $ask", installed.right <= ask.left)
    }

    @Test
    fun `the card shows the plan, Keep and Hold to remove, all on the screen, and no download strip`() {
        val loco = GameDownload(GameKey(psp, "locoroco"), "LocoRoco (USA)", DownloadPhase.DOWNLOADING, 0.4f, 4, 10, 0, 0f, emptyList())
        show(StoreReducer.reduce(asking(), StoreInput.DownloadsChanged(listOf(loco))).state)
        rule.onNodeWithTag("bottom:remove").assertIsDisplayed()
        rule.onNodeWithText("Remove Dante's Inferno?").assertIsDisplayed()
        rule.onNodeWithText("Deletes 1 file · 1.7 GB:").assertIsDisplayed()
        rule.onNodeWithText("ROMs/psp/Game (USA).iso").assertIsDisplayed()
        rule.onNodeWithText("Kept: Dante's Inferno (USA).sav").assertIsDisplayed()
        rule.onNodeWithText("You can get it again anytime.").assertIsDisplayed()
        rule.onNodeWithText("Keep").assertIsDisplayed()
        rule.onNodeWithText("Hold to remove").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:ministrip").assertCountEquals(0)
        rule.onAllNodesWithTag("bottom:install").assertCountEquals(0)
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val hold = rule.onNodeWithTag("bottom:remove-hold").fetchSemanticsNode().boundsInRoot
        assertTrue("past the screen: $hold in $root", hold.bottom <= root.bottom)
    }

    @Test
    fun `a brush on Hold to remove removes nothing, a hold removes the plan shown`() {
        show(asking())
        rule.mainClock.autoAdvance = false
        val hold = rule.onNodeWithTag("bottom:remove-hold")
        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(200)
        hold.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        assertTrue("a brush sent ${sent.toList()}", sent.none { it is StoreInput.Tap && it.target is RemoveTap.Confirm })
        rule.onNodeWithText("Keep holding").assertExists()
        rule.mainClock.advanceTimeBy(KEEP_HOLDING_MS)
        rule.onAllNodesWithText("Keep holding").assertCountEquals(0)

        hold.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(700)
        // Under way: the hold has made way for the dimmed pill, so the finger lifts off the screen.
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(50)
        assertEquals(listOf<StoreInput>(StoreInput.Tap(RemoveTap.Confirm(plan))), sent.filter { it is StoreInput.Tap && it.target is RemoveTap.Confirm })
        assertEquals(listOf<Effect>(RemoveEffect.Remove(scope, plan)), effects.filterIsInstance<RemoveEffect.Remove>())
    }

    @Test
    fun `Keep is a tap, and the card goes`() {
        show(asking())
        rule.onNodeWithTag("bottom:remove-keep").performClick()
        rule.waitForIdle()
        assertEquals(StoreInput.Tap(RemoveTap.Keep), sent.single())
        assertNull(state.remove)
        rule.onNodeWithTag("bottom:install").assertIsDisplayed()
    }

    @Test
    fun `a failure says why and asks to hold to retry, a partial removal says what's left, and OK`() {
        show(StoreReducer.reduce(asking(), RemoveInput.Failed(scope, "No access to all files")).state)
        rule.onNodeWithText("Couldn't remove: no access to all files").assertIsDisplayed()
        rule.onNodeWithText("Hold to retry").assertIsDisplayed()

        state = StoreReducer.reduce(asking(), RemoveInput.Finished(scope, "Couldn't delete 1 files: busy. Gone later.")).state
        rule.waitForIdle()
        rule.onNodeWithText("Couldn't delete 1 files: busy. Gone later.").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:remove-hold").assertCountEquals(0)
        rule.onNodeWithTag("bottom:remove-ok").performClick()
        rule.waitForIdle()
        assertNull(state.remove)
    }

    @Test
    fun `while the plan is on its way, nothing to hold`() {
        show(StoreReducer.reduce(page(), StoreInput.Press(Button.RIGHT)).state.let { StoreReducer.reduce(it, StoreInput.Press(Button.A)).state })
        assertTrue((state.top as Page.GamePage).onRemove)
        rule.onNodeWithTag("bottom:remove").assertIsDisplayed()
        rule.onAllNodesWithTag("bottom:remove-hold").assertCountEquals(0)
        rule.onNodeWithText("Keep").assertIsDisplayed()
    }
}
