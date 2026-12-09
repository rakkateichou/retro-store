package com.santiifm.milou.store.effects

import com.santiifm.milou.data.library.LibraryTestKit
import com.santiifm.milou.store.catalog.testCatalog
import com.santiifm.milou.store.catalog.GameCatalog
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameVersions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * What the store says the library has ([InstallFacts]), over the library's real installer, scanner and remover on a
 * case-insensitive disk like the Thor's: a version is installed when every disc of it is, by its installs or by the
 * files put in by hand, and is where its discs are.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InstallFactsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var kit: LibraryTestKit
    private lateinit var installs: InstallFacts
    private lateinit var catalog: GameCatalog

    @Before
    fun setUp() {
        kit = LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root)
        installs = InstallFacts(kit.db.libraryDao(), kit.db.consoleDao(), kit.locator, kit.settings, kit.fs)
        catalog = testCatalog(kit.db.storeGamesDao())
    }

    @After
    fun tearDown() = kit.close()

    /** What the store has of [title]: its versions, marked, and their facts. */
    private fun store(consoleId: String, title: String): Pair<GameVersions, GameFacts> = runBlocking {
        StoreGamesBuilder(kit.db.storeGamesDao()).rebuildStale()
        val versions = installs.mark(consoleId, catalog.versions(GameKey(consoleId, title.lowercase())))
        versions to installs.of(consoleId, versions)
    }

    private fun installed(consoleId: String, title: String): Map<String, String> = store(consoleId, title).second.installed

    /** Whether the catalog alone (a file named like the game) says the default version is in the library. */
    private fun byName(consoleId: String, title: String): Boolean = runBlocking {
        StoreGamesBuilder(kit.db.storeGamesDao()).rebuildStale()
        catalog.versions(GameKey(consoleId, title.lowercase())).default!!.inLibrary
    }

    private val ff7Discs by lazy { (1..3).map { kit.catalog(PSX, "Final Fantasy VII (USA) (Disc $it).zip") } }

    private fun installDisc(n: Int, vararg entries: Pair<String, Int>) {
        kit.install(ff7Discs[n - 1], kit.zip("Final Fantasy VII (USA) (Disc $n).zip", *entries))
    }

    private fun installChd(n: Int) = installDisc(n, "Final Fantasy VII (USA) (Disc $n).chd" to 64)

    @Test
    fun `a multi-disc game is installed once every disc is, in its game's folder`() {
        kit.consoles(PSX)
        ff7Discs
        installChd(1)
        var (versions, facts) = store(PSX, "Final Fantasy VII")
        assertTrue("its game folder is named like the version", byName(PSX, "Final Fantasy VII"))
        assertFalse("one disc of three", versions.default!!.inLibrary)
        assertEquals(setOf("Final Fantasy VII (USA) (Disc 1).zip"), versions.default!!.present)
        assertEquals("Get gets the other two", listOf(2, 3), GetPlan.files(versions, null).map { it.disc })
        assertEquals(emptyMap<String, String>(), facts.installed)
        assertEquals("the rest go to the game's folder", "ROMs/psx/Final Fantasy VII (USA)", facts.installsTo)

        installChd(2)
        assertTrue("two discs have a playlist", File(kit.roms, "psx/Final Fantasy VII (USA).m3u").isFile)
        assertEquals("two discs of three", emptyMap<String, String>(), installed(PSX, "Final Fantasy VII"))

        installChd(3)
        store(PSX, "Final Fantasy VII").let { versions = it.first; facts = it.second }
        assertTrue(versions.default!!.inLibrary)
        assertEquals(mapOf("Final Fantasy VII (USA)" to "ROMs/psx/Final Fantasy VII (USA)"), facts.installed)

        // Disc 2 deleted by hand: its install still has the playlist it wrote, which isn't the disc.
        assertTrue(File(kit.roms, "psx/Final Fantasy VII (USA)/Final Fantasy VII (USA) (Disc 2).chd").delete())
        assertTrue(kit.recorded(ff7Discs[1]).any { it.endsWith(".m3u") })
        assertEquals(emptyMap<String, String>(), installed(PSX, "Final Fantasy VII"))
    }

    @Test
    fun `discs extracted under names of their own are installed by their installs`() {
        kit.consoles(PSX)
        ff7Discs
        for (n in 1..2) installDisc(n, "FF7_D$n.cue" to 100, "FF7_D$n.bin" to 2_000)
        assertTrue(File(kit.roms, "psx/Final Fantasy VII (USA)/FF7_D1.cue").isFile)
        assertEquals(emptyMap<String, String>(), installed(PSX, "Final Fantasy VII"))

        installDisc(3, "FF7_D3.cue" to 100, "FF7_D3.bin" to 2_000)
        assertEquals(mapOf("Final Fantasy VII (USA)" to "ROMs/psx/Final Fantasy VII (USA)"), installed(PSX, "Final Fantasy VII"))
    }

    @Test
    fun `discs side by side (the flat layout) are at their playlist`() {
        kit.consoles(PSX)
        runBlocking { kit.settings.setDiscLayout("FLAT") }
        ff7Discs
        installChd(1)
        assertEquals("ROMs/psx", store(PSX, "Final Fantasy VII").second.installsTo)
        installChd(2)
        installChd(3)
        assertEquals(
            mapOf("Final Fantasy VII (USA)" to "ROMs/psx/Final Fantasy VII (USA).m3u"),
            installed(PSX, "Final Fantasy VII"),
        )
    }

    @Test
    fun `a playlist isn't the game, the discs put in by hand are`() {
        kit.consoles(PSX)
        ff7Discs
        kit.file("psx/Final Fantasy VII (USA).m3u")
        kit.file("psx/Final Fantasy VII (USA) (Disc 1).chd")
        kit.scan(PSX)
        assertTrue("the playlist is named like the version", byName(PSX, "Final Fantasy VII"))
        assertEquals(emptyMap<String, String>(), installed(PSX, "Final Fantasy VII"))

        kit.file("psx/Final Fantasy VII (USA) (Disc 2).chd")
        kit.file("psx/Final Fantasy VII (USA) (Disc 3).chd")
        kit.scan(PSX)
        assertEquals(
            mapOf("Final Fantasy VII (USA)" to "ROMs/psx/Final Fantasy VII (USA).m3u"),
            installed(PSX, "Final Fantasy VII"),
        )
    }

    @Test
    fun `games put in by hand count by their names, in a folder of any name`() {
        kit.consoles(GBA, PSX)
        kit.catalog(GBA, "Golden Sun (USA).zip")
        ff7Discs
        kit.file("gba/Golden Sun (USA).gba")
        for (n in 1..3) kit.file("psx/My rips/Final Fantasy VII (USA) (Disc $n).chd")
        kit.scan(GBA)
        kit.scan(PSX)

        assertEquals(mapOf("Golden Sun (USA)" to "ROMs/gba/Golden Sun (USA).gba"), installed(GBA, "Golden Sun"))
        assertEquals(mapOf("Final Fantasy VII (USA)" to "ROMs/psx/My rips"), installed(PSX, "Final Fantasy VII"))
    }

    @Test
    fun `another of a game's files the library has, a hack, is one of its versions and the one it shows`() {
        kit.consoles(GBA)
        kit.catalog(GBA, "Apotris (World) (v3.4.5) (Aftermarket) (Unl).zip")
        // The other two are RetroAchievements' files, as in the owner's catalog: behind "+2 other files".
        kit.catalog(GBA, "Apotris (Ultimate Remix Soundpack) (Tudd) (v1.1) (Aftermarket).zip", source = "RETROACHIEVEMENTS")
        kit.catalog(GBA, "Apotris (World) (v4.0.2) (Aftermarket).zip", source = "RETROACHIEVEMENTS")
        kit.file("gba/Apotris (Ultimate Remix Soundpack) (Tudd) (v1.1) (Aftermarket).gba")
        kit.scan(GBA)
        val key = "Apotris (Ultimate Remix Soundpack) (Tudd) (v1.1) (Aftermarket)"
        val (versions, facts) = store(GBA, "Apotris")
        val unmarked = runBlocking { catalog.versions(GameKey(GBA, "apotris")) }
        assertTrue("one of the other files in the catalog: ${unmarked.others.map { it.key }}", unmarked.others.any { it.key == key })
        val had = versions.versions.single { it.key == key }
        assertTrue(had.inLibrary)
        assertTrue("not behind the other files any more", versions.others.none { it.key == key })
        assertEquals(had.key, versions.shown?.key)
        assertEquals("ROMs/gba/$key.gba", facts.installed[had.key])
    }

    @Test
    fun `a removed game, or one deleted by hand, isn't installed any more`() {
        kit.consoles(PSX)
        val ape = kit.catalog(PSX, "Ape Escape (USA).zip")
        fun install() = kit.install(ape, kit.zip("Ape Escape (USA).zip", "Ape Escape (USA).cue" to 100, "Ape Escape (USA) (Track 1).bin" to 2_000))
        install()
        assertEquals(mapOf("Ape Escape (USA)" to "ROMs/psx/Ape Escape (USA)"), installed(PSX, "Ape Escape"))

        kit.remove(kit.titleOf(ape))
        assertEquals(emptyMap<String, String>(), installed(PSX, "Ape Escape"))

        install()
        File(kit.roms, "psx/Ape Escape (USA)").deleteRecursively()
        assertEquals("before the next scan too", emptyMap<String, String>(), installed(PSX, "Ape Escape"))
    }

    @Test
    fun `a rom pack is in its console's download folder`() {
        kit.consoles(PACKS)
        val pack = kit.catalog(PACKS, "Pack (USA).zip")
        kit.install(pack, kit.zip("Pack (USA).zip", "a.gba" to 8))
        val folder = kit.locator.fallbackDir(PACKS)
        assertTrue(File(folder, "Pack (USA).zip").isFile)
        val facts = store(PACKS, "Pack").second
        assertEquals(folder.invariantSeparatorsPath, facts.installsTo)
        assertEquals(mapOf("Pack (USA)" to File(folder, "Pack (USA).zip").invariantSeparatorsPath), facts.installed)
    }

    @Test
    fun `a PS Vita game installs into the emulator, not the library`() {
        kit.consoles(VITA)
        kit.catalog(VITA, "Gravity Rush (USA).pkg")
        assertNull(store(VITA, "Gravity Rush").second.installsTo)
    }

    @Test
    fun `with library install off nothing installs into the library, and what it has is still there`() {
        kit.consoles(PSX, PACKS)
        val ape = kit.catalog(PSX, "Ape Escape (USA).zip")
        kit.catalog(PSX, "Crash Bandicoot (USA).zip")
        kit.catalog(PACKS, "Pack (USA).zip")
        kit.install(ape, kit.zip("Ape Escape (USA).zip", "Ape Escape (USA).cue" to 100, "Ape Escape (USA) (Track 1).bin" to 2_000))
        assertEquals("ROMs/psx", runBlocking { installs.consoleFolder(PSX) })

        // Downloads then go to the download folder the owner picked (DownloadService), not ROMs/psx or Download/Milou.
        runBlocking { kit.settings.setLibraryMode(false) }
        val facts = store(PSX, "Crash Bandicoot").second
        assertNull(facts.installsTo)
        assertEquals(emptyMap<String, String>(), facts.installsToOf)
        assertNull("nor a rom pack's", store(PACKS, "Pack").second.installsTo)
        assertNull(runBlocking { installs.consoleFolder(PSX) })
        assertNull(runBlocking { installs.consoleFolder(PACKS) })
        assertEquals(mapOf("Ape Escape (USA)" to "ROMs/psx/Ape Escape (USA)"), installed(PSX, "Ape Escape"))
    }

    private companion object {
        const val PSX = "sony_playstation"
        const val GBA = "nintendo_gameboy_advance"
        const val VITA = "sony_playstation_vita"
        const val PACKS = "x_proper_romsets"
    }
}
