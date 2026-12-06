package com.santiifm.milou.data.library

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * A PS Vita stub in `ROMs/psvita` is the catalog game whose title id it names, whatever the file is called (plan #26):
 * the owner's stubs from before (`GRAVITY RUSH.dpt`, `WipEout 2048.dpt`) count as owned, and no second stub is made.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryScannerVitaTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root).apply { consoles(VITA_CONSOLE) } }

    @After
    fun tearDown() = kit.close()

    private fun nameKeys(): Map<String, String> = runBlocking {
        kit.db.libraryDao().allEntries().filter { it.consoleId == VITA_CONSOLE }.associate { kit.rel(it.path) to it.nameKey }
    }

    @Test
    fun `a stub is filed under the catalog game of its title id, and by its name when the catalog has none`() {
        kit.vitaCatalog()
        kit.vitaCatalog("WipEout 2048 (USA).pkg", "PCSA00015", "UP9000-PCSA00015_00-WIPEOUT2048USA00")
        kit.file("psvita/GR.dpt").writeText("[vita_game_id] PCSA00011")
        kit.file("psvita/WipEout 2048.dpt").writeText("[vita_game_id] PCSA00015\n")
        kit.file("psvita/Unknown Game.dpt").writeText("[vita_game_id] PCSE99999")
        kit.file("psvita/Broken.dpt").writeText("not a stub")

        kit.scan(VITA_CONSOLE)

        assertEquals(
            mapOf(
                "psvita/GR.dpt" to "gravity rush (usa)",
                "psvita/WipEout 2048.dpt" to "wipeout 2048 (usa)",
                "psvita/Unknown Game.dpt" to "unknown game",
                "psvita/Broken.dpt" to "broken",
            ),
            nameKeys(),
        )
    }

    @Test
    fun `a stub scanned before its console's catalog came is filed by title id once the catalog is in`() {
        kit.consoles("nintendo_gameboy_advance")
        kit.file("psvita/P4G.dpt").writeText("[vita_game_id] PCSA00011")
        kit.scan(VITA_CONSOLE)
        kit.scan("nintendo_gameboy_advance")
        assertEquals(mapOf("psvita/P4G.dpt" to "p4g"), nameKeys())

        // The first start's scrape of the PS Vita catalog.
        kit.vitaCatalog()
        kit.file("gba/Later.gba").writeText("rom")
        runBlocking {
            kit.scanner.catalogChanged(VITA_CONSOLE)
            kit.scanner.catalogChanged("nintendo_gameboy_advance")
        }

        assertEquals(mapOf("psvita/P4G.dpt" to "gravity rush (usa)"), nameKeys())
        assertEquals(
            "every console is scanned again for its catalog (its games are filed by title too)",
            listOf("later"),
            runBlocking { kit.db.libraryDao().allEntries() }.filter { it.consoleId == "nintendo_gameboy_advance" }.map { it.nameKey },
        )
    }

    @Test
    fun `another console's files are filed by their names`() {
        kit.consoles("sony_playstation_portable")
        kit.file("psp/GR.iso").writeText("[vita_game_id] PCSA00011")
        kit.vitaCatalog()

        kit.scan("sony_playstation_portable")

        assertEquals(
            listOf("gr"),
            runBlocking { kit.db.libraryDao().allEntries() }.filter { it.consoleId == "sony_playstation_portable" }.map { it.nameKey },
        )
    }
}
