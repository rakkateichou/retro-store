package com.santiifm.milou.store.stage3d.turntable

import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.ObjState
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.kit.BackFacts
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the turntable's object is and prints (plan #22): the kit's object for the console, the back with what is known. */
class TurntableGameTest {
    private val loco = StoreFixtures.game(StoreFixtures.PSP, "LocoRoco", size = 180_000_000L)
    private val item = StoreItem.OfGame(loco)

    @Test
    fun `the back prints the media index's facts, the regions and the size, and nothing that isn't known`() {
        val bare = TurntableGame.of(StoreData(), item, ActionState.Get(loco.defaultSize))
        assertEquals(BackFacts("LocoRoco", region = "USA", sizeBytes = 180_000_000L), bare.facts)
        assertEquals(KitFormats.PSP, bare.format)

        val meta = GameMeta(genre = "Platform", year = "2006-05-12", developer = "Japan Studio", publisher = " ", description = "Tilt the world.")
        val known = TurntableGame.of(StoreData(meta = mapOf(loco.key to meta)), item, ActionState.Installed)
        assertEquals(
            BackFacts("LocoRoco", genre = "Platform", year = 2006, developer = "Japan Studio", description = "Tilt the world.", region = "USA", sizeBytes = 180_000_000L),
            known.facts,
        )
    }

    @Test
    fun `a library file is its console's object, its size its own`() {
        val file = StoreItem.OfFile(StoreFixtures.apotris())
        val g = TurntableGame.of(StoreData(), file, ActionState.Installed)
        assertEquals(KitFormats.GBA, g.format)
        assertEquals(BackFacts("Apotris", sizeBytes = 600_000L), g.facts)
        assertEquals("Apotris", g.coverName)
    }

    @Test
    fun `the download shows on the object, standing on the platter as on a shelf`() {
        val down = TurntableGame.of(StoreData(), item, ActionState.Progress(0.4f, 40, 100, installing = false))
        assertEquals(0.4f, down.progress)
        val look = down.look(90f)
        assertEquals(ObjState.SHELF, look.state)
        assertEquals(90f, look.turn)
        assertEquals(0.4f, look.progress)
        val queued = TurntableGame.of(StoreData(), item, ActionState.Queued(2))
        assertTrue(queued.queued)
        assertNull(queued.progress)
        assertFalse(TurntableGame.of(StoreData(), item, ActionState.Installed).look(0f).queued)
    }

    @Test
    fun `the prints are the big tier, every side at once, the back keyed by its facts`() {
        val g = TurntableGame.of(StoreData(), item, ActionState.Get(1))
        val keys = TurntablePrints.keys(g)
        // The game's own prints at the big tier (the kit's shared hinge and shadow have one size).
        assertTrue(keys.filter { it.gameId.startsWith(g.id) }.all { it.tier == TurntablePrints.TIER })
        assertEquals(
            ObjectPrints.keys(g.id, g.format, 1, full = true).map { it.kind },
            keys.map { it.kind },
        )
        // The front and the rest are the game's own (shared with its other big objects), the back is its facts'.
        val shared = ObjectPrints.keys(g.id, g.format, 1, full = true).filter { it.kind != PrintKind.BACK }
        assertEquals(shared, keys.filter { it.kind != PrintKind.BACK })
        assertEquals(listOf(TurntablePrints.back(g)), keys.filter { it.kind == PrintKind.BACK })
        assertTrue(TurntablePrints.keys(g, full = false).none { it.kind == PrintKind.BACK })

        val same = TurntableGame.of(StoreData(), item, ActionState.Installed)
        assertEquals("the same facts, the same back", TurntablePrints.back(g), TurntablePrints.back(same))
        val described = g.copy(facts = g.facts.copy(description = "Tilt the world."))
        assertNotEquals("new facts draw a new back", TurntablePrints.back(g), TurntablePrints.back(described))
    }
}
