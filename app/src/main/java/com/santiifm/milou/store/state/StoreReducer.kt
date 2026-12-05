package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.StoreItem

/**
 * The store's state machine (pure Kotlin, no Android): a [StoreState] and a [StoreInput] give the next state and the
 * work to start ([Effect]). The focus is part of the state, never Compose's, so both screens draw the same cursor and
 * the controller's input never waits for data or an animation: a press moves the cursor at once, and the views glide
 * after it (a new press retargets them).
 *
 * The controller flow is the mockup's (`dir-d.js`): L1/R1 cycle the tabs from anywhere, Y opens Search, B goes back one
 * step (and out of the store from its first screen), the D-pad moves along and between shelves.
 */
object StoreReducer {
    data class Result(val state: StoreState, val effects: List<Effect> = emptyList())

    /** Presses closer than this are a held D-pad: the views glide faster. */
    const val FAST_MS = 150L

    fun reduce(state: StoreState, input: StoreInput): Result {
        val before = current(state)
        val result = when (input) {
            is StoreInput.Press -> press(state, input)
            is StoreInput.Typed -> typed(state, input.ch)
            is StoreInput.Tap -> tap(state, input.target)
            is StoreInput.DataChanged -> Result(Focus.settle(state, data(state, input)))
        }
        val after = current(result.state)
        return if (after?.id != before?.id) result.copy(effects = result.effects + Effect.Focus(after)) else result
    }

    /** What the cursor is on: the item the bottom screen shows. */
    fun current(state: StoreState): StoreItem? {
        return when (val top = state.top) {
            is Page.GamePage -> top.item
            is Page.SearchPage -> null
            is Page.ConsolePage -> null
            null -> when (state.tab) {
                Tab.STORE -> Focus.storeItem(state)
                Tab.LIBRARY -> null
                Tab.DOWNLOADS -> null
            }
        }
    }

    // ---------- buttons ----------

    private fun press(state0: StoreState, p: StoreInput.Press): Result {
        val dir = p.button.isDirection
        val state = state0.copy(
            fast = dir && (p.repeat || p.atMs - state0.lastMoveAt < FAST_MS),
            lastMoveAt = if (dir) p.atMs else state0.lastMoveAt,
            tabDir = 0,
        )
        when (p.button) {
            Button.L1, Button.R1 -> {
                val by = if (p.button == Button.R1) 1 else -1
                return Result(state.copy(tab = state.tab.step(by), stack = emptyList(), tabDir = by))
            }
            Button.Y -> if (state.top !is Page.SearchPage) {
                return Result(state.copy(stack = state.stack + Page.SearchPage()))
            }
            else -> Unit
        }
        return when (val top = state.top) {
            is Page.SearchPage -> searchButton(state, top, p.button)
            is Page.GamePage, is Page.ConsolePage -> if (p.button == Button.B) Result(pop(state)) else Result(state)
            null -> when (state.tab) {
                Tab.STORE -> storeButton(state, p.button)
                Tab.LIBRARY, Tab.DOWNLOADS -> if (p.button == Button.B) Result(toStore(state)) else Result(state)
            }
        }
    }

    private fun pop(state: StoreState) = state.copy(stack = state.stack.dropLast(1))

    private fun toStore(state: StoreState) = state.copy(tab = Tab.STORE, stack = emptyList(), tabDir = -1)

    private fun storeButton(state: StoreState, b: Button): Result {
        val data = state.data
        val f = state.store
        val shelves = data.shelves
        val heroes = data.featured.size
        if (f.row < 0 && heroes > 0) {
            return when (b) {
                Button.LEFT -> Result(state.copy(store = f.copy(hero = (f.hero - 1 + heroes) % heroes, heroPos = f.heroPos - 1)))
                Button.RIGHT -> Result(state.copy(store = f.copy(hero = (f.hero + 1) % heroes, heroPos = f.heroPos + 1)))
                Button.DOWN -> if (shelves.isNotEmpty()) Result(state.copy(store = f.copy(row = 0, rowKey = shelves[0].key))) else Result(state)
                Button.B -> Result(state, listOf(Effect.Leave))
                else -> Result(state)
            }
        }
        val row = f.row.coerceIn(0, (shelves.size - 1).coerceAtLeast(0))
        val shelf = shelves.getOrNull(row) ?: return if (b == Button.B) Result(state, listOf(Effect.Leave)) else Result(state)
        val col = Focus.col(f, shelf)
        fun at(r: Int) = state.copy(store = f.copy(row = r, rowKey = shelves.getOrNull(r)?.key))
        return when (b) {
            Button.LEFT -> Result(Focus.setCol(state, shelf, col - 1))
            Button.RIGHT -> Result(Focus.setCol(state, shelf, col + 1))
            Button.UP -> Result(if (row > 0) at(row - 1) else if (heroes > 0) at(-1) else state)
            Button.DOWN -> Result(if (row < shelves.size - 1) at(row + 1) else state)
            Button.B -> if (heroes > 0) Result(at(-1)) else Result(state, listOf(Effect.Leave))
            else -> Result(state)
        }
    }

    private fun searchButton(state: StoreState, page: Page.SearchPage, b: Button): Result =
        if (b == Button.B) Result(pop(state)) else Result(state)

    // ---------- typing ----------

    private fun typed(state: StoreState, ch: Char): Result {
        val page = state.top as? Page.SearchPage ?: return Result(state)
        if (!state.acceptsTyping) return Result(state)
        val query = when (ch) {
            '\b' -> page.query.dropLast(1)
            '\n' -> return Result(state)
            else -> if (page.query.length < MAX_QUERY && !ch.isISOControl()) page.query + ch else page.query
        }
        if (query == page.query) return Result(state)
        return Result(replaceTop(state, page.copy(query = query, cursor = 0)), listOf(Effect.Search(query)))
    }

    const val MAX_QUERY = 40

    fun replaceTop(state: StoreState, page: Page) = state.copy(stack = state.stack.dropLast(1) + page)

    // ---------- taps ----------

    private fun tap(state: StoreState, t: TapTarget): Result = when (t) {
        is TapTarget.TabTarget -> Result(
            state.copy(tab = t.tab, stack = emptyList(), tabDir = Integer.signum(t.tab.ordinal - state.tab.ordinal)),
        )
        TapTarget.Search -> if (state.top !is Page.SearchPage) Result(state.copy(stack = state.stack + Page.SearchPage())) else Result(state)
        TapTarget.Back -> if (state.stack.isNotEmpty()) Result(pop(state)) else Result(state)
        is TapTarget.Hero -> {
            val n = state.data.featured.size
            if (t.index !in 0 until n) Result(state)
            else {
                val f = state.store
                var step = t.index - f.hero
                if (step > n / 2) step -= n
                if (step < -n / 2) step += n
                Result(state.copy(store = f.copy(hero = t.index, heroPos = f.heroPos + step, row = -1, rowKey = null)))
            }
        }
        is TapTarget.ShelfItem -> {
            val shelves = state.data.shelves
            val r = shelves.indexOfFirst { it.key == t.shelfKey }
            val i = if (r >= 0) shelves[r].items.indexOfFirst { it.id == t.id } else -1
            if (i < 0) Result(state)
            else Result(Focus.setCol(state.copy(store = state.store.copy(row = r, rowKey = shelves[r].key)), shelves[r], i))
        }
        else -> Result(state)
    }

    // ---------- data ----------

    private fun data(state: StoreState, d: StoreInput.DataChanged): StoreState {
        val data = state.data
        return state.copy(
            data = when (d) {
                is StoreInput.CatalogLoaded -> data.copy(
                    loaded = true, featured = d.featured, shelves = d.shelves, consoles = d.consoles,
                    libraryGames = d.libraryGames, libraryFiles = d.libraryFiles,
                )
                is StoreInput.DownloadsChanged -> data.copy(downloads = d.downloads)
                is StoreInput.VersionsLoaded -> data.copy(
                    versions = data.versions + (d.key to d.versions),
                    facts = if (d.facts != null) data.facts + (d.key to d.facts) else data.facts,
                )
                is StoreInput.MetaLoaded -> data.copy(meta = data.meta + d.meta)
                is StoreInput.ConsoleLoaded -> {
                    val had = data.consolePages[d.consoleId]?.games.orEmpty()
                    val games = if (d.from == 0) d.games else had.take(d.from) + d.games
                    data.copy(consolePages = data.consolePages + (d.consoleId to ConsoleGames(games, d.complete)))
                }
                is StoreInput.SearchLoaded -> data.copy(search = SearchResults(d.query, d.items))
            },
        )
    }
}
