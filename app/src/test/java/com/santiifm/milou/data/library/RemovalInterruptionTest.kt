package com.santiifm.milou.data.library

import android.Manifest
import android.app.AppOpsManager
import android.os.Process
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.data.service.DownloadKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.AccessDeniedException

/**
 * Removals and installs that something stops or changes halfway: a download that moves on to its install while the
 * owner confirms, a Cancel or a closed page in the middle of the files, a kill after the journal, a copy put back after
 * a removal that couldn't delete everything, a start without all files access.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovalInterruptionTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** The disk, with a rename that waits (and may fail) when told to, deletes that fail, and no sight at all. */
    private class StoppableDisk : CaseFoldingFileOps() {
        var blockMoveAt = -1
        var failBlockedMove = false
        var moves = 0
        val reached = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()
        var failDelete: (File) -> Boolean = { false }
        var onDelete: (File) -> Unit = {}

        /** What FUSE may show an app without all files access: nothing, and every delete refused. */
        var blind = false

        override fun exists(file: File) = !blind && super.exists(file)

        override fun move(from: File, to: File) {
            if (moves++ == blockMoveAt) {
                reached.complete(Unit)
                runBlocking { proceed.await() }
                if (failBlockedMove) throw IOException("Read-only file system")
            }
            super.move(from, to)
        }

        override fun delete(file: File): Boolean {
            if (blind) throw AccessDeniedException(file.path)
            onDelete(file)
            if (failDelete(file)) throw IOException("Device or resource busy")
            return super.delete(file)
        }
    }

    /** Archives whose extraction of a disc 2 waits for [release]. */
    private class SlowArchives : ZipArchives() {
        val extracting = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        override fun extract(source: File, targets: Map<Int, File>, onProgress: (Float) -> Unit): List<File> {
            if (targets.values.any { it.name.contains("Disc 2") }) {
                extracting.complete(Unit)
                runBlocking { release.await() }
            }
            return super.extract(source, targets, onProgress)
        }
    }

    private val disk = StoppableDisk()
    private val archives = SlowArchives()
    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root, disk, archives) }

    @After
    fun tearDown() = kit.close()

    private fun there(path: String) = File(kit.roms, path).exists()

    private fun state(file: DownloadableFileEntity) = runBlocking { kit.db.libraryDao().install(file.consoleId, file.fileName)?.state }

    private fun item(file: DownloadableFileEntity, status: DownloadStatus) = DownloadItemModel(
        file.name, file.fileName, downloadSpeed = 0f, progress = 0f, fileSize = file.fileSize, status = status,
        consoleId = file.consoleId, source = file.contentType,
    )

    private fun binCueZip() =
        kit.zip("Game (USA).zip", "Game (USA).cue" to 100, "Game (USA) (Track 1).bin" to 2_000, "Game (USA) (Track 2).bin" to 500)

    private fun binCue(): DownloadableFileEntity {
        kit.consoles(PSX)
        val game = kit.catalog(PSX, "Game (USA).zip")
        kit.install(game, binCueZip())
        return game
    }

    private val trackFiles = listOf("psx/Game (USA)/Game (USA) (Track 1).bin", "psx/Game (USA)/Game (USA) (Track 2).bin", "psx/Game (USA)/Game (USA).cue")
    private val hiddenTrack2 = "psx/Game (USA)/.Game (USA) (Track 2).bin.rs-removing"

    /** A removal of [game] whose delete of track 2 fails: Partial, the track hidden and journaled. */
    private fun partial(game: DownloadableFileEntity) {
        disk.failDelete = { it.name.endsWith(".rs-removing") && it.name.contains("Track 2") }
        val result = kit.remove(kit.titleOf(game))
        assertTrue(result.toString(), result is RemovalResult.Partial)
        disk.failDelete = { false }
        assertTrue(there(hiddenTrack2))
    }

    private fun setAccess(granted: Boolean) {
        val app = shadowOf(kit.app)
        if (granted) app.grantPermissions(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
        else app.denyPermissions(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
        shadowOf(kit.app.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", Process.myUid(), kit.app.packageName,
            if (granted) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_ERRORED,
        )
        assertEquals(granted, kit.locator.hasAllFilesAccess())
    }

    /** Disc 1 installed; disc 2 in the downloads list, downloading when the owner is shown the plan. */
    private fun discOneAndDownloadingTwo(): Pair<DownloadableFileEntity, DownloadableFileEntity> {
        kit.consoles(PSX)
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")
        val disc2 = kit.catalog(PSX, "Game (USA) (Disc 2).chd")
        kit.install(disc1, kit.download(disc1.fileName))
        kit.queue.listed += item(disc2, DownloadStatus.DOWNLOADING)
        return disc1 to disc2
    }

    @Test
    fun `a download that went on to install while the owner confirmed blocks the removal, and is left alone`() {
        val (disc1, disc2) = discOneAndDownloadingTwo()
        val plan = kit.plan(kit.titleOf(disc1))
        assertNull(plan.blocked)
        assertEquals(listOf(disc2.fileName), plan.cancels.map { it.fileName })

        // While the confirmation is up, disc 2's download finishes and its install starts.
        kit.queue.listed.replaceAll { if (it.fileName == disc2.fileName) it.copy(status = DownloadStatus.COPYING) else it }
        val result = kit.remove(plan)

        assertEquals(RemovalResult.Failed(LibraryRemover.INSTALLING), result)
        assertEquals("nothing discarded", emptyList<Any>(), kit.queue.discarded)
        assertTrue(there("psx/Game (USA)/Game (USA) (Disc 1).chd"))
    }

    @Test
    fun `a plan that changed meanwhile comes back to be confirmed, with the title's downloads as they were`() {
        val (disc1, disc2) = discOneAndDownloadingTwo()
        val plan = kit.plan(kit.titleOf(disc1))
        File(kit.roms, "psx/Game (USA)/Game (USA) (Disc 1).chd").appendBytes(ByteArray(4))

        val result = kit.remove(plan)

        assertTrue(result.toString(), result is RemovalResult.Changed)
        assertEquals("disc 2's download is still there", emptyList<Any>(), kit.queue.discarded)
        assertEquals(listOf(disc2.fileName), kit.queue.listed.map { it.fileName })
    }

    @Test
    fun `a torrent with all its bytes in but its install not started is cancelled with the title, and doesn't install after it`() = runBlocking {
        val (disc1, disc2) = discOneAndDownloadingTwo()
        // Disc 2's torrent got its last byte: the progress bridge shows it COMPLETED while its run waits for the disk to
        // flush (up to 15 s); only its install, next, sets COPYING.
        val flushed = CompletableDeferred<Unit>()
        val run = launch(Dispatchers.Default) { flushed.await(); kit.installer.install(disc2, kit.download(disc2.fileName)) }
        kit.queue.runs[DownloadKey.of(disc2)] = run
        kit.queue.listed.replaceAll { if (it.fileName == disc2.fileName) it.copy(status = DownloadStatus.COMPLETED) else it }
        val plan = kit.plan(kit.titleOf(disc1))

        disk.moves = 0
        disk.blockMoveAt = 0
        val removal = async(Dispatchers.Default) { kit.remover.remove(plan) }
        disk.reached.await() // hiding the first file, under the lock
        val stoppedFirst = run.isCompleted
        flushed.complete(Unit) // a run still going installs next, as soon as the removal lets go of the lock
        disk.proceed.complete(Unit)
        val result = removal.await()
        run.join()

        // It was taken off the list only once the removal had let go of the lock: by then its install held the lock
        // and had written, so the game was back in the library right after the owner removed it.
        assertTrue(result.toString(), result is RemovalResult.Removed)
        assertTrue("its run was stopped before the removal touched a file", stoppedFirst)
        assertFalse(there("psx/Game (USA)/Game (USA) (Disc 1).chd"))
        assertFalse("disc 2 didn't install after the removal", there("psx/Game (USA)/Game (USA) (Disc 2).chd"))
        assertEquals(emptyList<String>(), kit.recorded(disc2))
        assertEquals("the confirmation says it is cancelled", listOf(disc2.fileName), plan.cancels.map { it.fileName })
        assertEquals(listOf(DownloadKey.of(disc2)), kit.queue.discarded)
    }

    @Test
    fun `an install stopped while it extracts still records what it wrote, so a Retry and a Remove treat it as its own`() = runBlocking {
        kit.consoles(PSX)
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")
        val disc2 = kit.catalog(PSX, "Game (USA) (Disc 2).zip")
        kit.install(disc1, kit.download(disc1.fileName))
        val source = kit.zip(disc2.fileName, "Game (USA) (Disc 2).chd" to 64)
        val job = launch(Dispatchers.Default) { kit.installer.install(disc2, source) }
        archives.extracting.await()
        job.cancel() // the companion's Cancel, Downloads' Stop
        archives.release.complete(Unit)
        job.join()

        val own = listOf("psx/Game (USA).m3u", "psx/Game (USA)/Game (USA) (Disc 2).chd")
        assertEquals(own, kit.recorded(disc2))
        kit.install(disc2, source) // Retry
        assertEquals("not someone else's", own, kit.recorded(disc2))
        val plan = kit.plan(kit.titleOf(disc2))
        assertTrue(plan.delete.map { kit.rel(it.path) }.toString(), plan.delete.any { kit.rel(it.path) == own[1] })
    }

    @Test
    fun `a removal stopped while it hides the files still finishes`() = runBlocking {
        val game = binCue()
        val plan = kit.plan(kit.titleOf(game))
        disk.moves = 0
        disk.blockMoveAt = 2
        val job = launch(Dispatchers.Default) { kit.remover.remove(plan) }
        disk.reached.await()
        job.cancel() // the Details page closed
        disk.proceed.complete(Unit)
        job.join()

        assertNull("the journal is closed", state(game))
        trackFiles.forEach { assertFalse("$it is gone", there(it)) }
        assertFalse(there(hiddenTrack2))
        assertEquals("and gone from the library", emptyList<String>(), kit.entries(PSX))
    }

    @Test
    fun `a removal stopped while it undoes a failed hide still puts the install back, and the next start keeps it`() = runBlocking {
        val game = binCue()
        val plan = kit.plan(kit.titleOf(game))
        disk.moves = 0
        disk.blockMoveAt = 2
        disk.failBlockedMove = true
        val job = launch(Dispatchers.Default) { kit.remover.remove(plan) }
        disk.reached.await()
        job.cancel()
        disk.proceed.complete(Unit)
        job.join()

        trackFiles.forEach { assertTrue("$it put back", there(it)) }
        assertEquals(InstallEntity.INSTALLED, state(game))
        kit.remover.recover()
        trackFiles.forEach { assertTrue("$it still there after the next start", there(it)) }
        assertEquals(InstallEntity.INSTALLED, state(game))
    }

    @Test
    fun `after a removal that couldn't delete everything, a copy put back by hand survives the next start`() {
        val game = binCue()
        partial(game)
        val copies = trackFiles.map { kit.file(it, 300) } // the owner copies the game back (MTP, a file manager)

        runBlocking { kit.remover.recover() }

        copies.forEach { assertTrue("${it.name} stays", it.exists()) }
        assertFalse("the hidden leftover goes", there(hiddenTrack2))
        assertNull("the journal is closed", state(game))
    }

    @Test
    fun `getting the game again after a removal that couldn't delete everything deletes the hidden leftover`() {
        val game = binCue()
        partial(game)

        kit.install(game, binCueZip())

        assertEquals(InstallEntity.INSTALLED, state(game))
        assertFalse(there(hiddenTrack2))
        trackFiles.forEach { assertTrue(there(it)) }
        runBlocking { kit.remover.recover() }
        trackFiles.forEach { assertTrue(there(it)) }
    }

    @Test
    fun `without all files access the next start leaves the journal for one that has it`() {
        val game = binCue()
        partial(game)
        val journal = state(game)

        setAccess(false)
        disk.blind = true
        runBlocking { kit.remover.recover() }
        disk.blind = false

        assertEquals("the journal stays", journal, state(game))
        assertTrue(there(hiddenTrack2))

        setAccess(true)
        runBlocking { kit.remover.recover() }
        assertNull(state(game))
        assertFalse(there(hiddenTrack2))
    }

    @Test
    fun `a disc's removal killed after its journal still has its playlist rewritten at the next start`() {
        kit.consoles(PSX)
        val discs = (1..3).map { n -> kit.catalog(PSX, "Game (USA) (Disc $n).chd").also { kit.install(it, kit.download(it.fileName)) } }
        val m3u = File(kit.roms, "psx/Game (USA).m3u")
        assertEquals(3, m3u.readLines().count { it.isNotBlank() })

        // Downloads' "delete file" on disc 3, and the app is killed once the files are hidden.
        disk.onDelete = { if (it.name.endsWith(".rs-removing")) throw IllegalStateException("killed") }
        assertTrue(runCatching { kit.remove(kit.plan(RemovalScope.Install(PSX, discs[2].fileName))) }.isFailure)
        disk.onDelete = {}
        runBlocking { kit.remover.recover() }

        assertFalse(there("psx/Game (USA)/Game (USA) (Disc 3).chd"))
        assertFalse(there("psx/Game (USA)/.Game (USA) (Disc 3).chd.rs-removing"))
        assertEquals(
            listOf("Game (USA)/Game (USA) (Disc 1).chd", "Game (USA)/Game (USA) (Disc 2).chd"),
            m3u.readLines().filter { it.isNotBlank() },
        )
    }

    @Test
    fun `a removal of a game put in by hand, killed after its journal, takes its emptied folder at the next start`() {
        kit.consoles(PSX)
        val game = kit.catalog(PSX, "Game (USA).zip")
        trackFiles.forEach { kit.file(it) }
        kit.scan(PSX)

        disk.onDelete = { if (it.name.endsWith(".rs-removing")) throw IllegalStateException("killed") }
        assertTrue(runCatching { kit.remove(kit.titleOf(game)) }.isFailure)
        disk.onDelete = {}
        runBlocking { kit.remover.recover() }

        assertFalse(there("psx/Game (USA)"))
        assertTrue("the platform folder stays", there("psx"))
    }

    private companion object {
        const val PSX = "sony_playstation"
    }
}
