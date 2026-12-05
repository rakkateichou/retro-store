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
import java.io.File

/**
 * The playlist of a multi-disc game whose discs are several files each (bin/cue). With the flat disc layout each such
 * disc goes in a folder of its own (`psx/Game (USA) (Disc 1)/`), where the playlist used to look for no discs, so
 * those games got none (`removal` report, defect 11).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlatDiscPlaylistTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root) }

    @After
    fun tearDown() = kit.close()

    private fun installDisc(n: Int) {
        val name = "Game (USA) (Disc $n)"
        kit.install(kit.catalog(PSX, "$name.zip"), kit.zip("$name.zip", "$name.cue" to 100, "$name.bin" to 2_000))
    }

    private fun playlist(): List<String> = File(kit.roms, "psx/Game (USA).m3u").readLines()

    @Test
    fun `flat bin and cue discs get a playlist`() {
        kit.consoles(PSX)
        runBlocking { kit.settings.setDiscLayout("FLAT") }

        installDisc(1)
        installDisc(2)

        assertEquals(
            listOf("Game (USA) (Disc 1)/Game (USA) (Disc 1).cue", "Game (USA) (Disc 2)/Game (USA) (Disc 2).cue"),
            playlist(),
        )
    }

    @Test
    fun `discs in the game's folder still get theirs`() {
        kit.consoles(PSX)

        installDisc(1)
        installDisc(2)

        assertEquals(listOf("Game (USA)/Game (USA) (Disc 1).cue", "Game (USA)/Game (USA) (Disc 2).cue"), playlist())
    }

    private companion object {
        const val PSX = "sony_playstation"
    }
}
