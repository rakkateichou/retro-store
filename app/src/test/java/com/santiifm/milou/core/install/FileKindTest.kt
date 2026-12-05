package com.santiifm.milou.core.install

import org.junit.Assert.assertEquals
import org.junit.Test

class FileKindTest {
    private val root = "/storage/emulated/0/ROMs"

    @Test
    fun `files under the library root`() {
        assertEquals(FileKind.ROM, FileKind.of("$root/gba/Game (USA).gba", root))
        assertEquals(FileKind.ROM, FileKind.of("$root/psx/Game (USA)/Game (USA).cue", root))
        assertEquals("a .bin a .cue names, in the game's folder", FileKind.TRACK, FileKind.of("$root/psx/Game (USA)/Game (USA) (Track 2).bin", root))
        assertEquals("a lone .bin in a platform folder is a game", FileKind.ROM, FileKind.of("$root/n64/Game (USA).bin", root))
        assertEquals(FileKind.PLAYLIST, FileKind.of("$root/psx/Game (USA).m3u", root))
        assertEquals(FileKind.BIOS, FileKind.of("$root/bios/scph1001.bin", root))
        assertEquals("the root as the owner typed it", FileKind.BIOS, FileKind.of("$root/BIOS/SCPH1001.BIN", "$root/"))
        assertEquals(FileKind.JUNK, FileKind.of("$root/psx/Game (USA)/readme.txt", root))
    }

    @Test
    fun `outside the library root, a rom pack`() {
        assertEquals(FileKind.PACK, FileKind.of("/storage/emulated/0/Download/Milou/Pack/game.bin", root))
        assertEquals("not a folder that starts the same", FileKind.PACK, FileKind.of("${root}2/gba/Game.gba", root))
    }

    @Test
    fun `without a root, from the path alone`() {
        assertEquals(FileKind.BIOS, FileKind.of("$root/bios/scph1001.bin", null))
        assertEquals(FileKind.PACK, FileKind.of("/storage/emulated/0/Download/Milou/Pack/game.bin", null))
        assertEquals(FileKind.PLAYLIST, FileKind.of("$root/psx/Game (USA).m3u", null))
        assertEquals(FileKind.ROM, FileKind.of("$root/psx/Game (USA)/Game (USA) (Track 2).bin", null))
    }
}
