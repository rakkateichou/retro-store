package com.santiifm.milou.store.ui.top

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.FlatStage
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.Effect
import com.santiifm.milou.store.state.RemoveEffect
import com.santiifm.milou.store.state.RemoveFixtures
import com.santiifm.milou.store.state.RemoveInput
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The top screen's side of removing (#24): Remove right of Installed on the page, and the confirmation over it all. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w833dp-h468dp-land")
class RemoveOverlayTest {
    @get:Rule
    val rule = createComposeRule()

    private val psp = StoreFixtures.PSP
    private val dante = StoreFixtures.game(psp, "Dante's Inferno", owned = true)
    private val scope = RemovalScope.Title(psp, "Dante's Inferno")
    private val sent = mutableListOf<StoreInput>()
    private val effects = mutableListOf<Effect>()
    private var state by mutableStateOf(StoreState())

    private fun show(start: StoreState) {
        state = start
        rule.setContent {
            RetroStoreTheme {
                StoreTopScreen(state, FlatStage()) { input ->
                    sent += input
                    val r = StoreReducer.reduce(state, input)
                    effects += r.effects
                    state = r.state
                }
            }
        }
    }

    private fun press(b: Button) {
        val r = StoreReducer.reduce(state, StoreInput.Press(b))
        effects += r.effects
        state = r.state
        rule.waitForIdle()
    }

    private fun page(): StoreState {
        val s = StoreReducer.open(StoreFixtures.loaded(), StoreItem.OfGame(dante)).state
        val v = VersionGrouper.group(listOf(CatalogFixtures.file("Dante's Inferno (USA).zip", 1_000, consoleId = psp)))
        val marked = v.copy(versions = v.versions.map { it.copy(inLibrary = true, present = it.discs.map { d -> d.fileName }.toSet()) })
        return StoreReducer.reduce(s, StoreInput.VersionsLoaded(dante.key, marked, null)).state
    }

    @Test
    fun `the page has Remove right of Installed, and the cursor gets there with Right`() {
        show(page())
        rule.onNodeWithText("Installed").assertIsDisplayed()
        val action = rule.onNodeWithTag("page:action").fetchSemanticsNode().boundsInRoot
        val remove = rule.onNodeWithTag("page:remove").fetchSemanticsNode().boundsInRoot
        assertTrue("right of the action: $remove, $action", remove.left >= action.right)
        assertTrue(remove.right <= rule.onRoot().fetchSemanticsNode().boundsInRoot.right)
        press(Button.RIGHT)
        press(Button.A)
        assertEquals(listOf<Effect>(RemoveEffect.Plan(scope)), effects.filterIsInstance<RemoveEffect>())
        rule.onNodeWithTag("remove:overlay").assertIsDisplayed()
    }

    @Test
    fun `the confirmation starts on Keep, goes right to Remove, and its taps keep or remove the plan shown`() {
        show(page())
        rule.onNodeWithTag("page:remove").performClick()
        rule.waitForIdle()
        val plan = RemoveFixtures.plan(scope, kept = listOf("psp/Dante's Inferno (USA).sav"))
        state = StoreReducer.reduce(state, RemoveInput.Planned(scope, plan, RemoveFixtures.summary(plan, cocoon = true))).state
        rule.waitForIdle()
        rule.onNodeWithText("Remove Dante's Inferno?").assertIsDisplayed()
        rule.onNodeWithText("Deletes 1 file · 1.7 GB:").assertIsDisplayed()
        rule.onNodeWithText("Kept: Dante's Inferno (USA).sav").assertIsDisplayed()
        rule.onNodeWithText("Cocoon keeps listing it until you run Rescan games there.").assertIsDisplayed()
        rule.onNodeWithTag("remove:keep").assertIsSelected()
        rule.onNodeWithTag("remove:confirm").assertIsNotSelected()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val confirm = rule.onNodeWithTag("remove:confirm").fetchSemanticsNode().boundsInRoot
        assertTrue("past the screen: $confirm in $root", confirm.bottom <= root.bottom)
        assertTrue("Remove right of Keep", confirm.left >= rule.onNodeWithTag("remove:keep").fetchSemanticsNode().boundsInRoot.right)

        press(Button.RIGHT)
        rule.onNodeWithTag("remove:confirm").assertIsSelected()
        rule.onNodeWithTag("remove:keep").assertIsNotSelected()

        rule.onNodeWithTag("remove:confirm").performClick()
        rule.waitForIdle()
        assertEquals(listOf<Effect>(RemoveEffect.Plan(scope), RemoveEffect.Remove(scope, plan)), effects.filterIsInstance<RemoveEffect>())
        state = StoreReducer.reduce(state, RemoveInput.Finished(scope)).state
        rule.waitForIdle()
        rule.onAllNodesWithTag("remove:overlay").assertCountEquals(0)
    }

    @Test
    fun `a tap beside the card keeps`() {
        show(StoreReducer.reduce(page(), StoreInput.Tap(RemoveTap.Ask(StoreItem.OfGame(dante).id))).state)
        rule.onNodeWithTag("remove:overlay").performTouchInput { down(topLeft); up() }
        rule.waitForIdle()
        assertEquals(StoreInput.Tap(RemoveTap.Keep), sent.last())
        assertNull(state.remove)
        assertTrue(effects.none { it is RemoveEffect.Remove })
    }
}
