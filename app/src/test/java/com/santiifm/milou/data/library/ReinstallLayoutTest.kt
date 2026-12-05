package com.santiifm.milou.data.library

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * "Download again" in another layout (the keep-zip setting changed): the earlier install's files that the new one
 * didn't write go, so the library doesn't keep both, and the record lists only what is there now.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReinstallLayoutTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root) }

    @After
    fun tearDown() = kit.close()

    @Test
    fun `a zip, then the extracted gba, and the zip goes at the reinstall`() {
        kit.consoles(GBA)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))
        assertEquals(listOf("gba/Game (USA).zip"), kit.recorded(game))

        runBlocking { kit.settings.setKeepZip(false) }
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))

        assertFalse("the zip of the first install", File(kit.roms, "gba/Game (USA).zip").exists())
        assertEquals(32L, File(kit.roms, "gba/Game (USA).gba").length())
        assertEquals(listOf("gba/Game (USA).gba"), kit.recorded(game))
        assertEquals(
            "and the library has only the new file",
            listOf("Game (USA).gba"),
            runBlocking { kit.db.libraryDao().entriesFor(GBA, "game (usa)").map { File(it.path).name } },
        )
    }

    @Test
    fun `what was there before the first install stays at the reinstall`() {
        kit.consoles(GBA)
        val owners = kit.file("gba/Game (USA).zip", size = 64)
        val game = kit.catalog(GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))
        assertEquals(listOf("gba/Game (USA).zip (preexisting)"), kit.recorded(game))

        runBlocking { kit.settings.setKeepZip(false) }
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))

        assertTrue(owners.exists())
        assertEquals(listOf("gba/Game (USA).gba"), kit.recorded(game))
    }

    @Test
    fun `a file another install also claims stays at the reinstall`() {
        kit.consoles(GBA, MY_GBA)
        runBlocking { kit.settings.setPlatformOverride(MY_GBA, "gba") }
        val game = kit.catalog(GBA, "Game (USA).zip")
        val other = kit.catalog(MY_GBA, "Game (USA).zip")
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))
        kit.install(other, kit.zip("Game (USA).zip", "game.gba" to 32))

        runBlocking { kit.settings.setKeepZip(false) }
        kit.install(game, kit.zip("Game (USA).zip", "game.gba" to 32))

        assertTrue("the other console's install still has it", File(kit.roms, "gba/Game (USA).zip").exists())
        assertEquals(listOf("gba/Game (USA).gba"), kit.recorded(game))
    }

    private companion object {
        const val GBA = "nintendo_gameboy_advance"
        const val MY_GBA = "me_my_gba"
    }
}
