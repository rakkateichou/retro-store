package com.santiifm.milou.data.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
import java.io.File

/**
 * What an install records as its own ([LibraryInstaller], `install_files`), on a case-insensitive disk like the
 * Thor's ([CaseFoldingFileOps]): a file that was there before is someone else's, never the install's to remove.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InstallOwnershipTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root) }

    @After
    fun tearDown() = kit.close()

    @Test
    fun `the owner's SCPH1001_BIN is recorded as preexisting and not overwritten`() {
        kit.consoles(PSX)
        val owners = kit.file("bios/SCPH1001.BIN", size = 524_288)
        val bios = kit.catalog(PSX, "[BIOS] PlayStation (USA) (v3.0).zip", size = 400_000)

        val outcome = kit.install(bios, kit.zip("[BIOS] PlayStation (USA) (v3.0).zip", "scph1001.bin" to 524_288))

        assertTrue(outcome.toString(), outcome is InstallOutcome.Installed)
        assertArrayEquals("the owner's dump, as it was", ByteArray(524_288) { 7 }, owners.readBytes())
        assertEquals("one file, under the owner's name", listOf("SCPH1001.BIN"), File(kit.roms, "bios").list()!!.toList())
        assertEquals(listOf("bios/scph1001.bin (preexisting)"), kit.recorded(bios))
    }

    @Test
    fun `a file the install writes where nothing was is its own, with its size and kind`() = runBlocking {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Snakes (World) (Aftermarket).zip", size = 9_700)

        kit.install(game, kit.zip("Snakes (World) (Aftermarket).zip", "Snakes.gba" to 9_000))

        val row = kit.db.libraryDao().installFiles(GBA, game.fileName).single()
        assertEquals(File(kit.roms, "gba/Snakes (World) (Aftermarket).zip").absolutePath, row.path)
        assertEquals(row.path.lowercase(), row.pathKey)
        assertEquals(File(row.path).length(), row.size)
        assertEquals("ROM", row.kind)
        assertFalse(row.preexisting)
        val install = kit.db.libraryDao().install(GBA, game.fileName)!!
        assertEquals(kit.roms.absolutePath, install.root)
        assertNull("written straight into gba/", install.folder)
    }

    @Test
    fun `a file of another case that no install claims is the owner's, even when it is written over`() {
        kit.consoles(NDS)
        kit.file("nds/game (usa).nds", size = 100)
        val game = kit.catalog(NDS, "Game (USA).nds", size = 200)

        kit.install(game, kit.download("Game (USA).nds", size = 200))

        assertEquals(listOf("nds/Game (USA).nds (preexisting)"), kit.recorded(game))
    }

    @Test
    fun `a file another install put there is that install's, whatever this one finds`() {
        // Two consoles filed under one folder: the second install finds the first one's file.
        kit.consoles(GBA, MY_GBA)
        runBlocking { kit.settings.setPlatformOverride(MY_GBA, "gba") }
        val first = kit.catalog(GBA, "Game (USA).zip")
        val second = kit.catalog(MY_GBA, "Game (USA).zip")

        kit.install(first, kit.zip("Game (USA).zip", "Game (USA).gba" to 16))
        kit.install(second, kit.zip("Game (USA).zip", "Game (USA).gba" to 16))
        assertEquals(listOf("gba/Game (USA).zip"), kit.recorded(second))

        // And over the owner's file, both installs say it was there before.
        kit.file("gba/Other (USA).zip")
        val third = kit.catalog(GBA, "Other (USA).zip")
        val fourth = kit.catalog(MY_GBA, "Other (USA).zip")
        kit.install(third, kit.zip("Other (USA).zip", "Other (USA).gba" to 16))
        kit.install(fourth, kit.zip("Other (USA).zip", "Other (USA).gba" to 16))
        assertEquals(listOf("gba/Other (USA).zip (preexisting)"), kit.recorded(fourth))
    }

    @Test
    fun `an install waits while the library lock is held`() = runBlocking {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        val source = kit.zip("Game (USA).zip", "Game (USA).gba" to 16)
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) { kit.lock.withLock { held.complete(Unit); release.await() } }
        held.await()

        val install = async(Dispatchers.Default) { kit.installer.install(game, source) }
        delay(300)
        assertFalse("nothing written while a removal holds the lock", File(kit.roms, "gba/Game (USA).zip").exists())

        release.complete(Unit)
        holder.join()
        assertTrue(install.await() is InstallOutcome.Installed)
        assertTrue(File(kit.roms, "gba/Game (USA).zip").exists())
    }

    @Test
    fun `a Stop while an install waits for the library lock ends it at once, with nothing written`() = runBlocking {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        val source = kit.zip("Game (USA).zip", "Game (USA).gba" to 16)
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) { kit.lock.withLock { held.complete(Unit); release.await() } }
        held.await()

        val install = launch(Dispatchers.Default) { kit.installer.install(game, source) }
        delay(300)
        install.cancel() // Downloads' Stop, of a download whose install waits behind another install
        // A wait the Stop didn't end held the download's slot until the lock was free. A removal cancels a download that
        // waits for its lock only if the download got there just after the removal's check under the lock (one that
        // shows Copying or Unzipping blocks the removal); that one held the removal, and the lock, for up to 30 s.
        val ended = withTimeoutOrNull(5_000) { install.join() } != null
        release.complete(Unit)
        holder.join()
        install.join()

        assertTrue("the Stop ended the wait while the lock was still held", ended)
        assertFalse(File(kit.roms, "gba/Game (USA).zip").exists())
        assertEquals(emptyList<String>(), kit.recorded(game))
    }

    @Test
    fun `the first disc's install leaves the owner's own playlist alone`() {
        kit.consoles(PSX)
        val playlist = kit.file("psx/Game (USA).m3u")
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")

        kit.install(disc1, kit.download("Game (USA) (Disc 1).chd"))

        assertTrue("one disc: no playlist of its own, and the owner's stays", playlist.exists())
        assertEquals(listOf("psx/Game (USA)/Game (USA) (Disc 1).chd"), kit.recorded(disc1))
    }

    @Test
    fun `the game folder is recorded by the install that made it`() = runBlocking {
        kit.consoles(PSX)
        val disc1 = kit.catalog(PSX, "Game (USA) (Disc 1).chd")
        val disc2 = kit.catalog(PSX, "Game (USA) (Disc 2).chd")

        kit.install(disc1, kit.download("Game (USA) (Disc 1).chd"))
        kit.install(disc2, kit.download("Game (USA) (Disc 2).chd"))

        val dao = kit.db.libraryDao()
        assertEquals(File(kit.roms, "psx/Game (USA)").absolutePath, dao.install(PSX, disc1.fileName)!!.folder)
        assertNull("the folder was there for disc 2", dao.install(PSX, disc2.fileName)!!.folder)
        assertEquals(
            "disc 2's install wrote the playlist",
            listOf("psx/Game (USA).m3u", "psx/Game (USA)/Game (USA) (Disc 2).chd"),
            kit.recorded(disc2),
        )
        assertEquals("PLAYLIST", dao.installFiles(PSX, disc2.fileName).single { it.path.endsWith(".m3u") }.kind)
    }

    private companion object {
        const val PSX = "sony_playstation"
        const val GBA = "nintendo_gameboy_advance"
        const val NDS = "nintendo_nintendo_ds"
        const val MY_GBA = "me_my_gba"
    }
}
