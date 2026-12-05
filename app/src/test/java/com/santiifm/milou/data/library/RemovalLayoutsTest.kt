package com.santiifm.milou.data.library

import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.local.entity.InstallFileEntity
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

/**
 * Removing a game from the library ([LibraryRemover]), for every way an install lays it out and for games put in by
 * hand (research `removal`, section 8, tests 1-14), on a case-insensitive disk like the Thor's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemovalLayoutsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root) }

    @After
    fun tearDown() = kit.close()

    private fun there(path: String) = File(kit.roms, path).exists()

    private fun assertRemoved(result: RemovalResult) = assertTrue(result.toString(), result is RemovalResult.Removed)

    private fun assertThere(vararg paths: String) = paths.forEach { assertTrue("$it stays", there(it)) }

    private fun assertGone(vararg paths: String) = paths.forEach { assertFalse("$it goes", there(it)) }

    private fun noRecord(file: com.santiifm.milou.data.local.entity.DownloadableFileEntity) = runBlocking {
        assertNull("no install left", kit.db.libraryDao().install(file.consoleId, file.fileName))
        assertEquals(emptyList<String>(), kit.recorded(file))
    }

    @Test
    fun `1 a kept zip goes, and the saves next to it stay and are listed`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))
        val saves = listOf("gba/Game (USA).sav", "gba/Game (USA).srm", "gba/Game (USA).ss1").onEach { kit.file(it) }
        listOf("gba/Other (USA).zip", "gba/systeminfo.txt").forEach { kit.file(it) }

        val plan = kit.plan(kit.titleOf(game))
        assertEquals(listOf("gba/Game (USA).zip"), kit.rels(plan.present.map { it.path }))
        assertEquals(saves, kit.rels(plan.keep.filter { it.why == KeepReason.SAVE_OR_STATE }.map { it.path }))
        assertRemoved(kit.remove(plan))

        assertGone("gba/Game (USA).zip")
        assertThere(*saves.toTypedArray(), "gba/Other (USA).zip", "gba/systeminfo.txt")
        noRecord(game)
    }

    @Test
    fun `2 an extracted file goes, and the emulators' folders stay`() {
        kit.consoles(PSP, N3DS)
        val game = kit.catalog(PSP, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "GAME.ISO" to 64))
        val emulators = arrayOf(
            "psp/PSP/SAVEDATA/ULUS10000/DATA.BIN", "psp/PSP/PPSSPP_STATE/ULUS10000_1.00_0.ppst",
            "n3ds/states/Game.cst", "n3ds/sdmc/Nintendo 3DS/x.bin",
        ).onEach { kit.file(it) }

        assertRemoved(kit.remove(kit.titleOf(game)))

        assertGone("psp/Game (USA).iso")
        assertThere(*emulators)
        noRecord(game)
    }

    @Test
    fun `3 an extracted folder goes with its files, and stays with the owner's file in it, listed`() {
        kit.consoles(PSP)
        val game = kit.catalog(PSP, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "GAME.ISO" to 64, "GAME.PRX" to 8))
        assertEquals(listOf("psp/Game (USA)/GAME.ISO", "psp/Game (USA)/GAME.PRX"), kit.recorded(game))
        val other = kit.catalog(PSP, "Other (USA).zip")
        kit.install(other, kit.zip("Other (USA).zip", "OTHER.ISO" to 64, "OTHER.PRX" to 8))
        val mine = kit.file("psp/Other (USA)/notes.txt")

        assertRemoved(kit.remove(kit.titleOf(game)))
        assertGone("psp/Game (USA)")

        val plan = kit.plan(kit.titleOf(other))
        assertEquals(listOf("psp/Other (USA)/notes.txt"), kit.rels(plan.keep.filter { it.why == KeepReason.NOT_A_ROM }.map { it.path }))
        assertRemoved(kit.remove(plan))
        assertGone("psp/Other (USA)/OTHER.ISO", "psp/Other (USA)/OTHER.PRX")
        assertTrue("the owner's file, and its folder", mine.exists())
    }

    @Test
    fun `4 a bin and cue game goes with its folder, and the platform folder stays`() {
        kit.consoles(PSX)
        val game = kit.catalog(PSX, "Game (USA).zip")
        kit.install(
            game,
            kit.zip("Game (USA).zip", "Game (USA).cue" to 100, "Game (USA) (Track 1).bin" to 2_000, "Game (USA) (Track 2).bin" to 500),
        )
        kit.file("psx/systeminfo.txt")

        assertRemoved(kit.remove(kit.titleOf(game)))

        assertGone("psx/Game (USA)")
        assertThere("psx/systeminfo.txt")
        noRecord(game)
    }

    private fun installDiscs(vararg discs: Int) = discs.map { n ->
        val name = "Game (USA) (Disc $n)"
        kit.catalog(PSX, "$name.chd").also { kit.install(it, kit.download("$name.chd", size = 100 + n)) }
    }

    @Test
    fun `5 a whole multi-disc game goes, every disc, its folder and its playlist`() {
        kit.consoles(PSX)
        val discs = installDiscs(1, 2, 3)
        assertTrue(there("psx/Game (USA).m3u"))

        val plan = kit.plan(kit.titleOf(discs[0]))
        assertEquals(3, plan.versions.size)
        assertRemoved(kit.remove(plan))

        assertGone("psx/Game (USA)", "psx/Game (USA).m3u")
        discs.forEach { noRecord(it) }
        assertEquals(emptyList<String>(), kit.entries(PSX))
    }

    private fun playlist() = File(kit.roms, "psx/Game (USA).m3u").readLines()

    @Test
    fun `6 one disc goes, and the playlist lists the discs left, until fewer than two are`() {
        kit.consoles(PSX)
        val (_, disc2, disc3) = installDiscs(1, 2, 3)

        assertTrue(runBlocking { kit.remover.removeInstall(disc2) })
        assertGone("psx/Game (USA)/Game (USA) (Disc 2).chd")
        assertEquals(listOf("Game (USA)/Game (USA) (Disc 1).chd", "Game (USA)/Game (USA) (Disc 3).chd"), playlist())

        assertTrue(runBlocking { kit.remover.removeInstall(disc3) })
        assertGone("psx/Game (USA).m3u", "psx/Game (USA)/Game (USA) (Disc 3).chd")
        assertThere("psx/Game (USA)/Game (USA) (Disc 1).chd")
    }

    @Test
    fun `6 a rewritten playlist stays an install's, so the last disc's removal still deletes it`() {
        kit.consoles(PSX)
        val (disc1, disc2) = installDiscs(1, 2)
        kit.file("psx/Game (USA)/Game (USA) (Disc 3).chd") // put in by hand

        runBlocking { kit.remover.removeInstall(disc2) }
        assertEquals(listOf("Game (USA)/Game (USA) (Disc 1).chd", "Game (USA)/Game (USA) (Disc 3).chd"), playlist())
        assertEquals(listOf("psx/Game (USA).m3u", "psx/Game (USA)/Game (USA) (Disc 1).chd"), kit.recorded(disc1))

        runBlocking { kit.remover.removeInstall(disc1) }
        assertGone("psx/Game (USA).m3u")
        assertThere("psx/Game (USA)/Game (USA) (Disc 3).chd")
    }

    @Test
    fun `7 other games' playlists, and the owner's own, stay`() {
        kit.consoles(PSX)
        kit.file("psx/Game (USA).m3u")
        val (_, disc2) = installDiscs(1, 2)
        assertEquals(
            "the owner's playlist was there: someone else's",
            listOf("psx/Game (USA).m3u (preexisting)", "psx/Game (USA)/Game (USA) (Disc 2).chd"),
            kit.recorded(disc2),
        )
        kit.file("psx/Game B.m3u")
        kit.file("psx/Game (USA) (Rev 1).m3u")

        assertRemoved(kit.remove(kit.titleOf(disc2)))

        assertGone("psx/Game (USA)")
        assertThere("psx/Game B.m3u", "psx/Game (USA) (Rev 1).m3u", "psx/Game (USA).m3u")
    }

    @Test
    fun `7 a disc's removal leaves a playlist no install wrote`() {
        kit.consoles(PSX)
        val owners = kit.file("psx/Game (USA).m3u")
        val (disc1) = installDiscs(1)
        assertEquals(listOf("psx/Game (USA)/Game (USA) (Disc 1).chd"), kit.recorded(disc1))

        assertTrue(runBlocking { kit.remover.removeInstall(disc1) })

        assertGone("psx/Game (USA)")
        assertTrue(owners.exists())
    }

    @Test
    fun `8 flat discs go, and a game with a similar name stays`() {
        kit.consoles(PSX)
        runBlocking { kit.settings.setDiscLayout("FLAT") }
        val (disc1) = installDiscs(1, 2)
        kit.file("psx/Game 2 (USA) (Disc 1).chd")
        assertTrue(there("psx/Game (USA) (Disc 2).chd"))

        assertRemoved(kit.remove(kit.titleOf(disc1)))

        assertGone("psx/Game (USA) (Disc 1).chd", "psx/Game (USA) (Disc 2).chd", "psx/Game (USA).m3u")
        assertThere("psx/Game 2 (USA) (Disc 1).chd")
    }

    @Test
    fun `9 a game's removal never deletes in bios, even with a tampered row`() {
        kit.consoles(GBA)
        val bios = kit.file("bios/gba_bios.bin")
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))
        runBlocking {
            kit.db.libraryDao().putInstallFiles(listOf(InstallFileEntity(GBA, game.fileName, bios.path, InstallFileEntity.keyOf(bios.path), 16, "ROM")))
        }

        val plan = kit.plan(kit.titleOf(game))
        assertEquals(KeepReason.BIOS, plan.keep.single { kit.rel(it.path) == "bios/gba_bios.bin" }.why)
        assertRemoved(kit.remove(plan))
        assertTrue(bios.exists())
    }

    @Test
    fun `9 a BIOS goes with its last install, never when it was the owner's`() {
        kit.consoles(PSX, MY_PSX)
        runBlocking { kit.settings.setPlatformOverride(MY_PSX, "psx") }
        val first = kit.catalog(PSX, "[BIOS] PlayStation (USA) (v3.0).zip")
        val second = kit.catalog(MY_PSX, "[BIOS] PlayStation (USA) (v3.0).zip")
        kit.install(first, kit.zip("[BIOS] PlayStation (USA) (v3.0).zip", "scph1001.bin" to 512))
        kit.install(second, kit.zip("[BIOS] PlayStation (USA) (v3.0).zip", "scph1001.bin" to 512))

        assertRemoved(kit.remove(kit.titleOf(first)))
        assertThere("bios/scph1001.bin")
        assertRemoved(kit.remove(kit.titleOf(second)))
        assertGone("bios/scph1001.bin")

        // The owner's own dump: recorded as there before, and never deleted.
        val owners = kit.file("bios/SCPH5501.BIN", size = 512)
        val usa = kit.catalog(PSX, "[BIOS] PlayStation (USA) (v3.0) (Alt).zip")
        kit.install(usa, kit.zip("[BIOS] PlayStation (USA) (v3.0) (Alt).zip", "scph5501.bin" to 512))
        kit.remove(kit.titleOf(usa))
        assertTrue(owners.exists())
    }

    @Test
    fun `10 a rom pack goes, then its console folder once empty, and other packs stay`() {
        kit.consoles(PACKS)
        val folder = kit.locator.fallbackDir(PACKS)
        val pack = kit.catalog(PACKS, "Pack A.zip")
        kit.install(pack, kit.zip("Pack A.zip", "a.gba" to 8))
        assertTrue(File(folder, "Pack A.zip").exists())
        val other = kit.catalog(PACKS, "Pack B.zip")
        kit.install(other, kit.zip("Pack B.zip", "b.gba" to 8))

        assertRemoved(kit.remove(RemovalScope.Install(PACKS, pack.fileName)))
        assertFalse(File(folder, "Pack A.zip").exists())
        assertTrue("the other pack", File(folder, "Pack B.zip").exists())

        assertRemoved(kit.remove(RemovalScope.Install(PACKS, other.fileName)))
        assertFalse("its console folder, now empty", folder.exists())
    }

    @Test
    fun `11 a console's custom folder is removed by the recorded path after the mapping is gone`() {
        kit.consoles(MY_ROMS)
        runBlocking { kit.settings.setPlatformOverride(MY_ROMS, "my roms") }
        kit.locator.forget()
        val game = kit.catalog(MY_ROMS, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))
        assertEquals(listOf("my roms/Game (USA).gba"), kit.recorded(game))

        kit.settings.platformOverrides.value = emptyMap()
        kit.locator.forget()
        assertRemoved(kit.remove(kit.titleOf(game)))

        assertGone("my roms/Game (USA).gba")
    }

    @Test
    fun `12 two consoles filed under one folder, removing one keeps the file in the other one's library`() {
        kit.consoles(GBA, MY_GBA)
        runBlocking { kit.settings.setPlatformOverride(MY_GBA, "gba") }
        val game = kit.catalog(GBA, "Game (USA).zip")
        val mine = kit.catalog(MY_GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))
        kit.install(mine, kit.zip("Game (USA).zip", "Game (USA).gba" to 32))

        val plan = kit.plan(kit.titleOf(game))
        assertEquals(KeepReason.SHARED, plan.keep.single().why)
        assertRemoved(kit.remove(plan))

        assertThere("gba/Game (USA).zip")
        assertEquals(listOf("gba/Game (USA).zip"), kit.entries(MY_GBA))
        assertEquals(listOf("gba/Game (USA).zip"), kit.recorded(mine))
    }

    @Test
    fun `13 after a reinstall in another layout, the removal leaves nothing behind`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))
        runBlocking { kit.settings.setKeepZip(false) }
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))

        assertRemoved(kit.remove(kit.titleOf(game)))

        assertEquals(emptyList<String>(), File(kit.roms, "gba").list()!!.toList())
        noRecord(game)
    }

    @Test
    fun `14 a game put in by hand - its ROM goes, its melonDS save and state stay, listed`() {
        kit.consoles(NDS)
        val catalog = kit.catalog(NDS, "WarioWare - D.I.Y. (USA).zip")
        kit.file("nds/WarioWare - D.I.Y. (USA).nds", size = 128)
        kit.file("nds/WarioWare - D.I.Y. (USA).sav")
        kit.file("nds/WarioWare - D.I.Y. (USA).ml1")
        kit.scan(NDS)

        val plan = kit.plan(kit.titleOf(catalog))
        assertEquals(listOf("nds/WarioWare - D.I.Y. (USA).nds"), kit.rels(plan.present.map { it.path }))
        assertEquals(
            listOf("nds/WarioWare - D.I.Y. (USA).ml1", "nds/WarioWare - D.I.Y. (USA).sav"),
            kit.rels(plan.keep.filter { it.why == KeepReason.SAVE_OR_STATE }.map { it.path }),
        )
        assertRemoved(kit.remove(plan))

        assertGone("nds/WarioWare - D.I.Y. (USA).nds")
        assertThere("nds/WarioWare - D.I.Y. (USA).sav", "nds/WarioWare - D.I.Y. (USA).ml1")
        assertEquals("the adopted journal is closed", emptyList<String>(), runBlocking {
            val dao = kit.db.libraryDao()
            (dao.installsIn("REMOVING") + dao.installsIn("HIDDEN")).map { it.fileName } + dao.allQueue().map { it.fileName }
        })
        assertEquals(emptyList<String>(), kit.entries(NDS))
    }

    @Test
    fun `14 a disc folder put in by hand - its cue, bin and readme go, then the folder`() {
        kit.consoles(PSX)
        val catalog = kit.catalog(PSX, "Metal Gear Solid (USA).zip")
        File(kit.roms, "psx/Metal Gear Solid (USA)").mkdirs()
        File(kit.roms, "psx/Metal Gear Solid (USA)/Metal Gear Solid (USA).cue")
            .writeText("FILE \"Metal Gear Solid (USA).bin\" BINARY\n  TRACK 01 MODE2/2352\n")
        kit.file("psx/Metal Gear Solid (USA)/Metal Gear Solid (USA).bin", size = 4_000)
        kit.file("psx/Metal Gear Solid (USA)/readme.html")
        kit.scan(PSX)

        assertRemoved(kit.remove(kit.titleOf(catalog)))

        assertGone("psx/Metal Gear Solid (USA)")
    }

    @Test
    fun `14 a homebrew folder the catalog doesn't have - only its ROM goes`() {
        kit.consoles(GBA)
        kit.file("gba/Apotris/Apotris.gba", size = 64)
        val rest = arrayOf("gba/Apotris/build.sh", "gba/Apotris/audio/theme.wav", "gba/Apotris/tools/convert.py").onEach { kit.file(it) }
        kit.scan(GBA)

        val plan = kit.plan(RemovalScope.Local(GBA, File(kit.roms, "gba/Apotris").path))
        assertFalse("it can't be downloaded again", plan.inStore)
        assertEquals(listOf("gba/Apotris/Apotris.gba"), kit.rels(plan.present.map { it.path }))
        assertRemoved(kit.remove(plan))

        assertGone("gba/Apotris/Apotris.gba")
        assertThere(*rest)
    }

    private companion object {
        const val GBA = "nintendo_gameboy_advance"
        const val MY_GBA = "me_my_gba"
        const val NDS = "nintendo_nintendo_ds"
        const val N3DS = "nintendo_nintendo_3ds"
        const val PSX = "sony_playstation"
        const val MY_PSX = "me_my_psx"
        const val PSP = "sony_playstation_portable"
        const val MY_ROMS = "me_my_roms"
        const val PACKS = "x_proper_romsets"
    }
}
