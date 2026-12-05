package com.santiifm.milou.store.meta

import android.content.ComponentName
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.MediaMeta
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The dev build's media index probe ([MediaProbeReceiver]): what it logs, and that only the dev build has it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaProbeTest {
    private val ensured = ArrayList<String>()
    private val asked = ArrayList<GameKey>()
    private val videos = ArrayList<String>()
    private var import: GameMetaImportEntity? = GameMetaImportEntity(
        "playstation_portable", "psp", "0123456789abcdef".repeat(4), 7L, "https://images.launchbox-app.com/", 2, 9L,
    )
    private val ridgeRacer = MediaMeta(
        GameKey("playstation_portable", "ridge racer"), 1001, listOf("Racing", "Sports"), 2004, "Namco", "Namco", 2,
        "Drift.", "Abcdefghijk", listOf("https://images.launchbox-app.com/a.jpg", "https://images.launchbox-app.com/b.jpg"),
        "https://images.launchbox-app.com/t.png", null,
    )

    private fun probe(title: String?, ensure: Boolean = true, meta: MediaMeta? = ridgeRacer) = runBlocking {
        MediaProbe.run(
            "playstation_portable", title,
            ensure = { ensured += it; ensure },
            games = { 3 },
            imported = { import },
            meta = { asked += it; meta?.takeIf { m -> m.key == it } },
            playable = { videos += it; true },
        )
    }

    @Test
    fun `it ensures the console and says how many of its games matched`() {
        assertEquals(
            listOf("playstation_portable: 2 of 3 games matched in psp.json.gz (sha256 0123456789ab)"),
            probe(null),
        )
        assertEquals(listOf("playstation_portable"), ensured)
        assertEquals("no title, no game asked about", emptyList<GameKey>(), asked)
    }

    @Test
    fun `without an index it says so and asks about no game`() {
        import = null
        val lines = probe("Ridge Racer", ensure = false)
        assertEquals(1, lines.size)
        assertTrue(lines.single(), lines.single().startsWith("playstation_portable: no media index"))
        assertEquals(emptyList<GameKey>(), asked)
    }

    @Test
    fun `a title is looked up by the store's key for it, and its video is checked`() {
        val lines = probe("Ridge Racer")
        assertEquals(listOf(GameKey("playstation_portable", "ridge racer")), asked)
        assertEquals(
            listOf(
                "\"Ridge Racer\": LaunchBox 1001, Racing/Sports, 2004, Namco / Namco, 2 players",
                "\"Ridge Racer\": 2 gameplay shots, title screen true, box false, overview 6 chars",
                "\"Ridge Racer\": first shot https://images.launchbox-app.com/a.jpg",
                "\"Ridge Racer\": video Abcdefghijk, playable",
            ),
            lines.drop(1),
        )
        assertEquals(listOf("Abcdefghijk"), videos)
    }

    @Test
    fun `a game without facts or a video says so`() {
        assertTrue(probe("Tetris").last().startsWith("\"Tetris\": no facts"))
        val lines = probe("Ridge Racer", meta = ridgeRacer.copy(videoId = null, shots = emptyList(), genres = emptyList()))
        assertEquals("\"Ridge Racer\": video none", lines.last())
        assertTrue(lines[1], lines[1].contains("no genre"))
        assertEquals(emptyList<String>(), videos)
    }

    @Test
    fun `the dev build has the probe, exported for adb, and the release's manifest doesn't`() {
        val context = RuntimeEnvironment.getApplication()
        val receiver = ComponentName(context.packageName, MediaProbeReceiver::class.java.name)
        assertTrue(context.packageManager.getReceiverInfo(receiver, 0).exported)
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("MediaProbeReceiver"))
        assertTrue(File("src/debug/AndroidManifest.xml").readText().contains(MediaProbeReceiver::class.java.name))
    }
}
