package com.santiifm.milou.data.library

import android.content.Intent
import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.core.psn.VitaDocIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
 * A PS Vita game's way into Vita3K (plan #26, research/vita.md 7.5): the checked download is staged, copied into
 * Vita3K's storage, handed to Vita3K only while the app is in front, and once Vita3K has installed it the game gets its
 * stub in `ROMs/psvita`, exactly as Cocoon reads it. Vita3K's storage and the device are fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VitaInstallerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root).apply { consoles(VITA_CONSOLE) } }
    private val storage = FakeVitaStorage()
    private val device = FakeVitaDevice()
    /** A scope that runs nothing: the tests move the jobs on themselves ([process]), one step at a time. */
    private val manual = CoroutineScope(Job().apply { cancel() })
    /** For the one test of what happens by itself. */
    private val live = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobsDir by lazy { File(tmp.root, "vita") }
    private var now = 1_000_000L
    private val messages = mutableListOf<String>()
    private val installer by lazy { newInstaller() }

    private fun newInstaller(scope: CoroutineScope = manual, pollMs: Long = 3_600_000) =
        kit.vitaInstaller(storage, device, jobsDir, scope, pollMs) { now }
        .also { it.onMessage = { _, _, m -> synchronized(messages) { messages += m } } }

    @After
    fun tearDown() {
        live.cancel()
        kit.close()
    }

    private val inbox = VitaDocIds.inboxPkg("UP9000-PCSA00011_00-PDUSAP1648614961")
    private val pkgBytes = byteArrayOf(0x7f, 0x50, 0x4b, 0x47, 1, 2, 3, 4)

    private fun download(): File = File(tmp.root, "cache/Gravity Rush (USA).pkg").apply { parentFile!!.mkdirs(); writeBytes(pkgBytes) }

    private fun stage(file: com.santiifm.milou.data.local.entity.DownloadableFileEntity) = runBlocking {
        installer.stage(file, download())
    }

    private fun process() = runBlocking { installer.process() }

    private fun jobs() = runBlocking { installer.jobs() }

    private fun startedCount() = synchronized(device.started) { device.started.size }

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!check()) {
            if (System.currentTimeMillis() > end) fail("Timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    private fun stub() = File(kit.roms, "psvita/Gravity Rush (USA).dpt")

    /** Staged, copied and handed to Vita3K with the app in front. */
    private fun handedOff(): com.santiifm.milou.data.local.entity.DownloadableFileEntity {
        val file = kit.vitaCatalog()
        device.inFront.value = true
        stage(file)
        process()
        assertEquals(1, startedCount())
        return file
    }

    @Test
    fun `a game downloaded in the background waits, and Vita3K installs it once the app is in front`() {
        val installer = newInstaller(live)
        val file = kit.vitaCatalog()
        val download = download()

        val outcome = runBlocking { installer.stage(file, download) }
        waitFor("the copy into Vita3K's storage") { runBlocking { installer.jobs() }.map { it.stage } == listOf(VitaInstaller.INBOX) }

        assertEquals(InstallOutcome.Staged(VitaInstaller.READY), outcome)
        assertFalse("the download left the cache", download.exists())
        assertArrayEquals("Vita3K's copy, in its own storage", pkgBytes, storage.files[inbox])
        assertEquals("the app's copy went once Vita3K's was written", emptyList<String>(), jobsDir.list()!!.filter { it.endsWith(".pkg") })
        assertEquals("nothing started from the background", 0, startedCount())
        assertTrue("nothing in the library yet", File(kit.roms, "psvita").list().isNullOrEmpty())

        device.inFront.value = true
        waitFor("Vita3K to be started") { startedCount() == 1 }

        val intent = device.started.single()
        assertEquals(Vita3k.ZX, intent.component?.packageName)
        assertEquals(Vita3k.ACTIVITY, intent.component?.className)
        assertArrayEquals(
            arrayOf(
                "--pkg", "/storage/emulated/0/Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/$inbox",
                "--zrif", TEST_ZRIF,
            ),
            intent.getStringArrayExtra(Vita3k.EXTRA_ARGS),
        )
        waitFor("the job to be handed") { runBlocking { installer.jobs() }.map { it.stage } == listOf(VitaInstaller.HANDED) }
    }

    @Test
    fun `back in front, the installer looks again by itself until the game is in`() {
        val installer = newInstaller(live, pollMs = 20)
        device.inFront.value = true
        runBlocking { installer.stage(kit.vitaCatalog(), download()) }
        waitFor("Vita3K to be started") { startedCount() == 1 }

        storage.installed("PCSA00011")

        waitFor("the stub") { stub().exists() }
    }

    @Test
    fun `once Vita3K has installed it, the stub is written exactly, recorded, and Vita3K's copy of the PKG goes`() {
        val file = handedOff()
        storage.installed("PCSA00011")

        process() // the eboot.bin's size, first seen
        assertFalse("not done at the first look", stub().exists())
        process()

        assertEquals("[vita_game_id] PCSA00011", stub().readText())
        assertArrayEquals("24 bytes, no newline", "[vita_game_id] PCSA00011".toByteArray(Charsets.US_ASCII), stub().readBytes())
        assertEquals("nothing else in the folder (no temporary file)", listOf("Gravity Rush (USA).dpt"), File(kit.roms, "psvita").list()!!.toList())
        assertEquals(listOf("psvita/Gravity Rush (USA).dpt"), kit.recorded(file))
        assertNull("Vita3K's copy of the PKG went", storage.files[inbox])
        assertNotNull("the game stays", storage.files[VitaDocIds.eboot("PCSA00011")])
        assertEquals(emptyList<VitaInstaller.VitaJob>(), jobs())
        assertEquals("Installed in Vita3K: psvita/Gravity Rush (USA).dpt", messages.last())
        assertEquals("the library has it, as the catalog's game", listOf("psvita/Gravity Rush (USA).dpt"), kit.entries(VITA_CONSOLE))
    }

    @Test
    fun `an eboot that is still being written isn't taken for a finished install`() {
        handedOff()
        storage.installed("PCSA00011", eboot = 50)
        process()
        storage.installed("PCSA00011", eboot = 100)

        process()
        assertFalse("still growing", stub().exists())
        process()
        assertTrue("the same size twice", stub().exists())
    }

    @Test
    fun `the install isn't done while Vita3K is in front`() {
        handedOff()
        device.inFront.value = false // Vita3K's activity is in front
        storage.installed("PCSA00011")

        process()
        process()

        assertFalse(stub().exists())
        assertEquals(listOf(VitaInstaller.HANDED), jobs().map { it.stage })
    }

    @Test
    fun `a stub the owner made for the title counts, with no second stub and nothing recorded`() {
        val legacy = kit.file("psvita/GRAVITY RUSH.dpt").apply { writeText("[vita_game_id] PCSA00011") }
        val file = handedOff()
        storage.installed("PCSA00011")

        process()
        process()

        assertEquals(listOf("GRAVITY RUSH.dpt"), File(kit.roms, "psvita").list()!!.toList())
        assertEquals("[vita_game_id] PCSA00011", legacy.readText())
        assertEquals(emptyList<String>(), kit.recorded(file))
        assertEquals("Installed in Vita3K: psvita/GRAVITY RUSH.dpt", messages.last())
    }

    @Test
    fun `a stub of another game with the same name gets the title id added`() {
        kit.file("psvita/Gravity Rush (USA).dpt").writeText("[vita_game_id] PCSE00001")
        handedOff()
        storage.installed("PCSA00011")

        process()
        process()

        assertEquals("[vita_game_id] PCSA00011", File(kit.roms, "psvita/Gravity Rush (USA) [PCSA00011].dpt").readText())
        assertEquals("[vita_game_id] PCSE00001", stub().readText())
    }

    @Test
    fun `a game Vita3K already has gets its stub without a download`() {
        val file = kit.vitaCatalog()
        storage.installed("PCSA00011")

        val said = runBlocking { installer.shortcut(file) }

        assertEquals("Already in Vita3K: psvita/Gravity Rush (USA).dpt", said)
        assertEquals("[vita_game_id] PCSA00011", stub().readText())
        assertEquals(listOf("psvita/Gravity Rush (USA).dpt"), kit.recorded(file))
        assertEquals(0, startedCount())
    }

    @Test
    fun `a game Vita3K doesn't have is downloaded`() {
        val file = kit.vitaCatalog()

        assertNull(runBlocking { installer.shortcut(file) })
        assertNull("and without the grant nothing can be seen", runBlocking { storage.grant = false; installer.shortcut(file) })
    }

    @Test
    fun `without the grant the PKG waits in the app's files, and goes on once the owner gives it`() {
        storage.grant = false
        val file = kit.vitaCatalog()
        device.inFront.value = true

        val outcome = stage(file)
        process()

        assertEquals(InstallOutcome.Staged(VitaInstaller.NEEDS_GRANT), outcome)
        assertEquals(VitaInstaller.NEEDS_GRANT, messages.last())
        assertTrue(storage.files.isEmpty())
        assertEquals(listOf("UP9000-PCSA00011_00-PDUSAP1648614961.pkg"), jobsDir.list()!!.filter { it.endsWith(".pkg") })
        assertEquals(0, startedCount())

        storage.grant = true
        process()

        assertArrayEquals(pkgBytes, storage.files[inbox])
        assertEquals(1, startedCount())
    }

    @Test
    fun `a hand-off that installs nothing fails, and only a Get of the game tries again`() {
        val file = handedOff()
        now += VitaInstaller.NOTHING_AFTER_MS + 1

        process()

        assertEquals(VitaInstaller.HANDOFF_FAILED, messages.last())
        assertEquals(listOf(VitaInstaller.INBOX to 1), jobs().map { it.stage to it.failures })
        process()
        assertEquals("not again by itself (Vita3K may be running a game)", 1, startedCount())

        assertEquals(VitaInstaller.READY, runBlocking { installer.shortcut(file) })
        process()
        assertEquals("started again", 2, startedCount())
    }

    @Test
    fun `a hand-off that hasn't installed anything yet waits while Vita3K may still be at it`() {
        handedOff()
        now += VitaInstaller.NOTHING_AFTER_MS - 1

        process()

        assertEquals(listOf(VitaInstaller.HANDED), jobs().map { it.stage })
    }

    @Test
    fun `one game at a time goes to Vita3K`() {
        val gravity = kit.vitaCatalog()
        val wipeout = kit.vitaCatalog("WipEout 2048 (USA).pkg", "PCSA00015", "UP9000-PCSA00015_00-WIPEOUT2048USA00")
        device.inFront.value = true
        stage(gravity)
        runBlocking { installer.stage(wipeout, File(tmp.root, "w.pkg").apply { writeBytes(pkgBytes) }) }

        process()
        process()

        assertEquals(1, startedCount())
        storage.installed("PCSA00011")
        process()
        process()
        assertTrue(stub().exists())
        process()
        assertEquals("the next one once the first is done", 2, startedCount())
    }

    @Test
    fun `the jobs outlast a restart, and the licence is never written down or logged`() {
        ShadowLog.clear()
        val file = kit.vitaCatalog()
        stage(file)
        process()

        val after = newInstaller()

        assertEquals(listOf(file.fileName), runBlocking { after.jobs() }.map { it.fileName })
        val written = jobsDir.walk().filter { it.isFile }.map { it.readBytes().toString(Charsets.ISO_8859_1) }.toList()
        assertTrue(written.isNotEmpty())
        assertTrue("no zRIF in the app's files", written.none { it.contains(TEST_ZRIF) })
        device.inFront.value = true
        runBlocking { after.process() }
        assertEquals(1, startedCount())
        assertTrue("no zRIF in the log", ShadowLog.getLogs().none { it.msg.orEmpty().contains(TEST_ZRIF) })
    }

    @Test
    fun `without Vita3K ZX nothing is handed off, and the message says why`() {
        device.packages = setOf(Vita3k.OFFICIAL)
        device.inFront.value = true
        stage(kit.vitaCatalog())

        process()

        assertEquals(0, startedCount())
        assertEquals("Vita3K ZX isn't installed: it installs PS Vita games", messages.last())
    }

    @Test
    fun `a game Vita3K installed while the app was away more than 20 minutes isn't taken for a failed hand-off`() {
        handedOff()
        // Vita3K in front: the poll looks once, nothing there yet.
        device.inFront.value = false
        process()
        // Vita3K installs it and quits; the owner opens the app 25 minutes later.
        storage.installed("PCSA00011")
        now += 25 * 60_000L
        device.inFront.value = true

        process()
        assertEquals("still handed, confirmed at the next look", listOf(VitaInstaller.HANDED to 0), jobs().map { it.stage to it.failures })
        process()

        assertEquals("[vita_game_id] PCSA00011", stub().readText())
        assertEquals(emptyList<VitaInstaller.VitaJob>(), jobs())
        assertEquals("not handed to Vita3K again", 1, startedCount())
    }

    @Test
    fun `a hand-off taken for failed that Vita3K finished later is noticed, not handed again`() {
        val file = handedOff()
        now += VitaInstaller.NOTHING_AFTER_MS + 1
        process()
        assertEquals(listOf(VitaInstaller.INBOX to 1), jobs().map { it.stage to it.failures })

        // Vita3K was slow: the game is there now. A Get of it, or the next look, finds it.
        storage.installed("PCSA00011")
        assertEquals(VitaInstaller.READY, runBlocking { installer.shortcut(file) })
        process()
        process()

        assertEquals("[vita_game_id] PCSA00011", stub().readText())
        assertEquals(emptyList<VitaInstaller.VitaJob>(), jobs())
        assertEquals("no second install of a game Vita3K has", 1, startedCount())
    }

    @Test
    fun `a start of Vita3K that fails right after the copy keeps the job, and the next start hands it off`() {
        var refuse = true
        val refusing = object : VitaDevice by device {
            override fun start(intent: Intent) {
                if (refuse) throw SecurityException("Permission Denial: starting Intent")
                device.start(intent)
            }
        }
        val installer = kit.vitaInstaller(storage, refusing, jobsDir, manual, clock = { now })
            .also { it.onMessage = { _, _, m -> synchronized(messages) { messages += m } } }
        device.inFront.value = true
        runBlocking { installer.stage(kit.vitaCatalog(), download()) }

        runBlocking { installer.process() }
        runBlocking { installer.process() }

        assertArrayEquals("Vita3K's copy is there", pkgBytes, storage.files[inbox])
        assertEquals("kept, not dropped as gone: $messages", listOf(VitaInstaller.INBOX), runBlocking { installer.jobs() }.map { it.stage })
        assertFalse(messages.toString(), VitaInstaller.GONE in messages)
        refuse = false
        runBlocking { installer.process() }
        assertEquals(1, startedCount())
        assertEquals(listOf(VitaInstaller.HANDED), runBlocking { installer.jobs() }.map { it.stage })
    }

    @Test
    fun `a job left staged whose copy is in Vita3K's storage goes on from there`() {
        device.inFront.value = true
        val file = kit.vitaCatalog()
        // What an older run left: the copy made and the app's own deleted, the job still STAGED.
        stage(file)
        jobsDir.listFiles()!!.filter { it.name.endsWith(".pkg") }.forEach { it.delete() }
        storage.put(inbox, pkgBytes)

        process()

        assertEquals(1, startedCount())
        assertFalse(messages.toString(), VitaInstaller.GONE in messages)
    }

    @Test
    fun `a title whose app folder is only half there isn't taken for installed`() {
        val file = kit.vitaCatalog()
        // A removal cut short: param.sfo left, eboot.bin and the rest gone.
        storage.installed("PCSA00011")
        storage.files.remove(VitaDocIds.eboot("PCSA00011"))

        assertNull("downloaded and installed again", runBlocking { installer.shortcut(file) })
        assertFalse(stub().exists())
    }

    @Test
    fun `a game waiting for another goes to Vita3K in the run that finishes the other, also when it is listed first`() {
        val gravity = kit.vitaCatalog()
        val wipeout = kit.vitaCatalog("WipEout 2048 (USA).pkg", "PCSA00015", "UP9000-PCSA00015_00-WIPEOUT2048USA00")
        device.inFront.value = true
        stage(gravity)
        process()
        now += VitaInstaller.NOTHING_AFTER_MS + 1 // that hand-off installed nothing (a game was running in Vita3K)
        process()
        assertEquals(listOf(VitaInstaller.INBOX to 1), jobs().map { it.stage to it.failures })
        runBlocking { installer.stage(wipeout, File(tmp.root, "w.pkg").apply { writeBytes(pkgBytes) }) }
        process()
        assertEquals(2, startedCount())
        // The owner gets Gravity Rush again: it waits for WipEout, which is after it in the jobs file.
        assertEquals(VitaInstaller.READY, runBlocking { installer.shortcut(gravity) })
        assertEquals(listOf("Gravity Rush (USA).pkg", "WipEout 2048 (USA).pkg"), jobs().map { it.fileName })

        storage.installed("PCSA00015")
        process() // WipEout's eboot.bin, first seen
        assertEquals(2, startedCount())
        process() // WipEout done: Gravity Rush goes in the same run, with nothing left to look again for it

        assertTrue(File(kit.roms, "psvita/WipEout 2048 (USA).dpt").exists())
        assertEquals(3, startedCount())
    }

    @Test
    fun `a download whose catalog was refreshed meanwhile still finds its licence and its SHA-256`() {
        val queued = kit.vitaCatalog(sha256 = "ab".repeat(32))
        // Refresh catalog: the console's files are deleted and inserted again, with new ids (psn_content follows).
        runBlocking { kit.db.downloadableFileDao().deleteFilesByConsoleId(VITA_CONSOLE) }
        val again = kit.vitaCatalog(sha256 = "ab".repeat(32))
        assertTrue(again.id != queued.id)

        assertEquals("ab".repeat(32), runBlocking { installer.sha256Of(queued) })
        val outcome = stage(queued)

        assertEquals(InstallOutcome.Staged(VitaInstaller.READY), outcome)
        assertEquals(listOf(VitaInstaller.STAGED), jobs().map { it.stage })
    }

    @Test
    fun `a dropped install goes with its files, and never reaches Vita3K`() {
        storage.grant = false
        val file = kit.vitaCatalog()
        stage(file)
        assertEquals(listOf("UP9000-PCSA00011_00-PDUSAP1648614961.pkg"), jobsDir.list()!!.filter { it.endsWith(".pkg") })

        // Downloads: "Delete File" on its finished entry (or a removal of the title).
        runBlocking { installer.drop(file.consoleId, file.fileName) }
        storage.grant = true
        device.inFront.value = true
        process()

        assertEquals(emptyList<VitaInstaller.VitaJob>(), jobs())
        assertEquals("its PKG went", emptyList<String>(), jobsDir.list()!!.filter { it.endsWith(".pkg") })
        assertEquals("nothing handed to Vita3K", 0, startedCount())
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `a dropped install whose copy is in Vita3K's storage takes that copy along, and only that`() {
        val file = kit.vitaCatalog()
        stage(file)
        process() // copied into Vita3K's storage; the app isn't in front
        val other = VitaDocIds.inboxPkg("UP9000-PCSA00015_00-WIPEOUT2048USA00")
        val wipeout = kit.vitaCatalog("WipEout 2048 (USA).pkg", "PCSA00015", "UP9000-PCSA00015_00-WIPEOUT2048USA00")
        runBlocking { installer.stage(wipeout, File(tmp.root, "w.pkg").apply { writeBytes(pkgBytes) }) }
        process()
        storage.put(save, ByteArray(4))

        runBlocking { installer.drop(file.consoleId, file.fileName) }

        assertNull(storage.files[inbox])
        assertArrayEquals("the other game's copy stays", pkgBytes, storage.files[other])
        assertEquals(listOf(save, other).sorted(), storage.files.keys.sorted())
        assertEquals(listOf("WipEout 2048 (USA).pkg"), jobs().map { it.fileName })
    }

    @Test
    fun `PKGs no job has go at the first run, in the app's files and in Vita3K's inbox, and the jobs' own stay`() {
        val file = kit.vitaCatalog()
        stage(file)
        val stray = File(jobsDir, "UP9000-PCSE00001_00-GONEGAME00000000.pkg").apply { writeBytes(pkgBytes) }
        val strayInbox = VitaDocIds.inboxPkg("UP9000-PCSE00002_00-GONEGAME00000001")
        storage.put(strayInbox, pkgBytes)
        storage.put(save, ByteArray(4))
        storage.put("ux0/app/PCSE00002/eboot.bin", ByteArray(4))
        val note = File(jobsDir, "notes.txt").apply { writeText("not a PKG") }

        process()

        assertFalse("a staged PKG of no job", stray.exists())
        assertNull("an inbox PKG of no job", storage.files[strayInbox])
        assertArrayEquals("the job's own, copied on", pkgBytes, storage.files[inbox])
        assertEquals(listOf(VitaInstaller.INBOX), jobs().map { it.stage })
        assertTrue("nothing but PKGs", note.exists())
        assertEquals("nothing outside the inbox", listOf(inbox, "ux0/app/PCSE00002/eboot.bin", save).sorted(), storage.files.keys.sorted())
    }

    @Test
    fun `an unreadable jobs file deletes no PKG`() {
        jobsDir.mkdirs()
        val staged = File(jobsDir, "UP9000-PCSA00011_00-PDUSAP1648614961.pkg").apply { writeBytes(pkgBytes) }
        storage.put(inbox, pkgBytes)
        File(jobsDir, "jobs.json").writeText("[{\"consoleId\": ")

        process()

        assertTrue(staged.exists())
        assertArrayEquals(pkgBytes, storage.files[inbox])
    }

    private val save = "ux0/user/00/savedata/PCSA00011/sdslot.dat"
}
