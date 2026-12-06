package com.santiifm.milou.data.library

import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.core.psn.VitaDocIds
import com.santiifm.milou.data.local.entity.QueueEntity
import com.santiifm.milou.data.service.RoomQueueStore
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.effects.StoreDlc
import com.santiifm.milou.store.model.CatalogFile
import com.santiifm.milou.store.model.Dlc
import com.santiifm.milou.store.model.DlcBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File

/**
 * A PS Vita DLC's way into Vita3K: its download is staged and handed to Vita3K like a game's, with the DLC's own zRIF;
 * it is installed once Vita3K's `ux0/addcont/<title id>/<folder>` is there, and no stub goes into the library. The
 * store's page reads which DLC a game has and which Vita3K has. Vita3K's storage and the device are fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VitaDlcInstallTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root).apply { consoles(VITA_CONSOLE) } }
    private val storage = FakeVitaStorage()
    private val device = FakeVitaDevice().apply { inFront.value = true }
    /** A scope that runs nothing: the tests move the jobs on themselves. */
    private val manual = CoroutineScope(Job().apply { cancel() })
    private val messages = mutableListOf<String>()
    private val installer by lazy {
        kit.vitaInstaller(storage, device, File(tmp.root, "vita"), manual).also { it.onMessage = { _, _, m -> messages += m } }
    }

    private val folder = "GRAVITYDLC000001"
    private val addcont = "ux0/addcont/PCSA00011/$folder"
    private val inbox = VitaDocIds.inboxPkg("UP9000-PCSA00011_00-GRAVITYDLC000001")
    private val pkgBytes = byteArrayOf(0x7f, 0x50, 0x4b, 0x47, 9, 9)

    @After
    fun tearDown() = kit.close()

    private fun download(): File = File(tmp.root, "cache/dlc.pkg").apply { parentFile!!.mkdirs(); writeBytes(pkgBytes) }

    private fun process() = runBlocking { installer.process() }

    @Test
    fun `a DLC goes to Vita3K with its own zRIF, and is in once its addcont folder is, with no stub`() {
        ShadowLog.clear()
        kit.vitaCatalog()
        storage.installed("PCSA00011")
        val file = VitaDlcFile.of(kit.vitaDlc(sha256 = "ab".repeat(32)))

        assertEquals("the DLC's SHA-256 is the one checked", "ab".repeat(32), runBlocking { installer.sha256Of(file) })
        assertNull("not in Vita3K yet: it downloads", runBlocking { installer.shortcut(file) })
        assertEquals(InstallOutcome.Staged(VitaInstaller.READY), runBlocking { installer.stage(file, download()) })
        process()

        assertArrayEquals("Vita3K's copy, in its own storage", pkgBytes, storage.files[inbox])
        assertArrayEquals(
            arrayOf("--pkg", "/storage/emulated/0/Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/$inbox", "--zrif", TEST_DLC_ZRIF),
            device.started.single().getStringArrayExtra(Vita3k.EXTRA_ARGS),
        )
        assertEquals(listOf(folder), runBlocking { installer.jobs() }.map { it.dlc })

        // Vita3K extracts into the folder, decrypts into <folder>_dec, then puts that in the folder's place.
        storage.put("$addcont/sce_sys/param.sfo", ByteArray(8))
        storage.put("${addcont}_dec/sce_sys/param.sfo", ByteArray(8))
        process()
        process()
        assertEquals("not while it decrypts", listOf(VitaInstaller.HANDED), runBlocking { installer.jobs() }.map { it.stage })
        storage.delete("${addcont}_dec")
        process() // first seen
        assertEquals(listOf(VitaInstaller.HANDED), runBlocking { installer.jobs() }.map { it.stage })
        process()

        assertEquals("Installed in Vita3K: $addcont", messages.last())
        assertEquals(emptyList<VitaInstaller.VitaJob>(), runBlocking { installer.jobs() })
        assertNull("Vita3K's copy of the PKG went", storage.files[inbox])
        assertTrue("no stub for a DLC", File(kit.roms, "psvita").list().isNullOrEmpty())
        assertEquals("nothing recorded in the library", emptyList<String>(), kit.recorded(file))
        assertTrue("the game stays", storage.files.containsKey(VitaDocIds.eboot("PCSA00011")))
        val logged = ShadowLog.getLogs().joinToString("\n") { "${it.tag}: ${it.msg}" }
        assertFalse("no zRIF in the log:\n$logged", logged.contains(TEST_DLC_ZRIF) || logged.contains(TEST_ZRIF))
        assertFalse("no zRIF in the jobs file", File(tmp.root, "vita/jobs.json").readText().contains(TEST_DLC_ZRIF))
    }

    @Test
    fun `a DLC whose game Vita3K doesn't have (removed meanwhile) waits for it, and goes in once it is there`() {
        kit.vitaCatalog()
        val file = VitaDlcFile.of(kit.vitaDlc())
        runBlocking { installer.stage(file, download()) }
        process()

        assertEquals("nothing started", 0, device.started.size)
        assertEquals(VitaInstaller.NO_GAME, messages.last())
        assertEquals(VitaLine.STUCK, VitaInstaller.lineOf(messages.last()))

        storage.installed("PCSA00011")
        process()
        assertEquals(1, device.started.size)
    }

    @Test
    fun `a DLC Vita3K has isn't downloaded again`() {
        kit.vitaCatalog()
        storage.installed("PCSA00011")
        val file = VitaDlcFile.of(kit.vitaDlc())
        storage.put("$addcont/sce_sys/param.sfo", ByteArray(8))

        assertEquals("Already in Vita3K: $addcont", runBlocking { installer.shortcut(file) })
        assertEquals(0, device.started.size)
        assertTrue(File(kit.roms, "psvita").list().isNullOrEmpty())
    }

    @Test
    fun `a saved DLC download is found again by its file name`() = runBlocking {
        val row = kit.vitaDlc()
        val file = VitaDlcFile.of(row)
        assertEquals("Costume Pack [UP9000-PCSA00011_00-GRAVITYDLC000001].pkg", file.fileName)

        val store = RoomQueueStore(kit.db.libraryDao(), kit.db.browseDao(), installer)
        assertEquals(file, store.fileFor(QueueEntity(VITA_CONSOLE, file.fileName, 1, "QUEUED", source = VitaDlcFile.SOURCE)))
        assertNull(
            "gone from the list",
            store.fileFor(QueueEntity(VITA_CONSOLE, "Other [UP9000-PCSA00011_00-NOSUCHDLC0000001].pkg", 1, "QUEUED", source = VitaDlcFile.SOURCE)),
        )
    }

    @Test
    fun `a game's page gets its version's DLC, and says why they can't be got until Vita3K has the game`() = runBlocking {
        val game = kit.vitaCatalog()
        kit.vitaDlc()
        kit.vitaDlc(contentId = "UP9000-PCSA00011_00-ANOTHERDLC000002", name = "Another Pack", size = 2_000)
        kit.vitaDlc(contentId = "UP9000-PCSA00015_00-WIPEOUTDLC000001", titleId = "PCSA00015", name = "Not Gravity Rush's")
        val versions = VersionGrouper.group(listOf(catalogFile(game.id, game.fileName)))
        val dlc = StoreDlc(kit.db.psnContentDao(), kit.locator, { installer }, { error("no downloads here") })

        val before = dlc.of(VITA_CONSOLE, versions)!!.byVersion.values.single()
        assertEquals(
            listOf(Dlc("UP9000-PCSA00011_00-ANOTHERDLC000002", "Another Pack", 2_000, "ANOTHERDLC000002"), Dlc("UP9000-PCSA00011_00-GRAVITYDLC000001", "Costume Pack", 16, folder)),
            before.items,
        )
        assertEquals(DlcBlock.NO_GAME, before.block)

        storage.installed("PCSA00011")
        storage.put("$addcont/sce_sys/param.sfo", ByteArray(8))
        storage.put("ux0/addcont/PCSA00011/ANOTHERDLC000002/sce_sys/param.sfo", ByteArray(8))
        storage.put("ux0/addcont/PCSA00011/ANOTHERDLC000002_dec/sce_sys/param.sfo", ByteArray(8))
        val after = dlc.of(VITA_CONSOLE, versions)!!.byVersion.values.single()
        assertNull(after.block)
        assertEquals("a folder still being decrypted isn't in", setOf(folder), after.installed)

        storage.grant = false
        assertEquals(DlcBlock.NO_GRANT, dlc.of(VITA_CONSOLE, versions)!!.byVersion.values.single().block)
        kit.settings.libraryMode.value = false
        assertEquals(DlcBlock.NO_LIBRARY, dlc.of(VITA_CONSOLE, versions)!!.byVersion.values.single().block)
    }

    private fun catalogFile(id: Long, fileName: String) = CatalogFile(
        id = id, name = fileName.removeSuffix(".pkg"), fileName = fileName, consoleId = VITA_CONSOLE, fileSize = 16,
        fileExtension = "pkg", title = "Gravity Rush", displayTitle = "Gravity Rush", nameKey = fileName.removeSuffix(".pkg").lowercase(),
        regions = "|USA|", languages = "", flags = 0, disc = 0, regionRank = 0, contentType = CatalogFile.GAME,
    )
}
