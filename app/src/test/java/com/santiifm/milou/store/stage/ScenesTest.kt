package com.santiifm.milou.store.stage

import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreConsole
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.StoreFixtures
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreReducer
import com.santiifm.milou.store.state.StoreState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenesTest {
    private val library = listOf("Patapon", "LocoRoco", "Daxter").map { StoreFixtures.game(StoreFixtures.PSP, it, owned = true) }

    @Test
    fun `going back restores earlier recommendations including repeated visits beyond the display limit`() {
        val visits = (library + library).map { StoreItem.OfGame(it) }
        var state = state()
        for (item in visits) state = StoreReducer.open(state, item).state
        for (depth in visits.lastIndex downTo 0) {
            val scene = Scenes.of(state)
            assertEquals(depth, scene.pageDepth)
            assertEquals(visits[depth].id, scene.page?.id)
            assertEquals(visits.take(depth).takeLast(StageScene.VISIBLE_PREDECESSORS).map { it.id }, scene.pageTrail.map { it.id })
            state = StoreReducer.reduce(state, StoreInput.Press(Button.B)).state
        }
        assertTrue(Scenes.of(state).pageTrail.isEmpty())
    }

    private fun store(): StageScene = Scenes.of(state())

    private fun state(): StoreState {
        val shelves = StoreFixtures.shelves + listOf(
            StoreFixtures.shelf(ShelfKind.LIBRARY, "In your library", null, "Patapon", "LocoRoco"),
            StoreFixtures.shelf(ShelfKind.ACHIEVEMENTS, "With achievements", null, "Daxter", "Lumines"),
            StoreFixtures.shelf(ShelfKind.CONSOLE, "Game Boy Advance", StoreFixtures.GBA, "Metroid Fusion"),
        )
        val s = StoreReducer.reduce(
            StoreState(),
            StoreInput.CatalogLoaded(
                StoreFixtures.featured, shelves,
                listOf(
                    StoreConsole(StoreFixtures.PSP, "PlayStation Portable", "PSP", 1_843),
                    StoreConsole(StoreFixtures.SNES, "Super Nintendo", "SNES", 3_512),
                    StoreConsole(StoreFixtures.PSX, "PlayStation", "PS1", 4_000),
                ),
                library, listOf(StoreFixtures.apotris()),
            ),
        ).state
        return s
    }

    private fun count(title: String) = store().rows.single { it.title == title }.count

    @Test
    fun `a console's shelf counts the console's games, not the few it shows`() {
        assertEquals(12, store().rows.single { it.title == "PlayStation Portable" }.objects.size)
        assertEquals(1_843, count("PlayStation Portable"))
        assertEquals(3_512, count("Super Nintendo"))
    }

    @Test
    fun `the library's shelf counts everything in the library`() {
        assertEquals("three games and Apotris", 4, count("In your library"))
    }

    @Test
    fun `a shelf whose total isn't known has no number`() {
        assertNull(count("With achievements"))
        assertNull("the consoles aren't loaded with it", count("Game Boy Advance"))
    }

    @Test
    fun `the featured shelf counts its games`() {
        assertEquals(5, count("Featured"))
    }

    @Test
    fun `a console's cubby holds the first games of its shelf, none without one`() {
        val search = StoreReducer.reduce(state(), StoreInput.Tap(com.santiifm.milou.store.state.TapTarget.Search)).state
        val tiles = Scenes.of(search).tiles!!.tiles
        assertEquals(listOf("PSP Game 1", "PSP Game 2", "PSP Game 3"), tiles.single { it.consoleId == StoreFixtures.PSP }.objects.map { it.item.parts.full })
        assertEquals(3, tiles.single { it.consoleId == StoreFixtures.SNES }.objects.size)
        assertEquals(emptyList<SceneObject>(), tiles.single { it.consoleId == StoreFixtures.PSX }.objects)
    }

    @Test
    fun `the settings page and a game's media viewer cover the stage, nothing else does`() {
        var t = 1_000L
        fun StoreState.press(b: Button) = StoreReducer.reduce(this, StoreInput.Press(b, atMs = ++t * 400)).state
        val shelves = StoreFixtures.loaded()
        assertFalse(Scenes.of(shelves).covered)
        val settings = shelves.press(Button.START)
        assertTrue(Scenes.of(settings).covered)
        assertFalse(Scenes.of(settings.press(Button.START)).covered)
        // A game's page and its media strip leave the room in sight around the page; the viewer covers it all.
        val opened = shelves.press(Button.A)
        val page = StoreReducer.reduce(opened, MediaInput.Loaded(opened.gamePage!!.item.gameKey!!, GameMedia(shots = listOf("https://x/1.png")))).state
        val strip = page.press(Button.DOWN)
        assertFalse(Scenes.of(page).covered)
        assertFalse(Scenes.of(strip).covered)
        val viewer = strip.press(Button.A)
        assertTrue(Scenes.of(viewer).covered)
        assertFalse("closed, the page is seen again", Scenes.of(viewer.press(Button.B)).covered)
    }
}
