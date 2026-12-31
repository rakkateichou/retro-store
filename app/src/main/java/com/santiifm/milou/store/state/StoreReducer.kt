package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.ConsoleBrowse
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.Version
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage.LibraryShelf
import com.santiifm.milou.store.stage.ShelfTracks
import kotlin.math.roundToInt

/**
 * The store's state machine (pure Kotlin, no Android): a [StoreState] and a [StoreInput] give the next state and the
 * work to start ([Effect]). The focus is part of the state, never Compose's, so both screens draw the same cursor and
 * the controller's input never waits for data or an animation: a press moves the cursor at once, and the views glide
 * after it (a new press retargets them).
 *
 * The controller flow is the mockup's (`dir-d.js`): L1/R1 cycle the tabs from anywhere, Y opens Search, B goes back one
 * step (and out of the store from its first screen), the D-pad moves along and between shelves, A opens a game and
 * gets it, X cycles a game's versions (shown on the bottom screen) and cancels a download. Removals are [RemoveFlow]'s.
 */
object StoreReducer {
    data class Result(val state: StoreState, val effects: List<Effect> = emptyList())

    /** Presses closer than this are a held D-pad: the views glide faster. */
    const val FAST_MS = 150L

    const val MAX_QUERY = 40

    /** Search results and a console's games: this many to a row. */
    const val COLS = 6

    /** Search's console cubbies (the empty query): this many to a row. */
    const val TILE_COLS = 4

    /** The bottom screen's keyboard (the mockup's `KB`): "bk" deletes, "sp" is a space, "go" goes to the results. */
    val KEYS: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "'"),
        listOf("z", "x", "c", "v", "b", "n", "m", "-", "bk"),
        listOf("sp", "go"),
    )

    fun reduce(was: StoreState, input: StoreInput): Result {
        // Looking something up closes what is open, the settings and a removal's confirmation too.
        val state = if (input is StoreInput.LookUp) was.copy(stack = emptyList(), settings = null, remove = null) else was
        // Start, the settings page while open, its data; not Start over a removal's confirmation or the media viewer,
        // which take every button and tap while they are open (the settings' values still come in).
        val held = state.remove != null || state.gamePage?.media?.viewer != null
        if (!held || input is SettingsInput) SettingsReducer.reduce(state, input)?.let { return it }
        val before = current(state)
        val result = when (input) {
            // A removal's confirmation takes the buttons and taps while it is open.
            is StoreInput.Press -> state.remove?.let { RemoveFlow.press(state, it, input.button) } ?: press(state, input)
            is StoreInput.Typed -> typed(state, input.ch)
            is StoreInput.LookUp -> lookUp(state, input.text)
            is StoreInput.Tap -> if (state.remove != null && input.target !is RemoveTap) Result(state) else tap(state, input.target)
            is StoreInput.DataChanged -> Result(settle(Focus.settle(state, data(state, input))))
            is SettingsInput -> Result(state) // the settings reducer's, above
            is RemoveInput -> RemoveFlow.reduce(state, input)
            is MediaInput -> MediaReducer.reduce(state, input)
            is StoreInput.Turn -> Result(Turntable.turn(state, input))
            is StoreInput.Inspect -> Result(Turntable.inspect(state, input))
            is StoreInput.Pull -> pull(state, input.target)
        }.let { it.copy(state = Turntable.follow(state, it.state)) }
            .let { it.copy(state = ShelfTracks.follow(state, it.state)) }
            .let { it.copy(effects = it.effects + MediaReducer.opened(state, it.state)) }
        val after = current(result.state)
        return if (after?.id != before?.id) result.copy(effects = result.effects + Effect.Focus(after)) else result
    }

    /** What the cursor is on: the item the bottom screen shows. */
    fun current(state: StoreState): StoreItem? = when (val top = state.top) {
        is Page.GamePage -> top.item
        is Page.SearchPage -> if (top.zone == SearchZone.RESULTS) results(state, top).getOrNull(top.cursor) else null
        is Page.ConsolePage -> consoleGames(state, top.consoleId).getOrNull(top.cursor)
        null -> when (state.tab) {
            Tab.STORE -> Focus.storeItem(state)
            Tab.LIBRARY -> Focus.item(state.data.libraryRows, state.library)
            Tab.DOWNLOADS -> Focus.item(state.data.downloadRows, state.downloads)
        }
    }

    /** The selected version of a game page, once its versions are loaded: until one is picked, the one it shows first. */
    fun selectedVersion(state: StoreState, page: Page.GamePage): Version? {
        val all = page.item.gameKey?.let { state.data.versions[it] } ?: return null
        val versions = all.versions
        if (page.version == Page.GamePage.SHOWN) return all.shown
        return versions.getOrNull(page.version.coerceIn(0, (versions.size - 1).coerceAtLeast(0)))
    }

    /** The selected version's place among the game's versions (0 before they are loaded). */
    private fun selectedIndex(state: StoreState, page: Page.GamePage): Int {
        val versions = page.item.gameKey?.let { state.data.versions[it] }?.versions ?: return 0
        val v = selectedVersion(state, page) ?: return 0
        return versions.indexOf(v).coerceAtLeast(0)
    }

    /**
     * Search's results for the page's query. Until a new query's come, the last query's stay (the grid and the top
     * result don't blank on every key typed); none for the empty query, which shows the consoles.
     */
    fun results(state: StoreState, page: Page.SearchPage): List<StoreItem> =
        if (page.query.isBlank()) emptyList() else state.data.search?.items.orEmpty()

    fun consoleGames(state: StoreState, consoleId: String): List<StoreItem> =
        state.data.consolePages[consoleId]?.games.orEmpty().map { StoreItem.OfGame(it) }

    // ---------- buttons ----------

    private fun press(state0: StoreState, p: StoreInput.Press): Result {
        val dir = p.button.isDirection
        val state = state0.copy(
            fast = dir && (p.repeat || p.atMs - state0.lastMoveAt < FAST_MS),
            lastMoveAt = if (dir) p.atMs else state0.lastMoveAt,
            tabDir = 0,
        )
        val top = state.top
        // A PS Vita game's DLC rows, between the action and the media strip.
        (top as? Page.GamePage)?.let { DlcFlow.press(state, it, p.button) }?.let { return it }
        // The media strip and its viewer (which takes every button, L1/R1 and Y too).
        (top as? Page.GamePage)?.let { MediaReducer.press(state, it, p.button) }?.let { return it }
        when (p.button) {
            Button.L1, Button.R1 -> {
                val by = if (p.button == Button.R1) 1 else -1
                return Result(state.copy(tab = state.tab.step(by), stack = emptyList(), tabDir = by))
            }
            Button.Y -> if (top !is Page.SearchPage) return Result(state.copy(stack = state.stack + Page.SearchPage()))
            Button.SELECT -> Turntable.select(state)?.let { return Result(it) }
            Button.B -> Turntable.back(state)?.let { return Result(it) }
            else -> Unit
        }
        return when (top) {
            is Page.GamePage -> gameButton(state, top, p.button)
            is Page.SearchPage -> searchButton(state, top, p.button)
            is Page.ConsolePage -> consoleButton(state, top, p.button)
            null -> when (state.tab) {
                Tab.STORE -> storeButton(state, p.button)
                Tab.LIBRARY -> rowsButton(state, state.data.libraryRows, state.library, { s, f -> s.copy(library = f) }, p.button)
                Tab.DOWNLOADS -> rowsButton(state, state.data.downloadRows, state.downloads, { s, f -> s.copy(downloads = f) }, p.button)
            }
        }
    }

    private fun pop(state: StoreState) = state.copy(stack = state.stack.dropLast(1))

    private fun toStore(state: StoreState) = state.copy(tab = Tab.STORE, stack = emptyList(), tabDir = -1)

    /** A game's page over what is there; its versions load now if they haven't. */
    fun open(state: StoreState, item: StoreItem?): Result {
        item ?: return Result(state)
        val opened = state.copy(stack = state.stack + Page.GamePage(item))
        val key = item.gameKey ?: return Result(opened)
        val effects = listOfNotNull(
            Effect.LoadVersions(key).takeIf { key !in state.data.versions },
            Effect.LoadSimilar(key).takeIf { key !in state.data.similar },
        )
        return Result(opened, effects)
    }

    private fun storeButton(state: StoreState, b: Button): Result {
        val data = state.data
        val f = state.store
        val shelves = data.shelves
        if (b == Button.A || b == Button.X) return open(state, Focus.storeItem(state))
        val row = f.row.coerceIn(0, (shelves.size - 1).coerceAtLeast(0))
        val shelf = shelves.getOrNull(row) ?: return if (b == Button.B) Result(state, listOf(Effect.Leave)) else Result(state)
        val col = Focus.col(f, shelf)
        // Up and down: the game nearest over or under this one on the screen, as on a grid.
        fun at(r: Int): StoreState {
            val to = shelves[r]
            return Focus.setCol(state.copy(store = f.copy(row = r, rowKey = to.key)), to, ShelfTracks.under(f, shelf, to, state.data))
        }
        return when (b) {
            Button.LEFT -> Result(Focus.setCol(state, shelf, col - 1))
            Button.RIGHT -> Result(Focus.setCol(state, shelf, col + 1))
            Button.UP -> Result(if (row > 0) at(row - 1) else state)
            Button.DOWN -> Result(if (row < shelves.size - 1) at(row + 1) else state)
            Button.B -> Result(state, listOf(Effect.Leave))
            else -> Result(state)
        }
    }

    /** Library and Downloads: rows with their own cursors; A opens, X removes or cancels a download, B goes to the Store tab. */
    private fun rowsButton(
        state: StoreState,
        rows: List<ShelfRow>,
        f: RowsFocus,
        set: (StoreState, RowsFocus) -> StoreState,
        b: Button,
    ): Result {
        if (b == Button.B) return Result(toStore(state))
        val r = f.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val row = rows.getOrNull(r) ?: return Result(state)
        val col = Focus.col(f, row)
        if (state.tab == Tab.LIBRARY && b in MOVES) return Result(libraryMove(state.data, rows, f, r, col, b)?.let { set(state, it) } ?: state)
        return when (b) {
            Button.LEFT, Button.UP, Button.RIGHT, Button.DOWN -> {
                val step = if (b == Button.LEFT || b == Button.UP) -1 else 1
                val next = col + step
                val target = if (next in row.items.indices) r else r + step
                val shelf = rows.getOrNull(target) ?: return Result(state)
                val index = if (target == r) next else if (step > 0) 0 else shelf.items.lastIndex
                Result(set(state, Focus.setCol(f.copy(row = target, rowKey = shelf.key), shelf, index)))
            }
            Button.A -> open(state, row.items.getOrNull(col))
            Button.X -> if (state.tab == Tab.DOWNLOADS) cancel(state, row.items.getOrNull(col)) else RemoveFlow.shelfX(state, row.items.getOrNull(col))
            else -> Result(state)
        }
    }

    private val MOVES = setOf(Button.LEFT, Button.RIGHT, Button.UP, Button.DOWN)

    /**
     * Milou r: the Library is one bookcase ([LibraryShelf]): left and right go on along its planks, from one console's
     * games to the next's; up and down go to the nearest game on the plank over or under. Null: nowhere to go.
     */
    private fun libraryMove(data: StoreData, rows: List<ShelfRow>, f: RowsFocus, r: Int, col: Int, b: Button): RowsFocus? {
        fun to(row: Int, c: Int) = Focus.setCol(f.copy(row = row, rowKey = rows[row].key), rows[row], c)
        val n = rows[r].items.size
        return when (b) {
            Button.LEFT -> when {
                col > 0 -> to(r, col - 1)
                r > 0 -> to(r - 1, rows[r - 1].items.size - 1)
                else -> null
            }
            Button.RIGHT -> when {
                col < n - 1 -> to(r, col + 1)
                r < rows.size - 1 -> to(r + 1, 0)
                else -> null
            }
            else -> LibraryShelf.vertical(LibraryShelf.of(LibraryShelf.groupsOf(rows, data)), r, col, if (b == Button.UP) -1 else 1)
                ?.let { (g, c) -> to(g, c) }
        }
    }

    private fun cancel(state: StoreState, item: StoreItem?): Result {
        val key = item?.gameKey ?: return Result(state)
        val dl = state.data.downloadOf(key)?.takeIf { it.open } ?: return Result(state)
        return Result(state, listOf(Effect.Cancel(dl.key)))
    }

    /** Get on the game's page or bottom screen: the selected version when it is a Get (not while it downloads). */
    private fun get(state: StoreState, item: StoreItem, version: Version?): Result {
        val key = item.gameKey ?: return Result(state)
        return when (Actions.of(state.data, item, version)) {
            is ActionState.Get -> Result(state, listOf(Effect.Get(key, version?.key)))
            else -> Result(state)
        }
    }

    private fun gameButton(state: StoreState, page: Page.GamePage, b: Button): Result = RemoveFlow.pageButton(state, page, b) ?: when (b) {
        Button.B -> Result(pop(state))
        Button.A -> get(state, page.item, selectedVersion(state, page))
        Button.X -> {
            val n = page.item.gameKey?.let { state.data.versions[it] }?.versions?.size ?: 0
            if (n > 1) Result(replaceTop(state, page.copy(version = (selectedIndex(state, page) + 1) % n))) else Result(state)
        }
        else -> Result(state)
    }

    private fun gridMove(i: Int, count: Int, cols: Int, b: Button): Int = when (b) {
        Button.LEFT -> (i - 1).coerceAtLeast(0)
        Button.RIGHT -> (i + 1).coerceAtMost(count - 1)
        Button.UP -> if (i >= cols) i - cols else i
        Button.DOWN -> when {
            i + cols < count -> i + cols
            i / cols < (count - 1) / cols -> count - 1
            else -> i
        }
        else -> i
    }

    private fun searchButton(state: StoreState, page: Page.SearchPage, b: Button): Result {
        val blank = page.query.isBlank()
        val count = if (blank) state.data.consoles.size else results(state, page).size
        fun with(p: Page.SearchPage) = Result(replaceTop(state, p))
        return when (page.zone) {
            SearchZone.FIELD -> when (b) {
                Button.B -> Result(pop(state))
                Button.DOWN -> if (count > 0) with(page.copy(zone = SearchZone.RESULTS, cursor = 0)) else Result(state)
                Button.A -> with(
                    if (blank) page.copy(zone = SearchZone.KEYS, keyRow = 1, keyCol = 4)
                    else page.copy(zone = SearchZone.KEYS, keyRow = 4, keyCol = 1),
                )
                else -> Result(state)
            }
            SearchZone.KEYS -> when (b) {
                Button.B -> with(page.copy(zone = SearchZone.FIELD))
                Button.START -> if (count > 0) with(page.copy(zone = SearchZone.RESULTS, cursor = 0)) else Result(state)
                Button.X -> edit(state, page, "bk")
                Button.Y -> edit(state, page, "sp")
                Button.A -> edit(state, page, KEYS[page.keyRow][page.keyCol.coerceIn(0, KEYS[page.keyRow].size - 1)])
                Button.UP, Button.DOWN -> {
                    if (b == Button.UP && page.keyRow == 0) return with(page.copy(zone = SearchZone.FIELD))
                    val to = (page.keyRow + if (b == Button.UP) -1 else 1).coerceIn(0, KEYS.size - 1)
                    val from = KEYS[page.keyRow]
                    // Keep the place along the row: a column of a 10-key row is the same share of the 2-key row.
                    val col = (page.keyCol * (KEYS[to].size - 1).toFloat() / (from.size - 1).coerceAtLeast(1)).roundToInt()
                    with(page.copy(keyRow = to, keyCol = col.coerceIn(0, KEYS[to].size - 1)))
                }
                Button.LEFT -> with(page.copy(keyCol = (page.keyCol - 1).coerceAtLeast(0)))
                Button.RIGHT -> with(page.copy(keyCol = (page.keyCol + 1).coerceAtMost(KEYS[page.keyRow].size - 1)))
                else -> Result(state)
            }
            SearchZone.RESULTS -> {
                val cols = if (blank) TILE_COLS else COLS
                when (b) {
                    Button.B, Button.Y -> with(page.copy(zone = SearchZone.FIELD))
                    Button.UP -> if (page.cursor < cols) with(page.copy(zone = SearchZone.FIELD)) else with(page.copy(cursor = page.cursor - cols))
                    Button.LEFT, Button.RIGHT, Button.DOWN -> with(page.copy(cursor = gridMove(page.cursor, count, cols, b)))
                    Button.A, Button.X -> if (blank) openConsole(state, state.data.consoles.getOrNull(page.cursor)?.id)
                    else open(state, results(state, page).getOrNull(page.cursor))
                    else -> Result(state)
                }
            }
        }
    }

    private fun openConsole(state: StoreState, consoleId: String?): Result {
        consoleId ?: return Result(state)
        val opened = state.copy(stack = state.stack + Page.ConsolePage(consoleId))
        return if (consoleId in state.data.consolePages) Result(opened) else Result(opened, listOf(Effect.LoadConsole(consoleId, 0)))
    }

    private fun consoleButton(state: StoreState, page: Page.ConsolePage, b: Button): Result {
        val games = consoleGames(state, page.consoleId)
        return when (b) {
            Button.B -> Result(pop(state))
            Button.L3 -> changeBrowse(state, sort = true)
            Button.R3 -> changeBrowse(state, sort = false)
            Button.A, Button.X -> open(state, games.getOrNull(page.cursor))
            Button.LEFT, Button.RIGHT, Button.UP, Button.DOWN -> {
                if (games.isEmpty()) return Result(state)
                val i = gridMove(page.cursor, games.size, COLS, b)
                val moved = replaceTop(state, page.copy(cursor = i, cursorId = games[i].id))
                Result(moved, more(state, page.consoleId, i))
            }
            else -> Result(state)
        }
    }

    private fun changeBrowse(state: StoreState, sort: Boolean): Result {
        val page = state.top as? Page.ConsolePage ?: return Result(state)
        if (state.turn.inspect) return Result(state)
        val pages = state.data.consolePages
        val current = pages[page.consoleId]?.browse ?: ConsoleBrowse()
        val browse = if (sort) current.nextSort() else current.nextFilter()
        val data = state.data.copy(consolePages = pages + (page.consoleId to ConsoleGames(emptyList(), false, browse)))
        val reset = replaceTop(state.copy(data = data), page.copy(cursor = 0, cursorId = null))
        return Result(reset, listOf(Effect.LoadConsole(page.consoleId, 0)))
    }

    /** The console's next games once the cursor is within two rows of the end of those loaded. */
    private fun more(state: StoreState, consoleId: String, cursor: Int): List<Effect> {
        val loaded = state.data.consolePages[consoleId] ?: return emptyList()
        return if (!loaded.complete && cursor >= loaded.games.size - 2 * COLS) listOf(Effect.LoadConsole(consoleId, loaded.games.size))
        else emptyList()
    }

    // ---------- typing ----------

    /** A key of the bottom screen's keyboard (or the controller's X/Y on it). */
    private fun edit(state: StoreState, page: Page.SearchPage, key: String): Result = when (key) {
        "bk" -> typeInto(state, page, '\b')
        "sp" -> typeInto(state, page, ' ')
        "go" -> typeInto(state, page, '\n')
        else -> key.fold(Result(state)) { r, ch -> typeInto(r.state, r.state.top as Page.SearchPage, ch, r.effects) }
    }

    private fun typed(state: StoreState, ch: Char): Result {
        val page = state.top as? Page.SearchPage ?: return Result(state)
        if (!state.acceptsTyping) return Result(state)
        if (page.zone == SearchZone.RESULTS && ch == '\n') return searchButton(state, page, Button.A)
        return typeInto(state, page, ch)
    }

    private fun lookUp(state: StoreState, text: String): Result {
        val query = text.filterNot { it.isISOControl() }.trim().take(MAX_QUERY)
        return Result(state.copy(stack = listOf(Page.SearchPage(query))), listOf(Effect.Search(query)))
    }

    private fun typeInto(state: StoreState, page0: Page.SearchPage, ch: Char, effects: List<Effect> = emptyList()): Result {
        // Typing from the results goes back to the field.
        val page = if (page0.zone == SearchZone.RESULTS) page0.copy(zone = SearchZone.FIELD) else page0
        if (ch == '\n') {
            val count = if (page.query.isBlank()) state.data.consoles.size else results(state, page).size
            return if (count > 0) Result(replaceTop(state, page.copy(zone = SearchZone.RESULTS, cursor = 0)), effects)
            else Result(replaceTop(state, page), effects)
        }
        val query = when (ch) {
            '\b' -> page.query.dropLast(1)
            else -> if (page.query.length < MAX_QUERY && !ch.isISOControl()) page.query + ch else page.query
        }
        if (query == page.query) return Result(replaceTop(state, page), effects)
        return Result(replaceTop(state, page.copy(query = query, cursor = 0)), effects.filterNot { it is Effect.Search } + Effect.Search(query))
    }

    fun replaceTop(state: StoreState, page: Page) = state.copy(stack = state.stack.dropLast(1) + page)

    // ---------- taps ----------

    private fun tap(state: StoreState, t: TapTarget): Result = when (t) {
        is TapTarget.TabTarget -> Result(
            state.copy(tab = t.tab, stack = emptyList(), tabDir = Integer.signum(t.tab.ordinal - state.tab.ordinal)),
        )
        TapTarget.Search -> if (state.top !is Page.SearchPage) Result(state.copy(stack = state.stack + Page.SearchPage())) else Result(state)
        TapTarget.Back -> if (state.stack.isNotEmpty()) Result(pop(state)) else Result(state)
        // A touch picks a game and opens it at once (the mockup's pick()); the controller moves first, then A.
        is TapTarget.ShelfItem -> {
            val shelves = state.data.shelves
            val r = shelves.indexOfFirst { it.key == t.shelfKey }
            val i = if (r >= 0) shelves[r].items.indexOfFirst { it.id == t.id } else -1
            if (i < 0) Result(state)
            else open(Focus.setCol(state.copy(stack = emptyList(), store = state.store.copy(row = r, rowKey = shelves[r].key)), shelves[r], i), shelves[r].items[i])
        }
        is TapTarget.LibraryItem -> tapRow(state, Tab.LIBRARY, t.rowKey, t.id, opens = true)
        is TapTarget.DownloadItem -> {
            val row = state.data.downloadRows.firstOrNull { r -> r.items.any { it.id == t.id } }
            if (row == null) Result(state) else tapRow(state, Tab.DOWNLOADS, row.key, t.id, opens = t.open)
        }
        is TapTarget.SearchResult -> {
            val page = state.top as? Page.SearchPage
            val items = page?.let { results(state, it) }.orEmpty()
            val i = items.indexOfFirst { it.id == t.id }
            if (page == null || i < 0) Result(state)
            else open(replaceTop(state, page.copy(zone = SearchZone.RESULTS, cursor = i)), items[i])
        }
        is TapTarget.ConsoleGame -> {
            val page = state.top as? Page.ConsolePage
            val games = page?.let { consoleGames(state, it.consoleId) }.orEmpty()
            val i = games.indexOfFirst { it.id == t.id }
            if (page == null || i < 0) Result(state)
            else open(replaceTop(state, page.copy(cursor = i, cursorId = t.id)), games[i]).let { it.copy(effects = more(state, page.consoleId, i) + it.effects) }
        }
        TapTarget.CycleSort -> changeBrowse(state, sort = true)
        TapTarget.CycleFilter -> changeBrowse(state, sort = false)
        is TapTarget.Console -> openConsole(state, t.consoleId)
        is TapTarget.Version -> {
            val page = state.gamePage
            val n = page?.item?.gameKey?.let { state.data.versions[it] }?.versions?.size ?: 0
            if (page != null && t.index in 0 until n) Result(replaceTop(state, page.copy(version = t.index))) else Result(state)
        }
        is TapTarget.DlcRow, is TapTarget.GetDlc, is TapTarget.CancelDlc -> DlcFlow.tap(state, t)
        is TapTarget.Key -> {
            val page = state.top as? Page.SearchPage
            if (page == null) Result(state) else edit(state, page, t.key)
        }
        is TapTarget.OpenGame -> open(state, find(state, t.id))
        is TapTarget.Get -> {
            val page = state.gamePage
            if (page != null && page.item.id == t.id) get(state, page.item, selectedVersion(state, page))
            else find(state, t.id)?.let { get(state, it, null) } ?: Result(state)
        }
        is TapTarget.Cancel -> cancel(state, find(state, t.id))
        is SettingsTap -> Result(state) // the settings reducer's
        is RemoveTap -> RemoveFlow.tap(state, t)
    }

    /** The cursor onto a Library or Downloads row's item; [opens]: and its page over it. */
    /**
     * Milou r: a game pulled down on the top screen ([StoreInput.Pull]): the cursor goes to it, as the pad would take
     * it there (nothing opens), and its medium comes down to the bottom screen ([Turntable.pull]).
     */
    private fun pull(state: StoreState, t: TapTarget): Result {
        if (state.remove != null) return Result(state)
        val moved: Result = when (t) {
            is TapTarget.ShelfItem -> {
                if (state.top != null || state.tab != Tab.STORE) return Result(state)
                val shelves = state.data.shelves
                val r = shelves.indexOfFirst { it.key == t.shelfKey }
                val i = if (r >= 0) shelves[r].items.indexOfFirst { it.id == t.id } else -1
                if (i < 0) return Result(state)
                Result(Focus.setCol(state.copy(store = state.store.copy(row = r, rowKey = shelves[r].key)), shelves[r], i))
            }
            is TapTarget.LibraryItem -> if (state.top != null) return Result(state) else tapRow(state, Tab.LIBRARY, t.rowKey, t.id, opens = false)
            is TapTarget.ConsoleGame -> {
                val page = state.top as? Page.ConsolePage ?: return Result(state)
                val i = consoleGames(state, page.consoleId).indexOfFirst { it.id == t.id }
                if (i < 0) return Result(state)
                Result(replaceTop(state, page.copy(cursor = i, cursorId = t.id)), more(state, page.consoleId, i))
            }
            else -> return Result(state)
        }
        val id = current(moved.state)?.id ?: return moved
        return moved.copy(state = Turntable.pull(moved.state, id))
    }

    private fun tapRow(state: StoreState, tab: Tab, rowKey: String, id: String, opens: Boolean): Result {
        val rows = if (tab == Tab.LIBRARY) state.data.libraryRows else state.data.downloadRows
        val f = if (tab == Tab.LIBRARY) state.library else state.downloads
        val r = rows.indexOfFirst { it.key == rowKey }
        val i = if (r >= 0) rows[r].items.indexOfFirst { it.id == id } else -1
        if (i < 0) return Result(state)
        val moved = Focus.setCol(f.copy(row = r, rowKey = rowKey), rows[r], i)
        val s = state.copy(tab = tab, stack = emptyList())
        val at = if (tab == Tab.LIBRARY) s.copy(library = moved) else s.copy(downloads = moved)
        return if (opens) open(at, rows[r].items[i]) else Result(at)
    }

    /** The item [id] wherever the store shows it now: the page, the results, the tabs' rows, the shelves. */
    fun find(state: StoreState, id: String): StoreItem? {
        current(state)?.takeIf { it.id == id }?.let { return it }
        val data = state.data
        val pages = state.stack.flatMap { p ->
            when (p) {
                is Page.GamePage -> listOf(p.item) + p.item.gameKey?.let { data.similar[it] }.orEmpty().map { StoreItem.OfGame(it) }
                is Page.SearchPage -> results(state, p)
                is Page.ConsolePage -> consoleGames(state, p.consoleId)
            }
        }
        return sequenceOf(
            pages.asSequence(),
            data.downloadRows.asSequence().flatMap { it.items },
            data.libraryRows.asSequence().flatMap { it.items },
            data.shelves.asSequence().flatMap { it.items },
            data.featured.asSequence().map { StoreItem.OfGame(it) },
        ).flatten().firstOrNull { it.id == id }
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
                is StoreInput.DownloadsChanged -> data.copy(downloads = d.downloads, dlcDownloads = d.dlc)
                is StoreInput.VersionsLoaded -> data.copy(
                    versions = data.versions + (d.key to d.versions),
                    facts = if (d.facts != null) data.facts + (d.key to d.facts) else data.facts,
                    dlc = if (d.dlc != null) data.dlc + (d.key to d.dlc) else data.dlc - d.key,
                )
                is StoreInput.VersionsStale -> data.copy(versions = data.versions - d.keys, facts = data.facts - d.keys, dlc = data.dlc - d.keys)
                is StoreInput.MetaLoaded -> data.copy(meta = data.meta + d.meta)
                is StoreInput.SimilarStale -> data.copy(similar = data.similar - d.keys)
                is StoreInput.SimilarLoaded -> data.copy(similar = data.similar + (d.key to d.games))
                is StoreInput.ConsoleLoaded -> {
                    val page = data.consolePages[d.consoleId]
                    if (d.browse != (page?.browse ?: ConsoleBrowse())) return state
                    val had = page?.games.orEmpty()
                    if (d.from > 0 && d.from != had.size) return state
                    val games = if (d.from == 0) d.games else had.take(d.from) + d.games
                    data.copy(consolePages = data.consolePages + (d.consoleId to ConsoleGames(games, d.complete, d.browse)))
                }
                is StoreInput.ConsolesStale -> data.copy(consolePages = data.consolePages - d.consoleIds)
                is StoreInput.SearchLoaded -> data.copy(search = SearchResults(d.query, d.items))
            },
        )
    }

    /** The pages' cursors after new data: a console page's on its game, Search's within its results. */
    private fun settle(state: StoreState): StoreState {
        if (state.stack.isEmpty()) return state
        val stack = state.stack.map { p ->
            when (p) {
                is Page.ConsolePage -> {
                    val games = consoleGames(state, p.consoleId)
                    val c = Focus.follow(Cursor(p.cursor, p.cursorId), games)
                    p.copy(cursor = c.index, cursorId = c.id)
                }
                is Page.SearchPage -> {
                    val count = if (p.query.isBlank()) state.data.consoles.size else results(state, p).size
                    p.copy(cursor = p.cursor.coerceIn(0, (count - 1).coerceAtLeast(0)))
                }
                is Page.GamePage -> DlcFlow.settle(state, RemoveFlow.settle(state, p))
            }
        }
        return state.copy(stack = stack)
    }
}
