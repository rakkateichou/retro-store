package com.santiifm.milou.store.ui.parts

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.ui.theme.CoverSource
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Milou r: a game's box art: no title flashing up before the art comes, the designed placeholder only for none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoverArtTest {
    @get:Rule
    val rule = createComposeRule()

    private val item = StoreItem.OfGame(StoreFixtures.game(StoreFixtures.SNES, "Chrono Trigger"))
    private val title = item.parts.full

    private fun show(covers: CoverSource) = rule.setContent {
        RetroStoreTheme(covers) { CoverArt(item, Modifier.size(120.dp, 160.dp)) }
    }

    private fun titles() = rule.onAllNodesWithText(title).fetchSemanticsNodes().size

    @Test
    fun `while its art is looked up only its tones show, its title once there is none`() {
        val answer = CompletableDeferred<String?>()
        show(CoverSource { _, _ -> answer.await() })
        rule.waitForIdle()
        assertEquals("no title before the lookup says", 0, titles())
        answer.complete(null)
        rule.waitForIdle()
        assertEquals("none: the designed placeholder", 1, titles())
    }

    @Test
    fun `art already known shows at once, never looked up again, and its title never shows`() {
        var asked = 0
        show(object : CoverSource {
            override suspend fun url(consoleId: String, name: String): String? { asked++; return null }
            override fun known(consoleId: String, name: String) = "https://example.invalid/cover.png"
        })
        rule.waitForIdle()
        assertEquals(0, asked)
        // The image can't load here (no network in tests): it fails, and only then the placeholder shows.
        rule.waitUntil(5_000) { titles() == 1 }
    }
}
