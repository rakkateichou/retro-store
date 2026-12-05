package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.stage.Scenes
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
