package com.santiifm.milou.store.model

import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.Actions
import com.santiifm.milou.store.state.RemoveFlow
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A PS Vita game (#26) is installed once Vita3K has it, not when its download is done: until then the store shows its
 * install under way, or a Get when it waits for the owner (the grant on Vita3K's storage, a hand-off to try again).
 */
class GameDownloadVitaTest {
    private val vita = "sony_playstation_vita"
    private val rush = StoreItem.OfGame(StoreFixtures.game(vita, "Gravity Rush"))

    private fun done(message: String?) = DownloadItemModel(
        name = "Gravity Rush (USA)", fileName = "Gravity Rush (USA).pkg", downloadSpeed = 0f, progress = 1f,
        fileSize = 1_000L, downloadedBytes = 1_000L, status = DownloadStatus.COMPLETED, message = message, consoleId = vita,
    )

    private fun fold(message: String?) = GameDownload.fold(listOf(done(message))).single()

    private val underWay = listOf(VitaInstaller.READY, VitaInstaller.COPYING, VitaInstaller.WAITS_FOR_ANOTHER, VitaInstaller.INSTALLING)
    private val stuck = listOf(
        VitaInstaller.NEEDS_GRANT, VitaInstaller.HANDOFF_FAILED, VitaInstaller.NO_ZX, VitaInstaller.GONE,
        VitaInstaller.NO_LICENCE, VitaInstaller.noSpace(5L shl 30), VitaInstaller.couldNot("Broken pipe"),
    )

    @Test
    fun `a PS Vita game's download is the game installed only once Vita3K has it`() {
        for (line in underWay) {
            val dl = fold(line)
            assertEquals(line, DownloadPhase.INSTALLING, dl.phase)
            assertTrue(line, dl.inVita3k)
            assertFalse("nothing of the app's runs for it to cancel: $line", dl.open)
        }
        for (line in stuck) assertEquals(line, DownloadPhase.FAILED, fold(line).phase)
        val installed = listOf(
            VitaInstaller.installed("psvita/Gravity Rush (USA).dpt"), VitaInstaller.already("psvita/Gravity Rush (USA).dpt"),
            null, "Installed: psp/Patapon (USA).iso",
        )
        for (line in installed) assertEquals(line, DownloadPhase.DONE, fold(line).phase)
    }

    @Test
    fun `the store says Installing while Vita3K installs it, Get when it waits for the owner, Installed once it has it`() {
        fun data(message: String?) = StoreData(downloads = GameDownload.fold(listOf(done(message))))

        val installing = Actions.of(data(VitaInstaller.INSTALLING), rush)
        assertTrue(installing is ActionState.Progress && installing.installing)
        assertFalse("no hold-to-cancel: nothing of the app's runs for it", (installing as ActionState.Progress).cancellable)
        assertFalse("no Remove while it installs: there is nothing of it yet", RemoveFlow.offered(data(VitaInstaller.INSTALLING), rush))

        // A Get moves a stuck install on (the installer's shortcut): nothing is downloaded again.
        assertEquals(ActionState.Get(rush.game.defaultSize), Actions.of(data(VitaInstaller.NEEDS_GRANT), rush))
        assertEquals(ActionState.Get(rush.game.defaultSize), Actions.of(data(VitaInstaller.HANDOFF_FAILED), rush))

        assertEquals(ActionState.Installed, Actions.of(data(VitaInstaller.installed("psvita/Gravity Rush (USA).dpt")), rush))
    }

    @Test
    fun `every line the installer says about a game is one the store knows how far it has got`() {
        val source = File("src/main/java/com/santiifm/milou/data/library/VitaInstaller.kt").readText()
        // Its lines are the named ones above, never a string written where it is said.
        assertFalse(Regex("""\bnote\([^,]+,\s*"""").containsMatchIn(source))
        assertFalse(Regex("""\bStaged\(\s*"""").containsMatchIn(source))
    }
}
