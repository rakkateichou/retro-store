package com.santiifm.milou.data.library

import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.core.psn.VitaDocIds
import com.santiifm.milou.store.state.RemoveText
import com.santiifm.milou.store.model.removalSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Removing a PS Vita game (plan #26; the owner: removal also for games put in by hand, saves always stay): its stub in
 * `ROMs/psvita`, and with the grant on Vita3K's storage its app, patch and add-ons there. Never `ux0/user`, the saves.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VitaRemovalTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root).apply { consoles(VITA_CONSOLE) } }
    private val storage = FakeVitaStorage()
    private val remover by lazy {
        LibraryRemover(
            kit.lock, kit.db.libraryDao(), kit.db.consoleDao(), kit.locator, kit.scanner, FrontendNotifier(kit.app), kit.queue,
            kit.fs, VitaRemoval(storage) { kit.db.psnContentDao().byFileId(it)?.titleId },
        )
    }

    @After
    fun tearDown() = kit.close()

    private val save = "ux0/user/00/savedata/PCSA00011/sdslot.dat"
    private val other = "ux0/app/PCSE00001/eboot.bin"
    private val licence = "ux0/license/PCSA00011/UP9000-PCSA00011_00-PDUSAP1648614961.rif"
    private val otherLicence = "ux0/license/PCSE00001/UP0001-PCSE00001_00-0000000000000000.rif"

    /** Gravity Rush installed the way the installer does it: in Vita3K, with its stub recorded. */
    private fun installed(): com.santiifm.milou.data.local.entity.DownloadableFileEntity {
        val file = kit.vitaCatalog()
        storage.installed("PCSA00011")
        storage.put("ux0/patch/PCSA00011/eboot.bin", ByteArray(30))
        storage.put("ux0/addcont/PCSA00011/DLC1/x.bin", ByteArray(20))
        storage.put(licence, ByteArray(512))
        storage.put(otherLicence, ByteArray(512))
        storage.put(save, ByteArray(8))
        storage.put(other, ByteArray(5))
        val installer = kit.vitaInstaller(storage, FakeVitaDevice(), File(tmp.root, "vita"), CoroutineScope(Job().apply { cancel() }))
        assertEquals("Already in Vita3K: psvita/Gravity Rush (USA).dpt", runBlocking { installer.shortcut(file) })
        return file
    }

    private fun plan(file: com.santiifm.milou.data.local.entity.DownloadableFileEntity) = runBlocking { remover.plan(kit.titleOf(file)) }

    @Test
    fun `the stub goes, and the game's app, patch, add-ons and licences in Vita3K, never its saves`() {
        val file = installed()

        val plan = plan(file)

        assertEquals(listOf("ux0/app/PCSA00011", "ux0/patch/PCSA00011", "ux0/addcont/PCSA00011", "ux0/license/PCSA00011"), plan.vitaFolders.map { it.path })
        assertFalse(plan.appDataStays)
        assertEquals(listOf("psvita/Gravity Rush (USA).dpt"), kit.rels(plan.present.map { it.path }))
        val summary = removalSummary(plan, kit.roms.absolutePath, cocoon = false)
        assertTrue(summary.goes!!, summary.goes!!.startsWith("1 file and the game in Vita3K · "))
        assertEquals(
            listOf(
                "ROMs/psvita/Gravity Rush (USA).dpt", "Vita3K: ux0/app/PCSA00011", "Vita3K: ux0/patch/PCSA00011",
                "Vita3K: ux0/addcont/PCSA00011", "Vita3K: ux0/license/PCSA00011",
            ),
            summary.paths,
        )
        assertEquals(0, summary.more)

        val result = runBlocking { remover.remove(plan) }

        assertTrue(result.toString(), result is RemovalResult.Removed)
        assertFalse(File(kit.roms, "psvita/Gravity Rush (USA).dpt").exists())
        assertEquals("the saves and the other game (with its licence) stay", listOf(other, otherLicence, save).sorted(), storage.files.keys.sorted())
        assertTrue("nothing under ux0/user was even asked for", storage.deleted.none { it.startsWith("ux0/user") })
        assertNull(runBlocking { kit.db.libraryDao().install(VITA_CONSOLE, file.fileName) })
    }

    @Test
    fun `without the grant only the stub goes, and the confirmation says the game stays in Vita3K`() {
        val file = installed()
        storage.grant = false

        val plan = plan(file)

        assertTrue(plan.vitaFolders.isEmpty())
        assertTrue(plan.appDataStays)
        assertTrue(
            removalSummary(plan, kit.roms.absolutePath, cocoon = false).notes
                .contains("The game itself stays in Vita3K: allow Vita3K's storage in Settings (Start) > Access to remove it too."),
        )

        val result = runBlocking { remover.remove(plan) }

        assertTrue(result.toString(), result is RemovalResult.Removed)
        assertFalse(File(kit.roms, "psvita/Gravity Rush (USA).dpt").exists())
        storage.grant = true
        assertNotNull("the game stays in Vita3K", storage.stat(VitaDocIds.app("PCSA00011")))
        assertTrue(storage.deleted.isEmpty())
    }

    @Test
    fun `a stub put in by hand under another name is the game whose title id it names, and its data goes too`() {
        val file = kit.vitaCatalog()
        kit.file("psvita/GR.dpt").writeText("[vita_game_id] PCSA00011")
        storage.installed("PCSA00011")
        storage.put(save, ByteArray(8))
        kit.scan(VITA_CONSOLE)

        val plan = plan(file)

        assertEquals(listOf("psvita/GR.dpt"), kit.rels(plan.present.map { it.path }))
        assertEquals(listOf("ux0/app/PCSA00011"), plan.vitaFolders.map { it.path })
        assertTrue(runBlocking { remover.remove(plan) } is RemovalResult.Removed)
        assertEquals(listOf(save), storage.files.keys.toList())
    }

    @Test
    fun `a stub put in by hand of a game the catalog doesn't have takes its game in Vita3K along`() {
        kit.vitaCatalog()
        kit.file("psvita/Unknown Game.dpt").writeText("[vita_game_id] PCSE99999\n")
        storage.installed("PCSE99999")
        storage.installed("PCSA00011")
        kit.scan(VITA_CONSOLE)

        val plan = runBlocking { remover.plan(RemovalScope.Local(VITA_CONSOLE, File(kit.roms, "psvita/Unknown Game.dpt").absolutePath)) }

        assertEquals(listOf("psvita/Unknown Game.dpt"), kit.rels(plan.present.map { it.path }))
        assertEquals(listOf("ux0/app/PCSE99999"), plan.vitaFolders.map { it.path })
    }

    @Test
    fun `a folder Vita3K's storage keeps is said, and the rest goes`() {
        val file = installed()
        storage.stuck += "ux0/patch/PCSA00011"

        val result = runBlocking { remover.remove(plan(file)) }

        assertEquals(listOf("Vita3K: ux0/patch/PCSA00011"), (result as RemovalResult.Partial).left)
        assertNull(storage.stat("ux0/app/PCSA00011"))
        assertFalse(File(kit.roms, "psvita/Gravity Rush (USA).dpt").exists())
    }

    @Test
    fun `a Vita game removed as one install is planned the same way`() {
        val file = installed()

        val plan = runBlocking { remover.plan(RemovalScope.Install(VITA_CONSOLE, file.fileName)) }

        assertEquals(listOf("ux0/app/PCSA00011", "ux0/patch/PCSA00011", "ux0/addcont/PCSA00011", "ux0/license/PCSA00011"), plan.vitaFolders.map { it.path })
    }

    @Test
    fun `a removal of the game leaves another region's install in Vita3K that the library has no stub of`() {
        val usa = installed()
        val europe = kit.vitaCatalog("Gravity Rush (Europe).pkg", "PCSF00024", "EP9000-PCSF00024_00-GRAVITYRUSHEU000")
        assertEquals("one title", usa.title, europe.title)
        storage.installed("PCSF00024") // put into Vita3K by the owner, never through the store: no stub

        val plan = plan(usa)

        assertEquals(listOf("ux0/app/PCSA00011", "ux0/patch/PCSA00011", "ux0/addcont/PCSA00011", "ux0/license/PCSA00011"), plan.vitaFolders.map { it.path })
        assertTrue(runBlocking { remover.remove(plan) } is RemovalResult.Removed)
        assertNotNull("the other region's game stays", storage.stat(VitaDocIds.eboot("PCSF00024")))
        assertTrue(storage.deleted.none { "PCSF00024" in it })
    }

    @Test
    fun `a recorded install whose stub was deleted by hand still takes its game in Vita3K along`() {
        val file = installed()
        File(kit.roms, "psvita/Gravity Rush (USA).dpt").delete()

        val plan = plan(file)

        assertEquals(listOf("ux0/app/PCSA00011", "ux0/patch/PCSA00011", "ux0/addcont/PCSA00011", "ux0/license/PCSA00011"), plan.vitaFolders.map { it.path })
    }

    @Test
    fun `Downloads' Delete File takes only the stub, and the game stays in Vita3K, as nothing showed it would go`() {
        val file = installed()

        assertTrue(runBlocking { remover.removeInstall(file) })

        assertFalse(File(kit.roms, "psvita/Gravity Rush (USA).dpt").exists())
        assertNull(runBlocking { kit.db.libraryDao().install(VITA_CONSOLE, file.fileName) })
        assertTrue("nothing asked of Vita3K's storage: ${storage.deleted}", storage.deleted.isEmpty())
        assertNotNull(storage.stat(VitaDocIds.eboot("PCSA00011")))
        assertNotNull(storage.stat("ux0/patch/PCSA00011"))
        assertNotNull(storage.stat("ux0/addcont/PCSA00011"))
    }

    @Test
    fun `a folder Vita3K's storage keeps isn't promised to go at the next start, which doesn't try it`() {
        val file = installed()
        storage.stuck += "ux0/patch/PCSA00011"

        val result = runBlocking { remover.remove(plan(file)) } as RemovalResult.Partial

        assertEquals("Vita3K's storage kept ux0/patch/PCSA00011", result.reason)
        assertEquals(0, result.filesLeft)
        assertEquals(1, result.vitaLeft)
        val said = RemoveText.partial(result.reason, result.filesLeft > 0, result.vitaLeft > 0)
        assertFalse(said, said.contains("next time the app starts"))
        assertTrue(said, said.contains("Vita3K"))
        // Nothing tries it again: the store's message must not say otherwise.
        storage.stuck.clear()
        runBlocking { remover.recover() }
        assertNotNull(storage.stat("ux0/patch/PCSA00011"))
    }

    @Test
    fun `an app folder goes param sfo first, so one a removal cut short never looks installed`() {
        val file = installed()

        runBlocking { remover.remove(plan(file)) }

        val sfo = storage.deleted.indexOf(VitaDocIds.paramSfo("PCSA00011"))
        assertTrue("param.sfo was deleted on its own: ${storage.deleted}", sfo >= 0)
        assertTrue("before its folder: ${storage.deleted}", sfo < storage.deleted.indexOf("ux0/app/PCSA00011"))
    }
}
