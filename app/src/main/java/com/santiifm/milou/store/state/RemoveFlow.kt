package com.santiifm.milou.store.state

import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.StoreReducer.Result

/** A Remove button on the bottom screen: for the item [id]; [key]: with the X glyph (the Library shelf's X). */
data class RemoveOffer(val id: String, val key: Boolean)

/**
 * The reducer's part for removals (#24). Remove is on a game's page, one press right of its action and never where the
 * cursor starts, and on the Library shelf as X; never on Store shelves, console pages or in search results, so
 * browsing deletes nothing. The confirmation ([RemoveAsk]) takes every button while it is open: Keep is where the
 * cursor starts, B is Keep, Right goes to Remove. After a removal the page's cursor is on its action again (Get, once
 * the library's change reaches the page).
 */
internal object RemoveFlow {
    /**
     * Whether a game's page offers Remove: the library has some of the game (its versions, once loaded, say which discs
     * it has: one disc of three too), or it is a file of the library that isn't a store game. Not while a download of
     * it is being installed: the remover waits for that ("It's being installed").
     */
    fun offered(data: StoreData, item: StoreItem): Boolean {
        if (item.consoleId == "steam" || installing(data, item)) return false
        if (item is StoreItem.OfFile) return true
        val versions = item.gameKey?.let { data.versions[it] } ?: return false
        return (versions.versions + versions.others).any { it.inLibrary || it.present.isNotEmpty() }
    }

    /** X on the Library shelf: whatever is there is the library's (the plan says what of it goes). */
    fun onShelf(data: StoreData, item: StoreItem): Boolean = item.consoleId != "steam" && !installing(data, item)

    private fun installing(data: StoreData, item: StoreItem) = data.downloadOf(item.gameKey)?.phase == DownloadPhase.INSTALLING

    /**
     * What removing [item] takes: a store game's title (every version and disc of it in the library, and copies of it
     * put in by hand), or a library file's own files.
     */
    fun scopeOf(data: StoreData, item: StoreItem): RemovalScope = when (item) {
        is StoreItem.OfFile -> RemovalScope.Local(item.consoleId, item.file.path)
        is StoreItem.OfGame -> RemovalScope.Title(item.consoleId, item.game.title)
        is StoreItem.OfDownload -> {
            // The catalog's title, as the game's own: the library's game, or its versions' files.
            val key = item.download.key
            val title = data.libraryGames.firstOrNull { it.key == key }?.title
                ?: data.versions[key]?.let { v -> (v.versions + v.others).firstNotNullOfOrNull { it.files.firstOrNull()?.title } }
                ?: key.titleKey
            RemovalScope.Title(key.consoleId, title)
        }
    }

    /** The confirmation for [item], its plan on the way. */
    fun ask(state: StoreState, item: StoreItem?): Result {
        if (item == null || item.consoleId == "steam" || state.remove != null) return Result(state)
        val scope = scopeOf(state.data, item)
        return Result(state.copy(remove = RemoveAsk(item, scope)), listOf(RemoveEffect.Plan(scope)))
    }

    /** The bottom screen's Remove: on a game's page, as on the top screen; on the Library tab, the game there (X). */
    fun bottomOffer(state: StoreState): RemoveOffer? {
        if (state.remove != null) return null
        return when (val top = state.top) {
            is Page.GamePage -> top.item.takeIf { offered(state.data, it) }?.let { RemoveOffer(it.id, key = false) }
            null -> if (state.tab != Tab.LIBRARY) null
            else StoreReducer.current(state)?.takeIf { onShelf(state.data, it) }?.let { RemoveOffer(it.id, key = true) }
            else -> null
        }
    }

    /** X on a Library shelf's [item]. */
    fun shelfX(state: StoreState, item: StoreItem?): Result =
        if (item != null && onShelf(state.data, item)) ask(state, item) else Result(state)

    /** A game page's Right, Left and A with the cursor on Remove; null for what the page does itself. */
    fun pageButton(state: StoreState, page: Page.GamePage, b: Button): Result? {
        val offered = offered(state.data, page.item)
        return when (b) {
            Button.RIGHT -> if (offered && !page.onRemove) Result(StoreReducer.replaceTop(state, page.copy(onRemove = true))) else null
            Button.LEFT -> if (page.onRemove) Result(StoreReducer.replaceTop(state, page.copy(onRemove = false))) else null
            Button.A -> if (page.onRemove && offered) ask(state, page.item) else null
            else -> null
        }
    }

    /** A page's cursor after new data: off Remove once it isn't offered (the game is gone, or a download installs). */
    fun settle(state: StoreState, page: Page.GamePage): Page.GamePage =
        if (page.onRemove && !offered(state.data, page.item)) page.copy(onRemove = false) else page

    /** The controller's buttons while the confirmation is open: nothing else gets them. */
    fun press(state: StoreState, ask: RemoveAsk, b: Button): Result = when (b) {
        Button.B -> close(state)
        Button.LEFT -> Result(state.copy(remove = ask.copy(onRemove = false)))
        Button.RIGHT -> Result(if (ask.canRemove) state.copy(remove = ask.copy(onRemove = true)) else state)
        Button.A -> when {
            ask.partial != null -> close(state)
            ask.onRemove -> confirm(state, ask)
            else -> close(state)
        }
        else -> Result(state)
    }

    fun tap(state: StoreState, t: RemoveTap): Result {
        val ask = state.remove
        return when (t) {
            is RemoveTap.Ask -> {
                if (ask != null) return Result(state)
                val page = state.gamePage
                val item = when {
                    page != null -> page.item.takeIf { it.id == t.id && offered(state.data, it) }
                    state.top == null && state.tab == Tab.LIBRARY ->
                        StoreReducer.current(state)?.takeIf { it.id == t.id && onShelf(state.data, it) }
                    else -> null
                }
                ask(state, item)
            }
            RemoveTap.Keep -> if (ask != null) close(state) else Result(state)
            is RemoveTap.Confirm -> if (ask != null && ask.plan == t.plan) confirm(state, ask) else Result(state)
        }
    }

    /** B or Keep: the card goes. A removal under way goes on (the owner confirmed it); its page follows the library. */
    private fun close(state: StoreState) = Result(state.copy(remove = null))

    private fun confirm(state: StoreState, ask: RemoveAsk): Result {
        val plan = ask.plan
        if (!ask.canRemove || plan == null) return Result(state)
        return Result(state.copy(remove = ask.copy(busy = true, error = null)), listOf(RemoveEffect.Remove(ask.scope, plan)))
    }

    fun reduce(state: StoreState, input: RemoveInput): Result {
        val ask = state.remove?.takeIf { it.scope == input.scope }
        return when (input) {
            // A first plan, or a new one to confirm again: Keep is where the cursor is.
            is RemoveInput.Planned -> if (ask == null) Result(state) else Result(
                state.copy(
                    remove = ask.copy(
                        plan = input.plan, summary = input.summary, changed = input.changed, busy = false,
                        onRemove = false, error = null,
                    ),
                ),
            )
            is RemoveInput.Failed -> if (ask == null) Result(state)
            else Result(state.copy(remove = ask.copy(busy = false, error = input.reason, onRemove = false)))
            is RemoveInput.Finished -> {
                val card = when {
                    ask == null -> state.remove
                    input.partial != null -> ask.copy(busy = false, onRemove = false, partial = input.partial)
                    else -> null
                }
                Result(removed(state.copy(remove = card), input.scope, ask?.item?.id))
            }
        }
    }

    /**
     * After [scope] went: its page's cursor goes back to the action (Get, once the change reaches the page); a library
     * file's page closes, as there is nothing left to show.
     */
    private fun removed(state: StoreState, scope: RemovalScope, id: String?): StoreState {
        val page = state.gamePage?.takeIf { it.item.id == id || scopeOf(state.data, it.item) == scope } ?: return state
        return if (page.item is StoreItem.OfFile) state.copy(stack = state.stack.dropLast(1))
        else StoreReducer.replaceTop(state, page.copy(onRemove = false))
    }
}
