package com.santiifm.milou.data.library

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
}
