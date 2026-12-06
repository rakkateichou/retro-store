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
 * A game the owner named their own way is the catalog game of its title: the PlayStation `Metal Gear Solid (Disc 1)
 * (v1.1)` folder is Redump's `Metal Gear Solid (USA) (Disc 1) (Rev 1)`, the Switch `Super Mario Odyssey [NSP]` the set's
 * `Super Mario Odyssey`. They were library-only files with no cover.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryScannerTitleTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root).apply { consoles(PSX, SWITCH) } }

    @After
    fun tearDown() = kit.close()

    private fun nameKeys(consoleId: String): Map<String, String> = runBlocking {
        kit.db.libraryDao().allEntries().filter { it.consoleId == consoleId }.associate { kit.rel(it.path) to it.nameKey }
    }

    private fun mgsCatalog() {
        listOf(
            "Metal Gear Solid (USA) (Disc 1).bin", "Metal Gear Solid (USA) (Disc 2).bin",
            "Metal Gear Solid (USA) (Disc 1) (Rev 1).bin", "Metal Gear Solid (USA) (Disc 2) (Rev 1).bin",
            "Metal Gear Solid (Europe) (Disc 1).bin", "Crash Bandicoot (USA).bin",
        ).forEach { kit.catalog(PSX, it) }
    }

    @Test
    fun `a game named its own way is filed under the catalog file of its title, one the catalog names stays, one it lacks too`() {
        mgsCatalog()
        kit.catalog(SWITCH, "Super Mario Odyssey.nsp")
        kit.file("psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).bin")
        kit.file("psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).cue")
        kit.file("psx/Crash Bandicoot (USA).bin")
        kit.file("psx/My Homebrew.bin")
        kit.file("switch/Super Mario Odyssey [NSP]/Super Mario Odyssey [0100000000010000][v0].nsp")

        kit.scan(PSX)
        kit.scan(SWITCH)

        val mgs = "metal gear solid (usa) (disc 1) (rev 1)"
        assertEquals(
            mapOf(
                "psx/Metal Gear Solid (Disc 1) (v1.1)" to mgs,
                "psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).bin" to mgs,
                "psx/Metal Gear Solid (Disc 1) (v1.1)/Metal Gear Solid (Disc 1) (v1.1).cue" to mgs,
                "psx/Crash Bandicoot (USA).bin" to "crash bandicoot (usa)",
                "psx/My Homebrew.bin" to "my homebrew",
            ),
            nameKeys(PSX),
        )
        assertEquals(setOf("super mario odyssey"), nameKeys(SWITCH).values.toSet())
    }

    @Test
    fun `a game scanned before its console's catalog came is filed by title once the catalog is in`() {
        kit.file("psx/Metal Gear Solid (Disc 1) (v1.1).bin")
        kit.scan(PSX)
        assertEquals(mapOf("psx/Metal Gear Solid (Disc 1) (v1.1).bin" to "metal gear solid (disc 1) (v1.1)"), nameKeys(PSX))

        // The first start's scrape of the PlayStation catalog.
        mgsCatalog()
        runBlocking { kit.scanner.catalogChanged(PSX) }

        assertEquals(mapOf("psx/Metal Gear Solid (Disc 1) (v1.1).bin" to "metal gear solid (usa) (disc 1) (rev 1)"), nameKeys(PSX))
    }

    private companion object {
        const val PSX = "sony_playstation"
        const val SWITCH = "nintendo_switch"
    }
}
