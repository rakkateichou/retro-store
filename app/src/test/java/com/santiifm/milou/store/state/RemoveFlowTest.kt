package com.santiifm.milou.store.state

import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.store.catalog.CatalogFixtures
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.ui.top.GamePageModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Removing from the store (#24): where Remove is, the confirmation as the store's state, and what comes after. */
class RemoveFlowTest {
    private val PSP = StoreFixtures.PSP
    private val dante = StoreFixtures.game(PSP, "Dante's Inferno", owned = true)
    private val patapon = StoreFixtures.game(PSP, "Patapon", owned = true)
    private val loco = StoreFixtures.game(PSP, "LocoRoco")
    private val apotris = StoreFixtures.apotris()
    private val danteScope = RemovalScope.Title(PSP, "Dante's Inferno")

    private fun versions(title: String, installed: Boolean): GameVersions {
        val grouped = VersionGrouper.group(listOf(CatalogFixtures.file("$title (USA).zip", 1_000, consoleId = PSP)))
        return if (!installed) grouped
        else grouped.copy(versions = grouped.versions.map { v -> v.copy(inLibrary = true, present = v.discs.map { it.fileName }.toSet()) })
    }

    /** The store with Dante's Inferno and Patapon in the library, and Apotris as a library file. */
    private fun store(): StoreState = StoreReducer.reduce(
        StoreState(),
        StoreInput.CatalogLoaded(
            featured = StoreFixtures.featured,
            shelves = StoreFixtures.shelves + StoreFixtures.shelf(ShelfKind.CONSOLE, "PSP", PSP, "LocoRoco"),
            consoles = emptyList(),
            libraryGames = listOf(dante, patapon),
            libraryFiles = listOf(apotris),
        ),
    ).state

    private fun StoreState.with(game: Game, installed: Boolean) =
        StoreReducer.reduce(this, StoreInput.VersionsLoaded(game.key, versions(game.title, installed), null)).state

    /** [game]'s page over the store, its versions loaded. */
    private fun page(game: Game, installed: Boolean): StoreState =
        StoreReducer.open(store(), StoreItem.OfGame(game)).state.with(game, installed)

    private fun StoreState.press(b: Button) = StoreReducer.reduce(this, StoreInput.Press(b))
    private fun StoreState.go(vararg b: Button) = b.fold(this) { s, x -> s.press(x).state }
    private fun StoreState.input(i: StoreInput) = StoreReducer.reduce(this, i)

    private val StoreState.page get() = top as Page.GamePage

    /** The Library tab, the cursor on [consoleId]'s shelf. */
    private fun StoreState.library(consoleId: String): StoreState {
        val s = go(Button.R1)
        val row = s.data.libraryRows.indexOfFirst { it.consoleId == consoleId }
        return s.copy(library = s.library.copy(row = row, rowKey = s.data.libraryRows[row].key))
    }

    /** The confirmation of [scope], planned. */
    private fun StoreState.planned(scope: RemovalScope = danteScope, changed: Boolean = false): StoreState {
        val plan = RemoveFixtures.plan(scope)
        return input(RemoveInput.Planned(scope, plan, RemoveFixtures.summary(plan), changed)).state
    }

    @Test
    fun `Remove is one press right of an installed game's action, never where the cursor starts`() {
        var s = page(dante, installed = true)
        assertFalse("the cursor starts on the action", s.page.onRemove)
        assertTrue(GamePageModel.of(s, s.page).removable)
        s = s.go(Button.RIGHT)
        assertTrue(s.page.onRemove)
        assertTrue(GamePageModel.of(s, s.page).onRemove)
        s = s.go(Button.RIGHT)
        assertTrue("nothing further right", s.page.onRemove)
        s = s.go(Button.LEFT)
        assertFalse(s.page.onRemove)

        val get = page(loco, installed = false)
        assertFalse(GamePageModel.of(get, get.page).removable)
        assertFalse("nothing to remove: Right goes nowhere", get.go(Button.RIGHT).page.onRemove)
    }

    @Test
    fun `Down from Remove goes onto the media strip, which takes the ring from Remove, and Up goes back to Remove`() {
        val media = GameMedia("pFKpyScxv0k", listOf("https://images.launchbox-app.com/shot1.png"), null)
        var s = page(dante, installed = true).input(MediaInput.Loaded(dante.key, media)).state.go(Button.RIGHT)
        assertTrue(GamePageModel.of(s, s.page).onRemove)
        s = s.go(Button.DOWN)
        assertEquals(0, s.page.media.tile)
        val strip = GamePageModel.of(s, s.page)
        assertFalse("the strip has the cursor, not Remove", strip.onRemove)
        assertFalse("nor the action", strip.actionFocused)
        assertEquals(0, strip.strip!!.focused)
        s = s.go(Button.UP)
        assertTrue("back on Remove", GamePageModel.of(s, s.page).onRemove)
    }

    @Test
    fun `A on Remove asks, with the plan on its way, Keep is where the cursor starts, and A on it keeps`() {
        val r = page(dante, installed = true).go(Button.RIGHT).press(Button.A)
        assertEquals(listOf<Effect>(RemoveEffect.Plan(danteScope)), r.effects)
        assertEquals(danteScope, r.state.remove!!.scope)
        assertTrue("planning: nothing to confirm yet", RemoveCardModel.of(r.state.remove!!).planning)

        var s = r.state.planned()
        val ask = s.remove!!
        assertFalse("Keep is where the cursor starts", ask.onRemove)
        assertTrue(ask.canRemove)
        val keep = s.press(Button.A)
        assertNull("A on Keep keeps", keep.state.remove)
        assertTrue(keep.effects.none { it is RemoveEffect.Remove })
        assertTrue("the page is where it was", keep.state.top is Page.GamePage)
    }

    @Test
    fun `B keeps, also with the cursor on Remove, and nothing else gets a button while it shows`() {
        var s = page(dante, installed = true).go(Button.RIGHT, Button.A).planned().go(Button.RIGHT)
        assertTrue(s.remove!!.onRemove)
        for (b in listOf(Button.L1, Button.R1, Button.Y, Button.X, Button.UP, Button.DOWN, Button.START, Button.SELECT)) {
            val r = s.press(b)
            assertEquals("$b", s.copy(fast = r.state.fast, lastMoveAt = r.state.lastMoveAt), r.state)
            assertTrue("$b", r.effects.isEmpty())
        }
        val tab = s.input(StoreInput.Tap(TapTarget.TabTarget(Tab.DOWNLOADS)))
        assertEquals("a tap elsewhere does nothing", s, tab.state)
        val b = s.press(Button.B)
        assertNull(b.state.remove)
        assertTrue(b.effects.none { it is RemoveEffect.Remove })
        assertEquals(1, b.state.stack.size)
    }

    @Test
    fun `Remove removes the plan shown, once, and afterwards the cursor is on Get`() {
        var s = page(dante, installed = true).go(Button.RIGHT, Button.A).planned()
        val plan = s.remove!!.plan!!
        s = s.go(Button.RIGHT)
        val r = s.press(Button.A)
        assertEquals(listOf<Effect>(RemoveEffect.Remove(danteScope, plan)), r.effects)
        s = r.state
        assertTrue(s.remove!!.busy)
        assertTrue("under way: A again does nothing", s.press(Button.A).effects.isEmpty())

        s = s.input(RemoveInput.Finished(danteScope)).state
        assertNull("no Removed label: the card goes", s.remove)
        assertFalse("the cursor is on the action", s.page.onRemove)
        // The library's change reaches the page: Get, and nothing to remove.
        s = s.with(dante, installed = false)
        val m = GamePageModel.of(s, s.page)
        assertTrue(m.action is ActionState.Get)
        assertFalse(m.removable)
        assertFalse(m.onRemove)
    }

    @Test
    fun `a page whose game the library loses takes the cursor off Remove`() {
        var s = page(dante, installed = true).go(Button.RIGHT)
        assertTrue(s.page.onRemove)
        s = s.with(dante, installed = false)
        assertFalse(s.page.onRemove)
        assertTrue(s.press(Button.A).effects.none { it is RemoveEffect.Plan })
    }

    @Test
    fun `a Changed result asks again, with the new plan and the cursor on Keep`() {
        var s = page(dante, installed = true).go(Button.RIGHT, Button.A).planned().go(Button.RIGHT, Button.A)
        assertTrue(s.remove!!.busy)
        val grown = RemoveFixtures.plan(danteScope, mapOf("psp/Game (USA).iso" to 1_812_725_760L, "psp/Game (USA) (Disc 2).iso" to 1_000L))
        s = s.input(RemoveInput.Planned(danteScope, grown, RemoveFixtures.summary(grown), changed = true)).state
        val ask = s.remove!!
        assertEquals(grown, ask.plan)
        assertFalse(ask.busy)
        assertFalse("asked again: Keep first", ask.onRemove)
        val card = RemoveCardModel.of(ask)
        assertEquals(RemoveLine.Kind.CHANGED, card.lines.first().kind)
        assertTrue(card.lines.any { it.text == "Deletes 2 files · 1.7 GB:" })
        assertEquals(listOf<Effect>(RemoveEffect.Remove(danteScope, grown)), s.go(Button.RIGHT).press(Button.A).effects)
    }

    @Test
    fun `a failure shows its reason, once, and Retry, the cursor on Keep`() {
        var s = page(dante, installed = true).go(Button.RIGHT, Button.A).planned().go(Button.RIGHT, Button.A)
        s = s.input(RemoveInput.Failed(danteScope, "No access to all files")).state
        val card = RemoveCardModel.of(s.remove!!)
        assertEquals("Couldn't remove: no access to all files", card.error)
        assertTrue(card.retry)
        assertFalse(card.onRemove)
        assertTrue(card.canRemove)
        assertEquals("Couldn't remove Game.iso: denied", RemoveText.failed("Couldn't remove Game.iso: denied"))
        assertEquals(1, s.go(Button.RIGHT).press(Button.A).effects.count { it is RemoveEffect.Remove })
    }

    @Test
    fun `a removal that left files says so, and OK closes it`() {
        var s = page(dante, installed = true).go(Button.RIGHT, Button.A).planned().go(Button.RIGHT, Button.A)
        val message = RemoveText.partial("Couldn't delete 1 files: busy")
        s = s.input(RemoveInput.Finished(danteScope, message)).state
        val card = RemoveCardModel.of(s.remove!!)
        assertEquals(message, card.message)
        assertTrue(message.startsWith("Couldn't delete 1 files: busy. "))
        assertFalse(card.canRemove)
        assertFalse("the page's cursor is on the action", s.page.onRemove)
        assertFalse("nothing to go right to", s.go(Button.RIGHT).remove!!.onRemove)
        assertNull(s.press(Button.A).state.remove)
    }

    @Test
    fun `a partial removal says what goes at the next start, and what stays in Vita3K, which nothing tries again`() {
        val files = RemoveText.partial("Couldn't delete 1 file: busy")
        assertEquals("Couldn't delete 1 file: busy. It's out of the library; they go the next time the app starts.", files)
        val vita = RemoveText.partial("Vita3K's storage kept ux0/patch/PCSA00011", filesLeft = false, vitaKept = true)
        assertFalse(vita, vita.contains("next time the app starts"))
        assertTrue(vita, vita.startsWith("Vita3K's storage kept ux0/patch/PCSA00011. It's out of the library"))
        val both = RemoveText.partial("Couldn't delete 1 file: busy; Vita3K's storage kept ux0/patch/PCSA00011", filesLeft = true, vitaKept = true)
        assertTrue(both, both.contains("the files go the next time the app starts"))
        assertTrue(both, both.contains("stays in Vita3K"))
    }

    @Test
    fun `what comes for another removal is left alone`() {
        val s = page(dante, installed = true).go(Button.RIGHT, Button.A)
        val other = RemovalScope.Title(PSP, "Patapon")
        assertEquals(s, s.planned(other))
        assertEquals(s, s.input(RemoveInput.Failed(other, "x")).state)
        assertEquals(s.remove, s.input(RemoveInput.Finished(other)).state.remove)
    }

    @Test
    fun `X on the Library shelf asks to remove the game there, and a library file's own files`() {
        val s = store().library(PSP)
        assertEquals(Tab.LIBRARY, s.tab)
        assertEquals(StoreItem.OfGame(dante), StoreReducer.current(s))
        val r = s.press(Button.X)
        assertTrue("no page opens", r.state.stack.isEmpty())
        assertEquals(listOf<Effect>(RemoveEffect.Plan(danteScope)), r.effects)

        // Apotris, on the GBA shelf.
        val file = store().library(StoreFixtures.GBA).press(Button.X)
        assertEquals(listOf<Effect>(RemoveEffect.Plan(RemovalScope.Local(StoreFixtures.GBA, apotris.path))), file.effects)
    }

    @Test
    fun `not on Store shelves, console pages or in search results, X there opens the game`() {
        val shelf = store().go(Button.DOWN).press(Button.X)
        assertTrue(shelf.state.top is Page.GamePage)
        assertTrue(shelf.effects.none { it is RemoveEffect })
        assertNull(RemoveFlow.bottomOffer(store().go(Button.DOWN)))

        var search = store().go(Button.Y)
        search = search.input(StoreInput.Typed('d')).state
        search = search.input(StoreInput.SearchLoaded("d", listOf(StoreItem.OfGame(dante)))).state.with(dante, installed = true)
        search = search.go(Button.DOWN)
        assertNull("the result is the cursor's, but not removable from here", RemoveFlow.bottomOffer(search))
        val x = search.press(Button.X)
        assertTrue(x.state.top is Page.GamePage)
        assertTrue(x.effects.none { it is RemoveEffect })
    }

    @Test
    fun `the bottom screen offers Remove on an installed game's page, and with X on the Library`() {
        val p = page(dante, installed = true)
        assertEquals(RemoveOffer(StoreItem.OfGame(dante).id, key = false), RemoveFlow.bottomOffer(p))
        assertNull(RemoveFlow.bottomOffer(page(loco, installed = false)))
        val lib = store().library(PSP)
        assertEquals(RemoveOffer(StoreItem.OfGame(dante).id, key = true), RemoveFlow.bottomOffer(lib))
        assertNull("not while it asks", RemoveFlow.bottomOffer(lib.press(Button.X).state))
    }

    @Test
    fun `taps - Remove asks, Keep keeps, a confirmation confirms only the plan it showed`() {
        val id = StoreItem.OfGame(dante).id
        var s = page(dante, installed = true).input(StoreInput.Tap(RemoveTap.Ask(id))).state
        assertNotNull(s.remove)
        assertNull(s.input(StoreInput.Tap(RemoveTap.Keep)).state.remove)
        s = s.planned()
        val shown = s.remove!!.plan!!
        val stale = RemoveFixtures.plan(danteScope, mapOf("psp/Other.iso" to 5L))
        assertTrue(s.input(StoreInput.Tap(RemoveTap.Confirm(stale))).effects.isEmpty())
        assertEquals(listOf<Effect>(RemoveEffect.Remove(danteScope, shown)), s.input(StoreInput.Tap(RemoveTap.Confirm(shown))).effects)
        // Remove on a page of a game the library doesn't have asks nothing.
        assertNull(page(loco, installed = false).input(StoreInput.Tap(RemoveTap.Ask(StoreItem.OfGame(loco).id))).state.remove)
    }

    @Test
    fun `nothing to remove, or blocked, only Keep`() {
        val s = page(dante, installed = true).go(Button.RIGHT, Button.A)
        val empty = RemoveFixtures.plan(danteScope, emptyMap()).copy(versions = emptyList())
        val t = s.input(RemoveInput.Planned(danteScope, empty, RemoveFixtures.summary(empty))).state
        assertFalse(t.remove!!.canRemove)
        assertTrue(RemoveCardModel.of(t.remove!!).lines.any { it.text == "Nothing of it is left to remove." })
        assertFalse(t.go(Button.RIGHT).remove!!.onRemove)
        assertTrue(t.go(Button.RIGHT).press(Button.A).effects.isEmpty())
    }

    @Test
    fun `not while a download of the game installs`() {
        val installing = GameDownload(dante.key, "Dante's Inferno (USA)", DownloadPhase.INSTALLING, 1f, 1, 1, 0, 0f, emptyList())
        var s = page(dante, installed = true).go(Button.RIGHT)
        assertTrue(s.page.onRemove)
        s = s.input(StoreInput.DownloadsChanged(listOf(installing))).state
        assertFalse("the cursor leaves Remove", s.page.onRemove)
        assertFalse(GamePageModel.of(s, s.page).removable)
        assertFalse(s.go(Button.RIGHT).page.onRemove)
        val lib = store().input(StoreInput.DownloadsChanged(listOf(installing))).state.library(PSP)
        assertEquals(StoreItem.OfGame(dante), StoreReducer.current(lib))
        assertTrue(lib.press(Button.X).effects.none { it is RemoveEffect })
        assertNull(RemoveFlow.bottomOffer(lib))
    }

    @Test
    fun `a library file's page closes once it is removed`() {
        val item = StoreItem.OfFile(apotris)
        var s = StoreReducer.open(store().library(StoreFixtures.GBA), item).state
        assertTrue(GamePageModel.of(s, s.page).removable)
        s = s.go(Button.RIGHT, Button.A)
        val scope = RemovalScope.Local(StoreFixtures.GBA, apotris.path)
        assertEquals(scope, s.remove!!.scope)
        s = s.planned(scope).go(Button.RIGHT, Button.A)
        s = s.input(RemoveInput.Finished(scope)).state
        assertTrue(s.stack.isEmpty())
        assertNull(s.remove)
    }

    @Test
    fun `a download's page removes the game by its catalog title`() {
        val dl = GameDownload(dante.key, "Dante's Inferno (USA)", DownloadPhase.DONE, 1f, 1, 1, 0, 0f, emptyList())
        val s = store()
        assertEquals(danteScope, RemoveFlow.scopeOf(s.data, StoreItem.OfDownload(dl)))
    }
}
