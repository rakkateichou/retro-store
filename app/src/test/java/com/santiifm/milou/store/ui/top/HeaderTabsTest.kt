package com.santiifm.milou.store.ui.top

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.santiifm.milou.store.stage.FlatStage
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.SettingsSection
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The header's tabs and Settings' sections, on the Thor's top screen: every one shows, and the selected one is only as
 * wide as its label. On the Thor the selected tab's bar stretched it over all the row had left: L1 sat over the
 * "Retro Store" logo (and over "Settings"), and the other tabs and R1 got no room at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w833dp-h468dp-land")
class HeaderTabsTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(state: StoreState) {
        rule.setContent { RetroStoreTheme { StoreTopScreen(state, FlatStage()) {} } }
    }

    private fun assertNarrow(tag: String) {
        val width = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().width
        assertTrue("$tag is $width wide", width <= 120.dp)
    }

    @Test
    fun `every tab shows in the header, the selected one as wide as its label`() {
        show(StoreFixtures.loaded())
        for (tab in Tab.entries) rule.onNodeWithTag("tab:${tab.name}").assertIsDisplayed()
        assertNarrow("tab:STORE")
    }

    @Test
    fun `every section shows in Settings' header, the selected one as wide as its title`() {
        show(StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Press(Button.START)).state)
        for (s in SettingsSection.entries) rule.onNodeWithTag("settings:section:${s.name}").assertIsDisplayed()
        assertNarrow("settings:section:LIBRARY")
    }
}
