package com.santiifm.milou.store.ui.parts

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The action pill. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionPillTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a Get pill naming the disc it gets keeps to one line, its size left out where the pill is too narrow for both`() {
        // The owner's Metal Gear Solid: "Get Disc 2" pushed the size onto a second line ("396 / MB").
        var width by mutableStateOf(600.dp)
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            RetroStoreTheme { ActionPill(ActionState.Get(396_000_000L, "Disc 2"), ActionSize.PANEL, Modifier.width(width)) }
        }
        val label = rule.onNodeWithText("Get Disc 2").fetchSemanticsNode().size
        val size = rule.onNodeWithText("396 MB").fetchSemanticsNode().size
        fun dp(px: Int): Dp = (px / density).dp
        // Room for the label and half the size: 18 dp either side, 10 dp between.
        width = 36.dp + dp(label.width) + 10.dp + dp(size.width / 2)
        rule.waitForIdle()
        val shown = rule.onNodeWithText("Get Disc 2").fetchSemanticsNode().size
        assertEquals("the label whole", label, shown)
        val sized = rule.onNodeWithText("396 MB").fetchSemanticsNode()
        val placed = sized.layoutInfo.isPlaced
        assertTrue("no size on two lines: ${sized.size} was $size", !placed || sized.size.height <= size.height)
        assertTrue("no size cut short", !placed || sized.size.width >= size.width)
        width = 600.dp
        rule.waitForIdle()
        assertTrue("the size back where there is room", rule.onNodeWithText("396 MB").fetchSemanticsNode().layoutInfo.isPlaced)
    }
}
