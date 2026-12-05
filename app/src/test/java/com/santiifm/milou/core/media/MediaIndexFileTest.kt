package com.santiifm.milou.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/** [MediaIndexFile]: what the builder writes is what the app reads, byte for byte the same for the same data. */
class MediaIndexFileTest {
    private val loco = MediaRecord(
        id = 7094, name = "LocoRoco", year = 2006, genres = listOf("Platform", "Puzzle"), developer = "Japan Studio",
        publisher = "Sony Computer Entertainment", players = 1, videoId = "pFKpyScxv0k", titleShot = "t.png",
        shots = listOf("a.png", "b.jpg"), box = "box.jpg", overview = "The blob-like LocoRoco are in trouble!", ratings = 40,
    )
    private val bare = MediaRecord(id = 12, name = "Bare")
    private val index = MediaIndexFile(
        platform = "psp",
        launchBox = listOf("Sony PSP", "Sony PSP Minis"),
        imageBase = MediaIndexFile.IMAGE_BASE,
        keys = mapOf("locoroco" to 7094L, "bare" to 12L),
        overrides = mapOf("loco roco" to 7094L, "nothing" to MediaKey.NO_MATCH),
        games = mapOf(7094L to loco, 12L to bare),
    )

    private fun bytes(i: MediaIndexFile) = ByteArrayOutputStream().also { i.writeGz(it) }.toByteArray()

    @Test
    fun `an index reads back as it was written`() {
        val back = MediaIndexFile.readGz(ByteArrayInputStream(bytes(index)))
        assertEquals(index, back)
        assertEquals(loco, back.find("LocoRoco"))
        assertEquals(loco, back.find("Loco Roco"))
        assertNull(back.find("Nothing"))
    }

    @Test
    fun `the same data gives the same bytes, whatever order it came in`() {
        val shuffled = index.copy(
            keys = linkedMapOf("bare" to 12L, "locoroco" to 7094L),
            overrides = linkedMapOf("nothing" to 0L, "loco roco" to 7094L),
            games = linkedMapOf(12L to bare, 7094L to loco),
        )
        assertArrayEquals(bytes(index), bytes(shuffled))
    }

    @Test
    fun `a newer format or something else is refused`() {
        val newer = """{"v":${MediaIndexFile.VERSION + 1},"platform":"psp","keys":{},"games":{}}"""
        assertThrows(IOException::class.java) { MediaIndexFile.read(newer.byteInputStream()) }
        assertThrows(IOException::class.java) { MediaIndexFile.read("<html>rate limited</html>".byteInputStream()) }
        assertThrows(IOException::class.java) { MediaIndexFile.read("""{"keys":{}}""".byteInputStream()) }
        assertThrows(IOException::class.java) { MediaIndexFile.readGz("not gzip".byteInputStream()) }
    }

    @Test
    fun `fields it doesn't know are skipped`() {
        val later = """{"v":1,"platform":"gb","extra":[1,2],"games":{"5":{"name":"X","new":{"a":1},"y":1990}}}"""
        val read = MediaIndexFile.read(later.byteInputStream())
        assertEquals(MediaRecord(id = 5, name = "X", year = 1990), read.games[5L])
    }
}
