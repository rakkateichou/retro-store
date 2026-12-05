package com.santiifm.milou.store.ui.top

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import com.santiifm.milou.store.model.StoreItem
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
}
