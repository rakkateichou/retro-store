package com.santiifm.milou.tools.mediaindex

import com.santiifm.milou.tools.mediaindex.BuildMediaIndex.TitleOverride

import com.google.gson.JsonParser
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.core.media.MediaKey
import com.santiifm.milou.core.platform.PlatformCatalog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The index builder on a small hand-written Metadata.xml (src/test/resources), as the weekly workflow runs it. */
class BuildMediaIndexTest {
    @Test fun `classic editions retain non-Latin words and reject ambiguous names`() {
        fun game(id: Long, name: String, year: Int) = LaunchBoxData.Game(id, mapOf("Name" to name, "ReleaseYear" to year.toString()))
        val russian = "Папины дочки 2. Папины дочки едут на море"
        val games = listOf(game(1, "The Witcher 2", 2011), game(2, "2", 2010), game(3, "Twins", 1990), game(4, "Twins", 1993))
        assertNull(ClassicNames(games, emptyMap()).find(russian, 2010))
        val exact = ClassicNames(games, mapOf(3L to listOf("双子")))
        assertEquals(3L, exact.find("双子", 1990))
        assertNull(exact.find("Twins", 1991))
        assertEquals(4L, exact.find("Twins", 1993))
    }

    @get:Rule
    val tmp = TemporaryFolder()

    private val xml = File(javaClass.getResource("/Metadata.xml")!!.toURI())
    private val platforms = setOf(
        "Sony PSP", "Sony PSP Minis", "Nintendo Entertainment System", "Super Nintendo Entertainment System",
        "Sony Playstation 2", "Nintendo Game Boy Advance", "Sony Playstation Vita",
    )

    private fun data(source: File = xml) = LaunchBoxData.read(source, platforms)
    private fun built(overrides: Map<String, Map<String, TitleOverride>> = emptyMap()) =
        BuildMediaIndex.build(data(), overrides).associateBy { it.platform }

    /** Writes the index into a new folder and reads [platform]'s file back the way the app does. */
    private fun published(platform: String, overrides: Map<String, Map<String, TitleOverride>> = emptyMap()): MediaIndexFile {
        val out = tmp.newFolder()
        BuildMediaIndex.write(BuildMediaIndex.build(data(), overrides), out, "2026-12-06")
        return File(out, "$platform.json.gz").inputStream().use { MediaIndexFile.readGz(it) }
    }

    @Test
    fun `a PSP index holds PSP and PSP minis games, without ROM hacks or other platforms`() {
        val psp = built().getValue("psp")
        assertEquals(listOf("Sony PSP", "Sony PSP Minis"), psp.launchBox)
        assertEquals(setOf(1001L, 1002L), psp.games.keys)
        assertNull("another platform's game", built().values.firstNotNullOfOrNull { it.games[1004L] })
    }

    @Test
    fun `a game's record has its facts and images, North American and region-free first`() {
        val dante = published("psp").find("Dante's Inferno")!!
        assertEquals(1001L, dante.id)
        assertEquals(2010, dante.year)
        assertEquals(listOf("Action", "Adventure"), dante.genres)
        assertEquals("Artificial Mind and Movement", dante.developer)
        assertEquals("Electronic Arts", dante.publisher)
        assertEquals(1, dante.players)
        assertEquals("Dante000001", dante.videoId)
        // Eight shots: the five without a region or North American, World, US ones in file order, then the rest; six kept.
        assertEquals(listOf("a02.png", "a03.jpg", "a05.png", "a06.png", "a07.png", "a01.png"), dante.shots.map { it.takeLast(7) })
        assertEquals("North American title screen over the European one", "b02.png", dante.titleShot?.takeLast(7))
        assertEquals("c02.jpg", dante.box?.takeLast(7))
        assertEquals("its North American flyer over the Japanese one", "e02.jpg", dante.poster?.takeLast(7))
        assertEquals("a poster over a flyer", "f01.jpg", published("psp").games.getValue(1002L).poster?.takeLast(7))
        assertEquals("its LaunchBox rating count (CommunityRatingCount)", 12, dante.ratings)
    }

    @Test
    fun `an overview is cut at a word near 700 characters`() {
        val full = data().games.first { it.id == 1001L }.field("Overview")!!
        assertTrue(full.length > BuildMediaIndex.OVERVIEW + 50)
        val overview = published("psp").games.getValue(1001L).overview!!
        assertTrue(overview.length in 600..BuildMediaIndex.OVERVIEW)
        assertTrue(overview.endsWith("…"))
        val kept = overview.removeSuffix("…")
        assertTrue("the start of the overview", full.startsWith(kept))
        assertEquals("cut between two words", ' ', full[kept.length])
        assertEquals("a short one is kept whole", "Short.", BuildMediaIndex.cutOverview(" Short. "))
    }

    @Test
    fun `only YouTube videos are kept, by their id`() {
        val psp = published("psp")
        assertNull("Dailymotion", psp.games.getValue(1002L).videoId)
        assertEquals("Punch000001", published("nes").games.getValue(2001L).videoId)
        assertEquals("abcdefghijk", BuildMediaIndex.youTubeId("https://m.youtube.com/watch?feature=share&v=abcdefghijk"))
        assertEquals("abcdefghijk", BuildMediaIndex.youTubeId("https://www.youtube.com/embed/abcdefghijk?rel=0"))
        assertNull(BuildMediaIndex.youTubeId("https://example.com/watch?v=abcdefghijk"))
    }

    @Test
    fun `catalog titles find their games in the published files`() {
        assertEquals(2001L, published("nes").find(MediaKey.title("Punch-Out!! (USA)"))?.id)
        assertEquals(2002L, published("nes").find(MediaKey.title("Mike Tyson's Punch-Out!! (Japan, USA) (En) (Rev 1)"))?.id)
        assertEquals(3001L, published("snes").find(MediaKey.title("Cameltry (Japan)"))?.id)
        assertEquals(4001L, published("ps2").find(MediaKey.title("Time Crisis 2 (USA)"))?.id)
        assertEquals(5001L, published("gba").find(MediaKey.title("Pokemon - Edicion Rubi (Spain)"))?.id)
        assertNull(published("ps2").find(MediaKey.title("Super Trucks Racing 2 (Europe)")))
        assertEquals("the Vita's box", "6001.jpg", published("psvita").find("Gravity Rush")?.box?.takeLast(8))
    }

    @Test
    fun `a name two games share goes to the released one`() {
        // The unreleased Tetris has more images.
        assertEquals(2003L, published("nes").find("Tetris")?.id)
    }

    @Test
    fun `overrides are applied, checked and NO_MATCH switches a title off`() {
        val nes = published("nes", mapOf("nes" to mapOf("Tetris" to TitleOverride(2004), "Punch-Out!!" to TitleOverride(MediaKey.NO_MATCH))))
        assertEquals(2004L, nes.find("Tetris")?.id)
        assertNull(nes.find("Punch-Out!!"))
        assertThrows(IllegalArgumentException::class.java) { built(mapOf("nes" to mapOf("Tetris" to TitleOverride(1001)))) }
        assertThrows(IllegalArgumentException::class.java) { built(mapOf("xbox" to mapOf("Halo" to TitleOverride(1004)))) }
        assertEquals(
            mapOf("nes" to mapOf("Tetris" to TitleOverride(2004), "Nothing" to TitleOverride(0))),
            BuildMediaIndex.readOverrides("""{"nes": {"Tetris": 2004, "Nothing": 0}}"""),
        )
    }

    @Test
    fun `Switch catalog titles find their own games and box fronts in the published index`() {
        val name = "A Little to the Left"
        val game = LaunchBoxData.Game(438181, mapOf("Name" to name, "Platform" to "Nintendo Switch", "ReleaseDate" to "2022-11-09"))
        val angler = LaunchBoxData.Game(457757, mapOf("Name" to "Ace Angler: Fishing Simulation Game for Nintendo Switch", "Platform" to "Nintendo Switch"))
        val sequel = LaunchBoxData.Game(423385, mapOf("Name" to "Ace Angler: Fishing Spirits", "Platform" to "Nintendo Switch"))
        val reconstructed = LaunchBoxData.Image("Box - Front - Reconstructed", "Asia", "original.png")
        val front = LaunchBoxData.Image("Box - Front", "Japan", "sequel.jpg")
        val data = LaunchBoxData(listOf(game, angler, sequel), emptyMap(), mapOf(
            angler.id to listOf(reconstructed), sequel.id to listOf(reconstructed, front),
        ))
        val overrides = BuildMediaIndex.readOverrides(File("overrides.json").readText())
        val index = BuildMediaIndex.build(data, mapOf("switch" to overrides.getValue("switch")), mapOf("switch" to listOf("Nintendo Switch"))).single()
        val out = tmp.newFolder()
        BuildMediaIndex.write(listOf(index), out, "2026-12-07")
        val read = File(out, "switch.json.gz").inputStream().use { MediaIndexFile.readGz(it) }
        val base = read.find(name)!!
        assertEquals(2022, base.year)
        assertEquals(base.copy(year = 2024), read.find("$name Extra Tidy Edition"))
        assertEquals(angler.id, read.find("Ace Angler")?.id)
        assertEquals("original.png", read.find("Ace Angler")?.box)
        assertEquals(sequel.id, read.find("Ace Angler: Fishing Spirits")?.id)
        assertEquals("sequel.jpg", read.find("Ace Angler: Fishing Spirits")?.box)
    }

    @Test
    fun `Metadata zip and its xml give the same index`() {
        val zip = tmp.newFile("Metadata.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("Mame.xml")); z.write("<x/>".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Metadata.xml")); z.write(xml.readBytes()); z.closeEntry()
        }
        assertEquals(BuildMediaIndex.build(data()), BuildMediaIndex.build(data(zip)))
    }

    @Test
    fun `the manifest lists every file with its size and hash, and the same data gives the same files`() {
        val first = tmp.newFolder()
        val second = tmp.newFolder()
        val manifest = BuildMediaIndex.write(BuildMediaIndex.build(data()), first, "2026-12-06")
        BuildMediaIndex.write(BuildMediaIndex.build(data()), second, "2026-12-13")

        val files = JsonParser.parseString(manifest).asJsonObject.getAsJsonObject("files")
        assertEquals("every platform, with games or not", PlatformCatalog.LAUNCHBOX.keys, files.keySet())
        for (platform in files.keySet()) {
            val entry = files.getAsJsonObject(platform)
            val file = File(first, entry.get("file").asString)
            assertEquals(file.length(), entry.get("bytes").asLong)
            assertEquals(BuildMediaIndex.sha256(file), entry.get("sha256").asString)
            assertArrayEquals("$platform: rebuilt a week later from the same data", file.readBytes(), File(second, file.name).readBytes())
        }
        assertEquals(2, files.getAsJsonObject("psp").get("games").asInt)
    }
}
