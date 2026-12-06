package com.santiifm.milou.core.psn

import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.psn.NpsSkip.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * NoPayStation's PS Vita list, from hand-written rows in its column layout (research/vita.md §4.1). The zRIFs are fake:
 * base64 of "fake zrif N", nothing that installs anything.
 */
class NoPayStationTsvParserTest {
    private val header = listOf(
        "Title ID", "Region", "Name", "PKG direct link", "zRIF", "Content ID", "Last Modification Date",
        "Original Name", "File Size", "SHA256", "Required FW", "App Version",
    )

    private fun zrif(n: Int) = java.util.Base64.getEncoder().encodeToString("fake zrif $n".toByteArray())

    private fun row(
        titleId: String, region: String, name: String, link: String = "http://zeus.dl.playstation.net/cdn/fake/$titleId.pkg",
        zrif: String = zrif(1), contentId: String = "UP9000-${titleId}_00-FAKEFAKEFAKEFAKE", size: String = "1000",
        sha: String = "", fw: String = "3.600", version: String = "01.00",
    ) = listOf(titleId, region, name, link, zrif, contentId, "2016-01-01 00:00:00", "", size, sha, fw, version)

    private fun tsv(vararg rows: List<String>, lineEnd: String = "\n", columns: List<String> = header) =
        (listOf(columns) + rows).joinToString(lineEnd) { it.joinToString("\t") } + lineEnd

    @Test
    fun `the owner's game, as the list has it`() {
        val list = NoPayStationTsvParser.parse(
            tsv(
                row(
                    "PCSA00011", "US", "Gravity Rush™", zrif = zrif(11),
                    link = "http://zeus.dl.playstation.net/cdn/UP9000/PCSA00011_00/fake.pkg",
                    contentId = "UP9000-PCSA00011_00-PDUSAP1648614961", size = "1522876960", sha = "A".repeat(64),
                    fw = "1.670", version = "01.00",
                ),
            ),
        )

        assertEquals(emptyList<NpsSkip>(), list.skipped)
        val title = list.titles.single()
        assertEquals("PCSA00011", title.titleId)
        assertEquals("USA", title.region)
        assertEquals("Gravity Rush", title.name)
        assertEquals("Gravity Rush (USA).pkg", title.fileName)
        assertEquals("http://zeus.dl.playstation.net/cdn/UP9000/PCSA00011_00/fake.pkg", title.pkgUrl)
        assertEquals(zrif(11), title.zrif)
        assertEquals("UP9000-PCSA00011_00-PDUSAP1648614961", title.contentId)
        assertEquals(1_522_876_960L, title.fileSize)
        assertEquals("a".repeat(64), title.sha256)
        assertEquals("1.670", title.requiredFw)
        assertEquals("01.00", title.appVersion)

        // The file name reads like the other consoles' No-Intro names: title and region.
        val info = RomName.parse(title.fileName)
        assertEquals("Gravity Rush", info.title)
        assertEquals(listOf("USA"), info.regions)
        assertEquals("pkg", info.extension)
        assertEquals(0, info.flags)
    }

    @Test
    fun `columns are found by name, in any order and next to unknown ones`() {
        val columns = listOf("zRIF", "Extra", "Name", "Content ID", "Region", "Title ID", "PKG direct link")
        val text = tsv(
            listOf(zrif(2), "x", "WipEout 2048", "UP9000-PCSA00015_00-FAKEFAKEFAKEFAKE", "US", "PCSA00015", "http://zeus.dl.playstation.net/w.pkg"),
            columns = columns,
        )

        val title = NoPayStationTsvParser.parse(text).titles.single()

        assertEquals("PCSA00015", title.titleId)
        assertEquals("WipEout 2048 (USA).pkg", title.fileName)
        assertEquals(zrif(2), title.zrif)
        assertEquals("no size column: unknown", 0L, title.fileSize)
        assertNull(title.sha256)
        assertNull(title.requiredFw)
        assertNull(title.appVersion)
    }

    @Test
    fun `a byte order mark and CRLF line ends are read`() {
        val text = "﻿" + tsv(row("PCSE00120", "US", "Persona 4 Golden"), row("PCSB00245", "EU", "Persona 4 Golden"), lineEnd = "\r\n")

        val titles = NoPayStationTsvParser.parse(text).titles

        assertEquals(listOf("Persona 4 Golden (USA).pkg", "Persona 4 Golden (Europe).pkg"), titles.map { it.fileName })
        assertEquals("no CR left in the last cell", listOf("01.00", "01.00"), titles.map { it.appVersion })
    }

    @Test
    fun `rows without a PKG or a licence are skipped, with the reason`() {
        val list = NoPayStationTsvParser.parse(
            tsv(
                row("PCSE00001", "US", "Missing Link", link = "MISSING"),
                row("PCSE00002", "US", "Card Only", link = "CART ONLY"),
                row("PCSE00003", "US", "Empty Link", link = ""),
                row("PCSE00004", "US", "Missing Licence", zrif = "MISSING"),
                row("PCSE00005", "US", "Free", zrif = "NOT REQUIRED"),
                row("PCSE00006", "US", "Empty Licence", zrif = ""),
                row("PCSE0007", "US", "Short Id"),
                row("PCSE00008", "US", "Odd Content", contentId = "../UP9000-PCSE00008"),
                row("PCSE00009", "US", "Kept"),
            ),
        )

        assertEquals(listOf("Kept (USA).pkg"), list.titles.map { it.fileName })
        assertEquals(
            listOf(
                NpsSkip(2, "PCSE00001", Reason.NO_PKG),
                NpsSkip(3, "PCSE00002", Reason.NO_PKG),
                NpsSkip(4, "PCSE00003", Reason.NO_PKG),
                NpsSkip(5, "PCSE00004", Reason.NO_ZRIF),
                NpsSkip(6, "PCSE00005", Reason.NO_ZRIF),
                NpsSkip(7, "PCSE00006", Reason.NO_ZRIF),
                NpsSkip(8, "", Reason.BAD_TITLE_ID),
                NpsSkip(9, "PCSE00008", Reason.BAD_CONTENT_ID),
            ),
            list.skipped,
        )
    }

    @Test
    fun `regions get the names the store ranks by`() {
        val list = NoPayStationTsvParser.parse(
            tsv(
                row("PCSE00010", "US", "A"), row("PCSB00010", "EU", "B"), row("PCSG00010", "JP", "C"),
                row("PCSH00010", "ASIA", "D"), row("PCSE00011", "INT", "E"), row("PCSE00012", "us", "F"),
                row("PCSE00013", "XX", "G"),
            ),
        )

        assertEquals(
            listOf("USA", "Europe", "Japan", "Asia", "World", "USA", "Unknown"),
            list.titles.map { it.region },
        )
        // And the file names parse to those regions, USA first in the store's ranking.
        assertEquals(listOf(listOf("USA"), listOf("Europe")), list.titles.take(2).map { RomName.parse(it.fileName).regions })
        assertEquals(0, RomName.parse(list.titles[0].fileName).regionRank)
    }

    @Test
    fun `names lose the trademark signs, and a colon becomes a dash`() {
        val names = mapOf(
            "Persona 4 Golden™" to "Persona 4 Golden",
            "LittleBigPlanet® PS Vita" to "LittleBigPlanet PS Vita",
            "Uncharted: Golden Abyss" to "Uncharted - Golden Abyss",
            "Ys: Memories of Celceta™" to "Ys - Memories of Celceta",
            "Hyperdimension Neptunia Re;Birth1" to "Hyperdimension Neptunia Re;Birth1",
            "Fate/Extella: The Umbral Star" to "Fate-Extella - The Umbral Star",
            "Re:Creators" to "Re-Creators",
            "Who's \"Afraid\"?" to "Who's 'Afraid'",
            "  Spaced   Out ©  " to "Spaced Out",
        )
        for ((raw, expected) in names) assertEquals(raw, expected, NoPayStationTsvParser.normalizeName(raw))

        val title = NoPayStationTsvParser.parse(tsv(row("PCSE00020", "US", "Fate/Extella: The Umbral Star™"))).titles.single()
        assertEquals("Fate-Extella - The Umbral Star (USA).pkg", title.fileName)
        assertFalse(title.fileName.contains('/'))
    }

    @Test
    fun `a name the list leaves empty is the title id`() {
        assertEquals("PCSE00021 (USA).pkg", NoPayStationTsvParser.parse(tsv(row("PCSE00021", "US", "™"))).titles.single().fileName)
    }

    @Test
    fun `sizes and hashes`() {
        val titles = NoPayStationTsvParser.parse(
            tsv(
                row("PCSE00030", "US", "Sized", size = "5320000000", sha = "0123456789abcdef".repeat(4)),
                row("PCSE00031", "US", "No Size", size = "", sha = ""),
                row("PCSE00032", "US", "Bad Size", size = "about 1 GB", sha = "not a hash"),
                row("PCSE00033", "US", "Negative", size = "-5", sha = "abc"),
            ),
        ).titles

        assertEquals(listOf(5_320_000_000L, 0L, 0L, 0L), titles.map { it.fileSize })
        assertEquals(listOf("0123456789abcdef".repeat(4), null, null, null), titles.map { it.sha256 })
    }

    @Test
    fun `two title ids of one game in one region get their ids in the file name`() {
        val list = NoPayStationTsvParser.parse(
            tsv(
                row("PCSE00040", "US", "Twin Game"),
                row("PCSE00041", "US", "Twin Game"),
                row("PCSB00040", "EU", "Twin Game"),
                row("PCSE00041", "US", "Twin Game", zrif = zrif(3)),
            ),
        )

        assertEquals(
            listOf("Twin Game (USA) (PCSE00040).pkg", "Twin Game (USA) (PCSE00041).pkg", "Twin Game (Europe).pkg"),
            list.titles.map { it.fileName },
        )
        assertEquals(listOf(NpsSkip(5, "PCSE00041", Reason.DUPLICATE)), list.skipped)
        // The title id is a tag the store's name parser ignores: still one game, two USA versions.
        assertEquals(setOf("Twin Game"), list.titles.map { RomName.parse(it.fileName).title }.toSet())
        assertEquals(0, RomName.parse(list.titles[0].fileName).flags)
    }

    @Test
    fun `a row the list repeats is left out, and the first keeps its plain name`() {
        val list = NoPayStationTsvParser.parse(
            tsv(row("PCSE00045", "US", "Once"), row("PCSE00046", "US", "Other"), row("PCSE00045", "US", "Once", zrif = zrif(4))),
        )

        assertEquals(listOf("Once (USA).pkg", "Other (USA).pkg"), list.titles.map { it.fileName })
        assertEquals(zrif(1), list.titles[0].zrif)
        assertEquals(listOf(NpsSkip(4, "PCSE00045", Reason.DUPLICATE)), list.skipped)
    }

    @Test
    fun `a list without the needed columns is refused, naming the columns only`() {
        val text = tsv(row("PCSE00050", "US", "Game").take(4), columns = header.take(4))
        try {
            NoPayStationTsvParser.parse(text)
            fail("parsed a list without zRIFs")
        } catch (e: NpsFormatException) {
            assertEquals("Not a NoPayStation list: no \"zRIF\", \"Content ID\" column", e.message)
        }
        try {
            NoPayStationTsvParser.parse("<html><body>Sorry</body></html>\n")
            fail("parsed a web page")
        } catch (e: NpsFormatException) {
            assertTrue(e.message, e.message!!.startsWith("Not a NoPayStation list: no \"Title ID\""))
            assertFalse(e.message, e.message!!.contains("Sorry"))
        }
        try {
            NoPayStationTsvParser.parse("")
            fail("parsed nothing")
        } catch (e: NpsFormatException) {
            assertEquals("Not a NoPayStation list: it is empty", e.message)
        }
    }

    @Test
    fun `a title printed or logged doesn't show its licence`() {
        val title = NoPayStationTsvParser.parse(tsv(row("PCSE00060", "US", "Secret", zrif = zrif(60)))).titles.single()

        assertFalse(title.toString(), title.toString().contains(zrif(60)))
        assertTrue(title.toString(), title.toString().contains("PCSE00060"))
        assertFalse(NoPayStationTsvParser.parse(tsv(row("PCSE00061", "US", "Gone", link = "MISSING", zrif = zrif(61)))).toString().contains(zrif(61)))
    }

    // ---------- the DLC list (PSV_DLCS.tsv) ----------

    /** The DLC list's columns, as NoPayStation's header has them. */
    private val dlcHeader = listOf(
        "Title ID", "Region", "Name", "PKG direct link", "zRIF", "Content ID", "Last Modification Date", "File Size", "SHA256",
    )

    private fun dlcRow(
        titleId: String, name: String, contentId: String, zrif: String = zrif(1),
        link: String = "http://zeus.dl.playstation.net/cdn/fake/$contentId.pkg", size: String = "102400", sha: String = "",
    ) = listOf(titleId, "US", name, link, zrif, contentId, "2019-03-04 11:49:55", size, sha)

    @Test
    fun `a DLC row, as the DLC list has it`() {
        val list = NoPayStationTsvParser.parseDlc(
            tsv(
                dlcRow(
                    "PCSA00001", "ModNation Racers: Road Trip - Unlock All Code", "UP9000-PCSA00001_00-MNRV0ADDCONTSE00",
                    zrif = zrif(21), sha = "C5".repeat(32),
                ),
                columns = dlcHeader,
            ),
        )

        assertEquals(emptyList<NpsSkip>(), list.skipped)
        val dlc = list.dlcs.single()
        assertEquals("PCSA00001", dlc.titleId)
        assertEquals("USA", dlc.region)
        assertEquals("ModNation Racers - Road Trip - Unlock All Code", dlc.name)
        assertEquals("http://zeus.dl.playstation.net/cdn/fake/UP9000-PCSA00001_00-MNRV0ADDCONTSE00.pkg", dlc.pkgUrl)
        assertEquals(zrif(21), dlc.zrif)
        assertEquals("UP9000-PCSA00001_00-MNRV0ADDCONTSE00", dlc.contentId)
        assertEquals("Vita3K's folder: the content id after its first 20 characters", "MNRV0ADDCONTSE00", dlc.folder)
        assertEquals(102_400L, dlc.fileSize)
        assertEquals("c5".repeat(32), dlc.sha256)
        assertFalse("no zRIF in its toString()", dlc.toString().contains(zrif(21)))
    }

    @Test
    fun `DLC rows without a PKG or a zRIF, or with a content id that isn't their game's, are skipped`() {
        val list = NoPayStationTsvParser.parseDlc(
            tsv(
                dlcRow("PCSA00002", "No Link", "UP9000-PCSA00002_00-MLB12ONLINEPASS1", link = "MISSING"),
                dlcRow("PCSA00003", "No Licence", "UP9000-PCSA00003_00-DLCPACK010000000", zrif = "MISSING"),
                dlcRow("PCSA00004", "Empty Licence", "UP9000-PCSA00004_00-DLCPACK010000000", zrif = ""),
                dlcRow("PCSA00005", "Another Game's", "UP9000-PCSA00099_00-DLCPACK010000000"),
                dlcRow("PCSA00006", "No Folder", "UP9000-PCSA00006_00"),
                dlcRow("PCSA00007", "Kept", "UP9000-PCSA00007_00-DLCPACK010000000", sha = ""),
                dlcRow("PCSA00007", "Kept Again", "UP9000-PCSA00007_00-DLCPACK010000000"),
                columns = dlcHeader,
            ),
        )

        assertEquals(listOf("Kept"), list.dlcs.map { it.name })
        assertNull("no SHA-256 in the list", list.dlcs.single().sha256)
        assertEquals(
            listOf(
                NpsSkip(2, "PCSA00002", Reason.NO_PKG),
                NpsSkip(3, "PCSA00003", Reason.NO_ZRIF),
                NpsSkip(4, "PCSA00004", Reason.NO_ZRIF),
                NpsSkip(5, "PCSA00005", Reason.BAD_CONTENT_ID),
                NpsSkip(6, "PCSA00006", Reason.BAD_CONTENT_ID),
                NpsSkip(8, "PCSA00007", Reason.DUPLICATE),
            ),
            list.skipped,
        )
    }

    @Test
    fun `a DLC list without the needed columns isn't one`() {
        try {
            NoPayStationTsvParser.parseDlc(tsv(dlcRow("PCSA00001", "X", "UP9000-PCSA00001_00-MNRV0ADDCONTSE00").take(4), columns = dlcHeader.take(4)))
            fail("no zRIF column")
        } catch (e: NpsFormatException) {
            assertEquals("Not a NoPayStation list: no \"zRIF\", \"Content ID\" column", e.message)
        }
    }
}
