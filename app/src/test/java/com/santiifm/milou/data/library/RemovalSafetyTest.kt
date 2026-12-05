package com.santiifm.milou.data.library

import android.Manifest
import android.app.AppOpsManager
import android.os.Process
import com.santiifm.milou.core.install.Blocked
import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.data.local.entity.QueueEntity
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.data.service.DownloadKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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

/**
 * What a removal never does, and how it fails and recovers (research `removal`, section 8, tests 15-20): guards against
 * tampered records, a rename failure undone, a delete failure and a crash finished by [LibraryRemover.recover], the
 * library entries gone before any rescan, the title's downloads cancelled, and a plan made again under the lock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovalSafetyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** The disk, with renames and deletes that fail when told to, and a look at each delete. */
    private class FlakyDisk : CaseFoldingFileOps() {
        var failMoveAt = -1
        var moves = 0
        var failDelete: (File) -> Boolean = { false }
        var onDelete: (File) -> Unit = {}

        override fun move(from: File, to: File) {
            if (moves++ == failMoveAt) throw IOException("Read-only file system")
            super.move(from, to)
        }

        override fun delete(file: File): Boolean {
            onDelete(file)
            if (failDelete(file)) throw IOException("Device or resource busy")
            return super.delete(file)
        }
    }

    /** Archives whose extraction waits for [release]: an install that holds the library lock meanwhile. */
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

    private val disk = FlakyDisk()
    private val archives = SlowArchives()
    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root, disk, archives) }

    @After
    fun tearDown() = kit.close()

    private fun there(path: String) = File(kit.roms, path).exists()

    private fun binCue(): DownloadableFileEntity {
        kit.consoles(PSX)
        val game = kit.catalog(PSX, "Game (USA).zip")
        kit.install(
            game,
            kit.zip("Game (USA).zip", "Game (USA).cue" to 100, "Game (USA) (Track 1).bin" to 2_000, "Game (USA) (Track 2).bin" to 500),
        )
        return game
    }

    private val trackFiles = listOf("psx/Game (USA)/Game (USA) (Track 1).bin", "psx/Game (USA)/Game (USA) (Track 2).bin", "psx/Game (USA)/Game (USA).cue")

    private fun state(file: DownloadableFileEntity) = runBlocking { kit.db.libraryDao().install(file.consoleId, file.fileName)?.state }

    @Test
    fun `15 a tampered row outside the library, a folder or in BIOS under any case is kept, never deleted`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))
        val photo = File(tmp.root, "storage/DCIM/x.jpg").apply { parentFile!!.mkdirs(); writeText("photo") }
        val bios = kit.file("BIOS/x.bin")
        val folder = File(kit.roms, "gba")
        // Under the root but in no platform folder: the root may be the storage's own (setRoot takes any path).
        val download = kit.file("Download/x.bin")
        val media = kit.file("Android/media/x.bin")
        val dotted = kit.file(".thumbnails/x.bin")
        runBlocking {
            kit.db.libraryDao().putInstallFiles(
                listOf(photo, bios, folder, download, media, dotted)
                    .map { InstallFileEntity(GBA, game.fileName, it.path, InstallFileEntity.keyOf(it.path), 0, "ROM") }
            )
        }

        val plan = kit.plan(kit.titleOf(game))
        assertEquals(KeepReason.OUTSIDE_LIBRARY, plan.keep.single { it.path == photo.path }.why)
        assertEquals(KeepReason.BIOS, plan.keep.single { it.path == bios.path }.why)
        assertEquals(KeepReason.OUTSIDE_LIBRARY, plan.keep.single { it.path == folder.path }.why)
        for (f in listOf(download, media, dotted)) assertEquals(f.path, KeepReason.OUTSIDE_LIBRARY, plan.keep.single { it.path == f.path }.why)
        assertTrue(kit.remove(plan) is RemovalResult.Removed)

        assertTrue(photo.exists())
        assertTrue(bios.exists())
        assertTrue(folder.isDirectory)
        for (f in listOf(download, media, dotted)) assertTrue(f.path, f.exists())
        assertFalse(there("gba/Game (USA).zip"))
    }

    @Test
    fun `16 a rename that fails puts every file back and the install stays installed`() {
        val game = binCue()
        val before = kit.recorded(game)
        disk.failMoveAt = 1

        val result = kit.remove(kit.titleOf(game))

        assertTrue(result.toString(), result is RemovalResult.Failed)
        trackFiles.forEach { assertTrue("$it is back", there(it)) }
        assertEquals(emptyList<String>(), File(kit.roms, "psx/Game (USA)").list()!!.filter { it.startsWith(".") })
        assertEquals(InstallEntity.INSTALLED, state(game))
        assertEquals(before, kit.recorded(game))
        assertEquals(1, kit.entries(PSX).count { it == "psx/Game (USA)" })
    }

    @Test
    fun `17 a delete that fails leaves the file hidden and journaled, and the next start deletes it`() {
        val game = binCue()
        disk.failDelete = { it.name.endsWith(".rs-removing") && it.name.contains("Track 2") }

        val result = kit.remove(kit.titleOf(game))

        assertTrue(result.toString(), result is RemovalResult.Partial)
        assertEquals("journaled, and every file hidden", InstallEntity.HIDDEN, state(game))
        assertEquals(listOf("psx/Game (USA)/Game (USA) (Track 2).bin"), kit.recorded(game))
        assertTrue("hidden meanwhile", there("psx/Game (USA)/.Game (USA) (Track 2).bin.rs-removing"))
        assertEquals("gone from the library", emptyList<String>(), kit.entries(PSX))

        disk.failDelete = { false }
        runBlocking { kit.remover.recover() }

        assertFalse(there("psx/Game (USA)"))
        assertNull(state(game))
    }

    @Test
    fun `18 recovery finishes a removal a crash stopped, hidden files or not`() {
        kit.consoles(GBA)
        val hidden = kit.catalog(GBA, "Hidden (USA).zip")
        val plain = kit.catalog(GBA, "Plain (USA).zip")
        val kept = kit.catalog(GBA, "Kept (USA).zip")
        for (f in listOf(hidden, plain, kept)) kit.install(f, kit.zip(f.fileName, "${f.fileName}.gba" to 16))
        runBlocking {
            val dao = kit.db.libraryDao()
            for (f in listOf(hidden, plain)) dao.putInstall(dao.install(GBA, f.fileName)!!.copy(state = InstallEntity.REMOVING))
        }
        File(kit.roms, "gba/Hidden (USA).zip").renameTo(File(kit.roms, "gba/.Hidden (USA).zip.rs-removing"))

        runBlocking { kit.remover.recover() }

        assertFalse(there("gba/.Hidden (USA).zip.rs-removing"))
        assertFalse(there("gba/Plain (USA).zip"))
        assertNull(state(hidden))
        assertNull(state(plain))
        assertTrue("an installed game stays", there("gba/Kept (USA).zip"))
        assertEquals(InstallEntity.INSTALLED, state(kept))
    }

    @Test
    fun `19 the library entries go, and the screens hear of it, before any rescan`() {
        val game = binCue()
        val changesBefore = kit.scanner.changes.value
        var seen: Pair<List<String>, Long>? = null
        disk.onDelete = { if (seen == null) seen = kit.entries(PSX) to kit.scanner.changes.value }

        kit.remove(kit.titleOf(game))

        val (entries, changes) = seen!!
        assertEquals("at the first delete", emptyList<String>(), entries)
        assertTrue(changes > changesBefore)
    }

    @Test
    fun `20 a queued disc of the game is cancelled, its queue row goes, and finished entries leave the list`() {
        kit.consoles(PSX)
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")
        val disc2 = kit.catalog(PSX, "Game (USA) (Disc 2).chd")
        kit.install(disc1, kit.download("Game (USA) (Disc 1).chd"))
        kit.queue.listed += item(disc1, DownloadStatus.COMPLETED)
        kit.queue.listed += item(disc2, DownloadStatus.QUEUED)
        runBlocking { kit.db.libraryDao().putQueue(QueueEntity(PSX, disc2.fileName, 1, "QUEUED")) }

        val plan = kit.plan(kit.titleOf(disc1))
        assertEquals(listOf(disc2.fileName), plan.cancels.map { it.fileName })
        assertTrue(kit.remove(plan) is RemovalResult.Removed)

        assertEquals(listOf(DownloadKey.of(disc2), DownloadKey.of(disc1)), kit.queue.discarded)
        assertEquals(emptyList<String>(), runBlocking { kit.db.libraryDao().allQueue().map { it.fileName } })
    }

    @Test
    fun `20 a removal waiting for an install plans again, and asks again when the install added files`() = runBlocking {
        kit.consoles(PSX)
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).zip")
        val disc2 = kit.catalog(PSX, "Game (USA) (Disc 2).zip")
        kit.install(disc1, kit.zip(disc1.fileName, "Game (USA) (Disc 1).chd" to 64))
        val plan = kit.plan(kit.titleOf(disc1))
        assertEquals(1, plan.present.size)

        val install = async(Dispatchers.Default) { kit.installer.install(disc2, kit.zip(disc2.fileName, "Game (USA) (Disc 2).chd" to 64)) }
        archives.extracting.await()
        val removal = async(Dispatchers.Default) { kit.remover.remove(plan) }
        delay(200)
        assertTrue("nothing removed while the install holds the lock", there("psx/Game (USA)/Game (USA) (Disc 1).chd"))
        archives.release.complete(Unit)
        install.await()

        val result = removal.await()
        assertTrue(result.toString(), result is RemovalResult.Changed)
        assertEquals("the new plan has both discs and the playlist", 3, (result as RemovalResult.Changed).plan.present.size)
        assertTrue("and nothing went", there("psx/Game (USA)/Game (USA) (Disc 1).chd"))
    }

    @Test
    fun `while a download of the game installs, it can't be removed`() {
        val game = binCue()
        kit.queue.listed += item(game, DownloadStatus.UNZIPPING)

        val plan = kit.plan(kit.titleOf(game))

        assertEquals(Blocked.INSTALLING, plan.blocked)
        assertTrue(kit.remove(plan) is RemovalResult.Failed)
        trackFiles.forEach { assertTrue(there(it)) }
    }

    @Test
    fun `without all files access nothing is removed`() {
        val game = binCue()
        shadowOf(kit.app).denyPermissions(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
        shadowOf(kit.app.getSystemService(AppOpsManager::class.java)).setMode(
            "android:manage_external_storage", Process.myUid(), kit.app.packageName, AppOpsManager.MODE_ERRORED,
        )
        assertFalse(kit.locator.hasAllFilesAccess())

        val plan = kit.plan(kit.titleOf(game))

        assertEquals(Blocked.NO_ACCESS, plan.blocked)
        assertEquals(RemovalResult.Failed(LibraryRemover.NO_ACCESS), kit.remove(plan))
        trackFiles.forEach { assertTrue(there(it)) }
    }

    @Test
    fun `a blank title takes nothing, not every file without one`() {
        kit.consoles(GBA)
        runBlocking {
            kit.db.downloadableFileDao().insertFiles(
                listOf(DownloadableFileEntity(name = "", fileName = "Game (USA).zip", consoleId = GBA, downloadUrl = "http://127.0.0.1:9/g", fileSize = 16))
            )
        }
        val untitled = runBlocking { kit.db.browseDao().queuedFile(GBA, "Game (USA).zip", "GAME")!! }
        kit.install(untitled, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))

        val plan = kit.plan(com.santiifm.milou.core.install.RemovalScope.Title(GBA, ""))

        assertEquals(emptyList<String>(), plan.versions)
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `Downloads' delete file of a game with no install falls back to the download folder only with library mode off`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        val copied = File(kit.roms, "gba/Game (USA).zip").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(16)) }

        assertTrue("library mode: handled, nothing deleted by its name", runBlocking { kit.remover.removeInstall(game) })
        assertTrue(copied.exists())

        kit.settings.libraryMode.value = false
        assertFalse("library mode off: the download folder's file is the caller's", runBlocking { kit.remover.removeInstall(game) })
    }

    @Test
    fun `with the library root at the storage's own, a rom pack in Download still goes`() {
        kit.consoles(PACKS)
        val folder = kit.locator.fallbackDir(PACKS)
        kit.settings.libraryRoot.value = folder.parentFile!!.parentFile!!.parentFile!!.absolutePath // Download/Milou/<console>
        val pack = kit.catalog(PACKS, "Pack A.zip")
        kit.install(pack, kit.zip("Pack A.zip", "a.gba" to 8))
        assertTrue(File(folder, "Pack A.zip").exists())

        assertTrue(kit.remove(com.santiifm.milou.core.install.RemovalScope.Install(PACKS, pack.fileName)) is RemovalResult.Removed)

        assertFalse(File(folder, "Pack A.zip").exists())
    }

    @Test
    fun `a save that came in the game's archive stays when the game goes`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32, "Game (USA).sav" to 8))
        val save = File(kit.roms, "gba/Game (USA)/Game (USA).sav")
        save.writeBytes(ByteArray(128) { 9 }) // the owner's progress

        val plan = kit.plan(kit.titleOf(game))

        assertEquals(listOf("gba/Game (USA)/Game (USA).gba"), kit.rels(plan.delete.map { it.path }))
        assertEquals(KeepReason.SAVE_OR_STATE, plan.keep.single { it.path == save.path }.why)
        assertTrue(kit.remove(plan) is RemovalResult.Removed)
        assertEquals(128L, save.length())
        assertFalse(there("gba/Game (USA)/Game (USA).gba"))
    }

    @Test
    fun `an install never writes over a save the owner has, though its archive has one of that name`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        val save = kit.file("gba/Game (USA)/Game (USA).sav", 128)

        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32, "Game (USA).sav" to 8))

        assertEquals(128L, save.length())
        assertTrue(save.readBytes().all { it == 7.toByte() })
        assertTrue(there("gba/Game (USA)/Game (USA).gba"))
    }

    @Test
    fun `a console in a folder without an extension list - only the catalog's kind of file goes, never its saves`() {
        kit.consoles(LYNX)
        runBlocking { kit.settings.setPlatformOverride(LYNX, "lynx") }
        kit.locator.forget()
        val game = kit.catalog(LYNX, "Game (USA).lnx")
        kit.file("lynx/Game (USA).lnx", 64)
        kit.file("lynx/Game (USA).eep", 8) // Handy's EEPROM save
        kit.file("lynx/Game (USA).xyz", 8) // some emulator's file of a kind nobody listed
        kit.scan(LYNX)

        val plan = kit.plan(kit.titleOf(game))

        assertEquals(listOf("lynx/Game (USA).lnx"), kit.rels(plan.delete.map { it.path }))
        assertEquals(KeepReason.SAVE_OR_STATE, plan.keep.single { it.path.endsWith(".eep") }.why)
        assertEquals(KeepReason.NOT_A_ROM, plan.keep.single { it.path.endsWith(".xyz") }.why)
        assertTrue(kit.remove(plan) is RemovalResult.Removed)
        assertTrue(there("lynx/Game (USA).eep"))
        assertTrue(there("lynx/Game (USA).xyz"))
        assertFalse(there("lynx/Game (USA).lnx"))
    }

    @Test
    fun `a disc that was in the game's folder before its install stays, whatever the path separator`() {
        kit.consoles(PSX)
        val owners = kit.file("psx/Game (USA)/Game (USA) (Disc 1).chd", 64)
        kit.scan(PSX) // the folder and the disc are library entries
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")
        kit.install(disc1, kit.download(disc1.fileName, 64))
        assertEquals(listOf("psx/Game (USA)/Game (USA) (Disc 1).chd (preexisting)"), kit.recorded(disc1))

        val plan = kit.plan(kit.titleOf(disc1))

        assertEquals(emptyList<String>(), kit.rels(plan.delete.map { it.path }))
        assertEquals(KeepReason.PREEXISTING, plan.keep.single { it.path == owners.path }.why)
        kit.remove(plan)
        assertTrue(owners.exists())
    }

    private fun item(file: DownloadableFileEntity, status: DownloadStatus) = DownloadItemModel(
        file.name, file.fileName, downloadSpeed = 0f, progress = 0f, fileSize = file.fileSize, status = status,
        consoleId = file.consoleId, source = file.contentType,
    )

    private companion object {
        const val GBA = "nintendo_gameboy_advance"
        const val PSX = "sony_playstation"
        const val LYNX = "atari_lynx"
        const val PACKS = "x_proper_romsets"
    }
}
