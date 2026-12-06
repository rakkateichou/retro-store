package com.santiifm.milou.store.model

import com.santiifm.milou.core.install.Blocked
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.core.install.KeptFile
import com.santiifm.milou.core.install.PlannedFile
import com.santiifm.milou.core.install.QueuedDownload
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.core.install.VitaFolder
import com.santiifm.milou.data.library.Cocoon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the removal's confirmation says: the plan, before the owner confirms (research `removal`, section 6). */
class RemovalSummaryTest {
    private val root = "/storage/emulated/0/ROMs"

    private fun plan(
        delete: List<PlannedFile> = emptyList(),
        keep: List<KeptFile> = emptyList(),
        cancels: List<QueuedDownload> = emptyList(),
        blocked: Blocked? = null,
        inStore: Boolean = true,
        vita: Boolean = false,
    ) = RemovalPlan(
        RemovalScope.Title("nds", "WarioWare - D.I.Y."), "WarioWare - D.I.Y.", listOf("WarioWare - D.I.Y. (USA).zip"),
        delete, keep, emptyList(), emptyList(), cancels, cancels, blocked, inStore, vita,
    )

    private val nds = PlannedFile("$root/nds/WarioWare - D.I.Y. (USA).nds", 134_217_728, FileKind.ROM, null)

    @Test
    fun `what goes, what stays, and that it can come back`() {
        val summary = removalSummary(
            plan(
                listOf(nds),
                listOf(
                    KeptFile("$root/nds/WarioWare - D.I.Y. (USA).sav", KeepReason.SAVE_OR_STATE),
                    KeptFile("$root/nds/WarioWare - D.I.Y. (USA).ml1", KeepReason.SAVE_OR_STATE),
                ),
            ),
            root, cocoon = false,
        )

        assertEquals("Remove WarioWare - D.I.Y.?", summary.title)
        assertEquals("1 file · 128 MB", summary.goes)
        assertEquals(listOf("ROMs/nds/WarioWare - D.I.Y. (USA).nds"), summary.paths)
        assertEquals(listOf("Kept: WarioWare - D.I.Y. (USA).sav, .ml1"), summary.kept)
        assertEquals(listOf("You can get it again anytime."), summary.notes)
        assertTrue(summary.canRemove)
    }

    @Test
    fun `saves stay even when none were found, and Cocoon's line only with Cocoon`() {
        val summary = removalSummary(plan(listOf(nds)), root, cocoon = true)

        assertEquals(listOf("Saves stay."), summary.kept)
        assertTrue(summary.notes.contains(Cocoon.REMOVAL_NOTE))
        assertFalse(removalSummary(plan(listOf(nds)), root, cocoon = false).notes.contains(Cocoon.REMOVAL_NOTE))
    }

    @Test
    fun `a local game can't come back, a Vita game stays in Vita3K, and a queued download is cancelled`() {
        val summary = removalSummary(
            plan(listOf(nds), cancels = listOf(QueuedDownload("nds", "WarioWare - D.I.Y. (Europe).zip", "GAME")), inStore = false, vita = true),
            root, cocoon = false,
        )

        assertEquals(
            listOf(
                "Also cancels: WarioWare - D.I.Y. (Europe)",
                "The game itself stays in Vita3K: allow Vita3K's storage in Settings (Start) > Access to remove it too.",
                "This file isn't in the store.",
            ),
            summary.notes,
        )
    }

    @Test
    fun `the Vita game's note points to where its card's settings have the grant`() {
        val plan = plan(listOf(nds), vita = true)
        assertTrue(
            "The game itself stays in Vita3K: allow Vita3K's storage in Settings (Start) > Access to remove it too." in
                removalSummary(plan, root, cocoon = false).notes,
        )
    }

    @Test
    fun `a Vita game's folders in Vita3K are shown with its stub, and count in the size`() {
        val stub = PlannedFile("$root/psvita/Gravity Rush (USA).dpt", 24, FileKind.ROM, "g")
        val folders = listOf("app", "patch", "addcont").map { VitaFolder("ux0/$it/PCSA00011", 1_000) }
        val plan = plan(listOf(stub)).copy(vitaFolders = folders)

        val summary = removalSummary(plan, root, cocoon = false)

        assertEquals("1 file and the game in Vita3K · ${com.santiifm.milou.util.FileSizeFormat.format(3_024)}", summary.goes)
        assertEquals(
            listOf("ROMs/psvita/Gravity Rush (USA).dpt", "Vita3K: ux0/app/PCSA00011", "Vita3K: ux0/patch/PCSA00011", "Vita3K: ux0/addcont/PCSA00011"),
            summary.paths,
        )
        assertEquals(0, summary.more)
        assertTrue(summary.notes.none { it.startsWith("The game itself stays") })
        assertEquals(
            "the game in Vita3K alone (its stub already gone)",
            "the game in Vita3K · ${com.santiifm.milou.util.FileSizeFormat.format(3_000)}",
            removalSummary(plan().copy(vitaFolders = folders), root, cocoon = false).goes,
        )
    }

    @Test
    fun `a Vita game's four folders, its licence's among them, are all listed with its stub`() {
        val stub = PlannedFile("$root/psvita/Gravity Rush (USA).dpt", 24, FileKind.ROM, "g")
        val folders = listOf("app", "patch", "addcont", "license").map { VitaFolder("ux0/$it/PCSA00011", 1_000) }

        val summary = removalSummary(plan(listOf(stub)).copy(vitaFolders = folders), root, cocoon = false)

        assertEquals(
            listOf(
                "ROMs/psvita/Gravity Rush (USA).dpt", "Vita3K: ux0/app/PCSA00011", "Vita3K: ux0/patch/PCSA00011",
                "Vita3K: ux0/addcont/PCSA00011", "Vita3K: ux0/license/PCSA00011",
            ),
            summary.paths,
        )
        assertEquals(0, summary.more)
    }

    @Test
    fun `four paths, then how many more`() {
        val files = (1..6).map { PlannedFile("$root/psx/Game (USA)/Game (USA) (Track $it).bin", 1_000, FileKind.TRACK, "g") }

        val summary = removalSummary(plan(files), root, cocoon = false)

        assertEquals(4, summary.paths.size)
        assertEquals(2, summary.more)
        assertEquals("6 files · ${com.santiifm.milou.util.FileSizeFormat.format(6_000)}", summary.goes)
    }

    @Test
    fun `blocked or empty, it can't be confirmed, and says why`() {
        val installing = removalSummary(plan(listOf(nds), blocked = Blocked.INSTALLING), root, cocoon = false)
        assertFalse(installing.canRemove)
        assertTrue(installing.notes.contains("It's being installed: remove it once that's done."))

        val noAccess = removalSummary(plan(listOf(nds), blocked = Blocked.NO_ACCESS), root, cocoon = false)
        assertFalse(noAccess.canRemove)
        assertTrue(noAccess.notes.contains("Can't remove it without access to all files."))

        val empty = removalSummary(plan().copy(versions = emptyList()), root, cocoon = false)
        assertFalse(empty.canRemove)
        assertTrue(empty.notes.contains("Nothing of it is left to remove."))
    }
}
