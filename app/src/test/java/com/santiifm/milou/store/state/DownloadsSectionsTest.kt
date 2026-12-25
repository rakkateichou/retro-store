package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.stage.PlanDiff
import com.santiifm.milou.store.stage3d.stage.ShelfPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsSectionsTest {
    private fun dl(title: String, phase: DownloadPhase, position: Int = 0) = GameDownload(
        key = GameKey(StoreFixtures.PSP, title.lowercase()), name = "$title (USA)", phase = phase,
        progress = if (phase == DownloadPhase.DONE) 1f else 0.25f, doneBytes = 250_000_000L, totalBytes = 1_000_000_000L,
        position = position, speed = 0f, files = emptyList(),
    )

    private val list = listOf(
        dl("LocoRoco", DownloadPhase.DOWNLOADING),
        dl("Patapon", DownloadPhase.QUEUED, position = 2),
        dl("Daxter", DownloadPhase.QUEUED, position = 1),
        dl("Lumines", DownloadPhase.FAILED),
        dl("WipEout Pure", DownloadPhase.DONE),
    )

    @Test
    fun `queued games go to Up next in line order, with their place`() {
        val rows = DownloadSections.of(list)
        assertEquals(listOf("Downloading", "Up next", "Didn't finish", "Finished"), rows.map { it.title })
        val next = rows.single { it.key == DownloadSections.NEXT }
        assertEquals(listOf("Daxter", "Patapon"), next.items.map { it.parts.title })
        var s = StoreReducer.reduce(StoreState(), StoreInput.DownloadsChanged(list)).state
        s = s.copy(tab = Tab.DOWNLOADS)
        val captions = Scenes.of(s).rows.single { it.key == DownloadSections.NEXT }.objects.map { it.caption }
        assertEquals(listOf("#1 in line · 1.00 GB", "#2 in line · 1.00 GB"), captions)
    }

    @Test
    fun `the conveyor stays in the room with nothing on it`() {
        val planner = ShelfPlanner()
        val loaded = StoreState().let { it.copy(tab = Tab.DOWNLOADS, data = it.data.copy(loaded = true)) }
        val empty = planner.plan(Scenes.of(loaded))
        val belt = empty.rows.single()
        assertEquals("No downloads", empty.empty)
        assertEquals(SceneLayout.DOWNLOAD_LINE, belt.line, 0f)
        assertEquals(0, belt.objects.size)
        val busy = planner.plan(Scenes.of(StoreReducer.reduce(loaded, StoreInput.DownloadsChanged(list)).state))
        assertEquals("the same conveyor, a game on it", belt.key, busy.rows.single().key)
        assertEquals(1, busy.rows.single().objects.size)
    }

    @Test
    fun `a finishing game keeps its centered case while the next download starts`() {
        val planner = ShelfPlanner()
        val initial = StoreReducer.reduce(StoreState(), StoreInput.DownloadsChanged(list)).state.copy(tab = Tab.DOWNLOADS)
        val before = planner.plan(Scenes.of(initial))
        val moved = list.map { when (it.key.titleKey) {
            "locoroco" -> it.copy(phase = DownloadPhase.DONE, progress = 1f)
            "daxter" -> it.copy(phase = DownloadPhase.DOWNLOADING)
            else -> it
        } }
        val finished = StoreReducer.reduce(initial, StoreInput.DownloadsChanged(moved)).state
        val after = planner.plan(Scenes.of(finished))
        assertEquals("LocoRoco", StoreReducer.current(finished)?.parts?.title)
        val open = before.rows.single().objects.single()
        val closed = after.rows.single().objects.single()
        assertEquals(ObjState.OPEN, open.look.state)
        assertEquals(ObjState.SHELF, closed.look.state)
        assertEquals(SceneLayout.W / 2, closed.x + closed.w / 2, .001f)
        val diff = PlanDiff.of(before, after)
        assertTrue(diff.rowsRemoved.isEmpty() && diff.rowsAdded.isEmpty())
        assertTrue(diff.objectsRemoved.isEmpty() && diff.objectsAdded.isEmpty())
        assertEquals(1, diff.looksChanged.size)
    }

    @Test
    fun `no section is shown empty`() {
        val rows = DownloadSections.of(listOf(dl("LocoRoco", DownloadPhase.DONE)))
        assertEquals(listOf("Finished"), rows.map { it.title })
    }

    @Test
    fun `X cancels the download under the cursor, and only one under way`() {
        var s = StoreReducer.reduce(StoreState(), StoreInput.DownloadsChanged(list)).state
        s = s.copy(tab = Tab.DOWNLOADS)
        var r = StoreReducer.reduce(s, StoreInput.Press(Button.X))
        assertEquals(listOf<Effect>(Effect.Cancel(GameKey(StoreFixtures.PSP, "locoroco"))), r.effects)
        s = StoreReducer.reduce(r.state, StoreInput.Press(Button.DOWN)).state // Up next: Daxter
        r = StoreReducer.reduce(s, StoreInput.Press(Button.X))
        assertEquals(listOf<Effect>(Effect.Cancel(GameKey(StoreFixtures.PSP, "daxter"))), r.effects)
        s = StoreReducer.reduce(r.state, StoreInput.Press(Button.DOWN)).state
        s = StoreReducer.reduce(s, StoreInput.Press(Button.DOWN)).state // Finished
        r = StoreReducer.reduce(s, StoreInput.Press(Button.X))
        assertTrue("a finished download has nothing to cancel", r.effects.none { it is Effect.Cancel })
    }

    @Test
    fun `the cursor stays on its game as the list moves`() {
        var s = StoreReducer.reduce(StoreState(), StoreInput.DownloadsChanged(list)).state.copy(tab = Tab.DOWNLOADS)
        s = StoreReducer.reduce(s, StoreInput.Press(Button.DOWN)).state
        s = StoreReducer.reduce(s, StoreInput.Press(Button.RIGHT)).state
        assertEquals("Patapon", StoreReducer.current(s)?.parts?.title)
        // Daxter starts: Patapon is first in line now.
        val moved = listOf(dl("Daxter", DownloadPhase.DOWNLOADING), dl("Patapon", DownloadPhase.QUEUED, position = 1))
        s = StoreReducer.reduce(s, StoreInput.DownloadsChanged(moved)).state
        assertEquals("Patapon", StoreReducer.current(s)?.parts?.title)
    }
}
