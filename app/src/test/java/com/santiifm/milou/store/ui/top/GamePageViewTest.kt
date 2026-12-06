package com.santiifm.milou.store.ui.top

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import com.santiifm.milou.store.input.PageFinger
import com.santiifm.milou.store.state.TapTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The top screen as the Thor's 833 x 468 dp display shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w833dp-h468dp-land")
class GamePageViewTest {
    @get:Rule
    val rule = createComposeRule()

    private val state = StoreState().copy(stack = listOf(Page.GamePage(StoreItem.OfGame(StoreFixtures.game(StoreFixtures.PSP, "LocoRoco")))))

    @Test
    fun `the page stands its flat game, unless the stage stands its own there`() {
        rule.setContent {
            RetroStoreTheme { GamePageView(GamePageModel.of(state, state.gamePage!!), null, {}, showObject = true) }
        }
        rule.onAllNodesWithTag("page:object", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the 3D stage's page has no flat game over its own`() {
        rule.setContent {
            RetroStoreTheme { GamePageView(GamePageModel.of(state, state.gamePage!!), null, {}, showObject = false) }
        }
        rule.onAllNodesWithTag("page:object", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `Get, Remove and the achievements are the bottom screen's, not the page's`() {
        val m = GamePageModel.of(state, state.gamePage!!).copy(action = ActionState.Get(1_000L), removable = true)
        rule.setContent { RetroStoreTheme { GamePageView(m, null, {}, showObject = false) } }
        rule.onAllNodesWithTag("page:action", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("page:remove", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodes(hasText("Get") or hasText("Achievements"), useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("page:back", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the B pill is clear of the header's bar and its shadow`() {
        val m = GamePageModel.of(state, state.gamePage!!)
        rule.setContent { RetroStoreTheme { GamePageView(m, null, {}, showObject = false) } }
        val top = rule.onNodeWithTag("page:back").fetchSemanticsNode().let { it.boundsInRoot.top / it.layoutInfo.density.density }
        // The header: a 44 dp bar and 8 dp of shadow under it.
        assertTrue("the pill's top at $top dp", top >= 44f + 8f + 6f)
    }

    @Test
    fun `a finger on the 3D game turns it, and a tap there still goes back`() {
        val heard = mutableListOf<String>()
        val detach = PageFinger.attach(object : PageFinger.Target {
            override fun down(x: Float, y: Float, timeMs: Long) { heard += "down" }
            override fun move(x: Float, y: Float, timeMs: Long) { heard += "move" }
            override fun up(timeMs: Long?) { heard += if (timeMs == null) "cancel" else "up" }
        })
        val taps = mutableListOf<TapTarget>()
        try {
            rule.setContent { RetroStoreTheme { GamePageView(GamePageModel.of(state, state.gamePage!!), null, { taps += it }, showObject = false) } }
            val turn = rule.onNodeWithTag("page:turn", useUnmergedTree = true)
            turn.performTouchInput { swipeRight(startX = 40f * density, endX = 240f * density, durationMillis = 300) }
            rule.waitForIdle()
            assertEquals("down", heard.first())
            assertTrue("$heard", heard.count { it == "move" } > 1)
            assertEquals("up", heard.last())
            assertEquals("a turn isn't a tap: $taps", emptyList<TapTarget>(), taps)
            heard.clear()
            turn.performTouchInput { click(Offset(120f * density, 150f * density)) }
            rule.waitForIdle()
            assertEquals(listOf<TapTarget>(TapTarget.Back), taps)
        } finally {
            detach()
        }
    }

    @Test
    fun `the flat game's page has nothing to turn`() {
        rule.setContent { RetroStoreTheme { GamePageView(GamePageModel.of(state, state.gamePage!!), null, {}, showObject = true) } }
        rule.onAllNodesWithTag("page:turn", useUnmergedTree = true).assertCountEquals(0)
    }
}
