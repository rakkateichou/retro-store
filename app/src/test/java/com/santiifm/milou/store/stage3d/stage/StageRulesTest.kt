package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage3d.FrameClock
import com.santiifm.milou.store.stage3d.FrameScheduler
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 3D stage's rules that need no Filament: what a page covers, when the screen is held, which scenes are applied. */
class StageRulesTest {
    @Test
    fun `a page covers the room, not a world, and a tab changed under it shows again when the page closes`() {
        val room = RoomCover()
        room.switchTo("store")
        assertTrue(room.cover(true)) // a game page over the Store tab
        assertFalse(room.shows("store"))

        room.switchTo("library") // R1 under the page
        assertFalse("covered too, while the page is open", room.shows("library"))
        assertTrue(room.cover(false)) // the page closes
        assertTrue(room.shows("library"))

        room.switchTo("store") // back to the tab the page was opened on
        assertTrue("its shelves show, not an empty screen", room.shows("store"))
        assertTrue("the next page covers it again", room.cover(true))
        assertFalse(room.cover(true))
    }

    private class Vsync : FrameScheduler {
        var callback: ((Long) -> Unit)? = null
        private var now = 0L
        override fun post(callback: (frameTimeNanos: Long) -> Unit) { this.callback = callback }
        override fun cancel() { callback = null }
        fun tick(): Boolean {
            val cb = callback ?: return false
            callback = null
            now += 16_666_667L
            cb(now)
            return true
        }
    }

    /** A case spinning for its download: moving for ever. */
    private class Spinning : FrameClock.Screen {
        var advances = 0
        override fun advance(frameTimeNanos: Long): Boolean { advances++; return true }
        override fun draw(frameTimeNanos: Long) = true
    }

    @Test
    fun `a stopped store holds the top screen, a spinning case and all, until it starts again`() {
        val vsync = Vsync()
        val clock = FrameClock(vsync)
        val screen = Spinning()
        clock.add(screen)
        val hold = StageHold().apply { attach { clock.hold(screen, it) } }
        repeat(3) { vsync.tick() }
        assertTrue("it moves: a tick every vsync", clock.pending)

        hold.started = false // Home, or the screen off
        vsync.tick() // the tick already asked for
        val advanced = screen.advances
        assertFalse("no more ticks", clock.pending)
        assertFalse(vsync.tick())
        assertEquals(advanced, screen.advances)

        hold.started = true
        assertTrue(clock.pending)
        vsync.tick()
        assertEquals(advanced + 1, screen.advances)

        // Covered (the settings, the media viewer) is held too, started or not.
        hold.covered = true
        hold.started = false
        hold.started = true
        assertTrue(hold.held)
        vsync.tick()
        assertFalse(clock.pending)
    }

    @Test
    fun `a state that changes nothing the stage shows applies nothing, and draws nothing`() {
        val gate = SceneGate()
        val store = StoreFixtures.loaded()
        assertTrue(gate.admits(Scenes.of(store), MotionMode.FULL))

        // A download's progress, of a game on no shelf in view.
        val elsewhere = GameDownload(
            key = GameKey(StoreFixtures.PSP, "a game on no shelf"), name = "A Game On No Shelf (USA)", phase = DownloadPhase.DOWNLOADING,
            progress = 0.25f, doneBytes = 250L, totalBytes = 1_000L, position = 0, speed = 1f, files = emptyList(),
        )
        var s = StoreReducer.reduce(store, StoreInput.DownloadsChanged(listOf(elsewhere))).state
        assertFalse(gate.admits(Scenes.of(s), MotionMode.FULL))
        s = StoreReducer.reduce(s, StoreInput.DownloadsChanged(listOf(elsewhere.copy(progress = 0.5f, doneBytes = 500L)))).state
        assertFalse(gate.admits(Scenes.of(s), MotionMode.FULL))

        // A move, a mode change, a new room: applied.
        s = StoreReducer.reduce(s, StoreInput.Press(Button.RIGHT, atMs = 10_000)).state
        assertTrue(gate.admits(Scenes.of(s), MotionMode.FULL))
        assertTrue(gate.admits(Scenes.of(s), MotionMode.REDUCED))
        gate.reset()
        assertTrue(gate.admits(Scenes.of(s), MotionMode.REDUCED))
    }
}
