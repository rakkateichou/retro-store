package com.santiifm.milou.data.library

import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What the library scan takes for games ([LibraryScanner.entriesIn]), on the folders the owner's Thor has
 * (`removal` report §2): game files only, by the platform's ROM extensions, and folders only when they hold one. The
 * emulators' own files there (Azahar in `n3ds/`, PPSSPP in `psp/PSP/`, a melonDS save state next to the `.nds`) used to
 * count, and kept a removed game "in library".
 */
class LibraryScannerRomFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val roms by lazy { tmp.newFolder("ROMs") }

    private fun file(path: String, size: Int = 8) =
        File(roms, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }

    private fun dir(path: String) = File(roms, path).apply { mkdirs() }

    /** The entries of a platform folder, as paths relative to it ("folder/" for a folder). */
    private fun scan(platform: String, platformId: String = platform): List<String> =
        LibraryScanner.entriesIn(File(roms, platform), platformId, CONSOLE).map { relative(it, platform) }.sorted()

    private fun relative(entry: LibraryEntryEntity, platform: String): String {
        val f = File(entry.path)
        val rel = f.relativeTo(File(roms, platform)).invariantSeparatorsPath
        return if (f.isDirectory) "$rel/" else rel
    }

    @Test
    fun `a melonDS save and save state next to the game are not games`() {
        file("nds/WarioWare - D.I.Y. (USA).nds")
        file("nds/WarioWare - D.I.Y. (USA).sav")
        file("nds/WarioWare - D.I.Y. (USA).ml1")
        file("nds/systeminfo.txt")

        val entries = LibraryScanner.entriesIn(File(roms, "nds"), "nds", CONSOLE)
        assertEquals(listOf("WarioWare - D.I.Y. (USA).nds"), entries.map { File(it.path).name })
        assertEquals("warioware - d.i.y. (usa)", entries.single().nameKey)
    }

    @Test
    fun `Azahar's user folder in n3ds gives no games, only the 3ds files`() {
        file("n3ds/Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        file("n3ds/Animal Crossing - New Leaf (USA).3ds")
        file("n3ds/nand/data/00000000000000000000000000000000/sysdata/0001000f/00000000")
        file("n3ds/nand/title/00040130/00008002/content/00000000.app") // too deep for the scan anyway
        file("n3ds/sdmc/Nintendo 3DS/id0/id1/title/x.bin")
        file("n3ds/states/00040000000F7000.01.cst")
        file("n3ds/sysdata/shared_font.bin")
        file("n3ds/config/qt-config.ini")
        file("n3ds/log/azahar_log.txt")
        file("n3ds/cheats/00040000000F7000.txt")
        dir("n3ds/shaders/opengl/precompiled")
        dir("n3ds/load/mods")
        dir("n3ds/gpu_drivers")
        file("n3ds/systeminfo.txt")

        assertEquals(
            listOf("Animal Crossing - New Leaf (USA).3ds", "Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds"),
            scan("n3ds"),
        )
    }

    @Test
    fun `PPSSPP's memory stick in psp gives no games`() {
        file("psp/Dante's Inferno (USA).iso")
        file("psp/Patapon (USA).iso")
        file("psp/PSP/SAVEDATA/ULUS10080DATA00/DATA.BIN")
        file("psp/PSP/SAVEDATA/ULUS10080DATA00/PARAM.SFO")
        file("psp/PSP/PPSSPP_STATE/ULUS10080_1.00_0.ppst")
        file("psp/PSP/PPSSPP_STATE/ULUS10080_1.00_0.jpg")
        file("psp/PSP/SYSTEM/ppsspp.ini")
        file("psp/PSP/SYSTEM/CACHE/x.ini")

        assertEquals(listOf("Dante's Inferno (USA).iso", "Patapon (USA).iso"), scan("psp"))
    }

    @Test
    fun `a bin and cue game folder gives the folder, the bin and the cue`() {
        file("psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).bin")
        file("psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).cue")
        file("psx/Metal Gear Solid (Disc 1) (v1.1)/readme.html")
        file("psx/systeminfo.txt")

        assertEquals(
            listOf(
                "Metal Gear Solid (Disc 1) (v1.1)/",
                "Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).bin",
                "Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).cue",
            ),
            scan("psx"),
        )
        val folder = LibraryScanner.entriesIn(File(roms, "psx"), "psx", CONSOLE).first()
        assertEquals("the folder comes before what it holds", "metal gear solid (disc 1) (v1.1)", folder.nameKey)
    }

    @Test
    fun `Apotris gives only its gba files, and the folders that hold them`() {
        file("gba/Apotris-v4.1.0GBA/Apotris.gba")
        file("gba/Apotris-v4.1.0GBA/Makefile")
        file("gba/Apotris-v4.1.0GBA/build.sh")
        file("gba/Apotris-v4.1.0GBA/README.md")
        file("gba/Apotris-v4.1.0GBA/audio/song1.wav")
        file("gba/Apotris-v4.1.0GBA/audio/song2.mod")
        file("gba/Apotris-v4.1.0GBA/tools/Apotris-base.gba")
        file("gba/Apotris-v4.1.0GBA/tools/pack.py")
        file("gba/Apotris-v4.1.0GBA/source/main.cpp")

        assertEquals(
            listOf(
                "Apotris-v4.1.0GBA/",
                "Apotris-v4.1.0GBA/Apotris.gba",
                "Apotris-v4.1.0GBA/tools/",
                "Apotris-v4.1.0GBA/tools/Apotris-base.gba",
            ),
            scan("gba"),
        )
    }

    @Test
    fun `saves, states, cheats and patches named after a game never count`() {
        file("gba/Game (USA).zip")
        for (ext in listOf("sav", "srm", "ss0", "ss9", "state", "state1", "state.auto", "cht", "ips", "bps", "ups", "xdelta")) {
            file("gba/Game (USA).$ext")
        }
        file("psx/Game (USA).mcr")
        file("psx/Game (USA).chd")
        file("nds/Game (USA).dsv")
        file("nds/Game (USA).nds")

        assertEquals(listOf("Game (USA).zip"), scan("gba"))
        assertEquals(listOf("Game (USA).chd"), scan("psx"))
        assertEquals(listOf("Game (USA).nds"), scan("nds"))
    }

    @Test
    fun `a folder with no game file in it doesn't count`() {
        file("psx/Game (USA)/readme.txt")
        file("psx/Game (USA)/Game (USA).sav")
        dir("psx/Empty Game (USA)")

        assertEquals(emptyList<String>(), scan("psx"))
    }

    @Test
    fun `playlists count everywhere, and dpt stubs in psvita`() {
        file("psx/Final Fantasy VII (USA).m3u")
        file("nds/Some Hack.m3u")
        file("psvita/GRAVITY RUSH.dpt")
        file("psvita/notes.txt")

        assertEquals(listOf("Final Fantasy VII (USA).m3u"), scan("psx"))
        assertEquals(listOf("Some Hack.m3u"), scan("nds"))
        assertEquals(listOf("GRAVITY RUSH.dpt"), scan("psvita"))
    }

    @Test
    fun `a folder of the owner's own takes any file that isn't a save or plainly not a game`() {
        file("my roms/Game.xyz")
        file("my roms/Game.sav")
        file("my roms/Game.ml1")
        file("my roms/notes.txt")
        file("my roms/cover.png")
        file("my roms/systeminfo.txt")

        assertEquals(listOf("Game.xyz"), scan("my roms"))
    }

    @Test
    fun `hidden files and the installer's temporary files are skipped`() {
        file("gba/.Game (USA).zip.milou-tmp")
        file("gba/.Gone (USA).zip.rs-removing")
        file("gba/Game (USA).zip")

        assertEquals(listOf("Game (USA).zip"), scan("gba"))
    }

    private companion object {
        const val CONSOLE = "console"
    }
}
