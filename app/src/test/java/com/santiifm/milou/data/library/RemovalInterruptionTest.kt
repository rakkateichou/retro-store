package com.santiifm.milou.data.library

import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * Removals and installs that something stops or changes halfway: a download that moves on to its install while the
 * owner confirms, a Cancel or a closed page in the middle of the files.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovalInterruptionTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** The disk, with a rename that waits (and may fail) when told to. */
    private class StoppableDisk : CaseFoldingFileOps() {
        var blockMoveAt = -1
        var failBlockedMove = false
        var moves = 0
        val reached = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()

        override fun move(from: File, to: File) {
            if (moves++ == blockMoveAt) {
                reached.complete(Unit)
                runBlocking { proceed.await() }
                if (failBlockedMove) throw IOException("Read-only file system")
            }
            super.move(from, to)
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

    private companion object {
        const val PSX = "sony_playstation"
    }
}
