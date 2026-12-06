package com.santiifm.milou.store.ui.bottom

import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The owner's change 2 (OWNER-CHANGES.md): under the turntable there is no "Select" button hint and no turn indicator
 * (the mockup's curved arrow). Dragging and Select still turn it; nothing says so.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w538dp-h468dp-land")
class BottomPanelHasNoTurnHintTest {
    @get:Rule
    val rule = createComposeRule()

    private class Quiet(context: Context) : TurntableRenderer {
        override val view = View(context)
        override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean, inspect: Orient?) = Unit
        override fun release() = Unit
    }

    /** What the hint was in the mockup (`<span class="k">Select</span>${I.turn}`) and names it could come back by. */
    private val hints = listOf(Regex("\"Select\""), Regex("""KeyGlyph\(\s*"SELECT"""", RegexOption.IGNORE_CASE),
        Regex("""RetroIcons\.(turn|rotate)"""), Regex("""turn-?hint""", RegexOption.IGNORE_CASE), Regex("""d-tt-hint"""))

    private fun code(file: File): String = file.readText()
        .replace(Regex("""/\*[\s\S]*?\*/"""), "")
        .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun `the bottom screen's and the turntable's code draws no turn hint`() {
        val files = listOf("src/main/java/com/santiifm/milou/store/ui/bottom", "src/main/java/com/santiifm/milou/store/stage3d/turntable")
            .flatMap { File(it).listFiles { f -> f.extension == "kt" }.orEmpty().toList() }
        assertTrue("found the sources", files.any { it.name == "TurntableHost.kt" } && files.any { it.name == "StoreBottomScreen.kt" })
        val found = files.flatMap { f -> hints.filter { it.containsMatchIn(code(f)) }.map { "${f.name}: ${it.pattern}" } }
        assertTrue(found.joinToString("\n"), found.isEmpty())
        assertTrue("RetroIcons has no turn arrow", RetroIconsNames.none { it.contains("turn", ignoreCase = true) || it.contains("rotate", ignoreCase = true) })
    }

    @Test
    fun `the details panel with its turntable says nothing of Select or turning`() {
        rule.setContent {
            RetroStoreTheme {
                CompositionLocalProvider(LocalTurntable provides TurntableRenderer.Factory { Quiet(it) }) {
                    StoreBottomScreen(StoreReducer.reduce(StoreFixtures.loaded(), StoreInput.Press(Button.SELECT)).state) { }
                }
            }
        }
        rule.onNodeWithTag("bottom:turntable-3d").assertIsDisplayed()
        for (word in listOf("Select", "Turn", "Rotate", "Drag")) {
            rule.onAllNodesWithText(word, substring = true, ignoreCase = true).assertCountEquals(0)
        }
        rule.onAllNodesWithTag("bottom:turn-hint").assertCountEquals(0)
    }

    private val RetroIconsNames: List<String>
        get() = com.santiifm.milou.store.ui.theme.RetroIcons::class.java.declaredFields.map { it.name }
}
