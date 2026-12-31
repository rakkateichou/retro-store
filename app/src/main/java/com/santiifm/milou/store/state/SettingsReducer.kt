package com.santiifm.milou.store.state

import com.santiifm.milou.store.abandonware.AbandonwareCatalog

import com.santiifm.milou.core.install.LibraryPaths
import com.santiifm.milou.store.state.StoreReducer.Result

/**
 * The settings page's part of the reducer (pure): Start opens the page over wherever the store is, and while it is
 * open every press and tap is the page's (B and Start close it; the store underneath stays as it was). L1/R1 change
 * the section, the D-pad moves along the rows, Left/Right set a toggle off/on and step a slider or a choice, A does a
 * row's action. A setting changes in the state at once and its effect writes it; the preferences then read back the
 * same ([SettingsInput.Loaded]).
 */
object SettingsReducer {
    /** The settings' result for [input], or null when the input isn't theirs (the store's reducer takes it). */
    fun reduce(state: StoreState, input: StoreInput): Result? {
        val page = state.settings
        return when (input) {
            is SettingsInput -> input(state, input)
            is StoreInput.Press -> when {
                page != null -> press(state, page, input.button)
                input.button == Button.START && !startIsSearchs(state) -> open(state)
                else -> null
            }
            // Nothing types into the page; nothing of the store under it is tapped.
            is StoreInput.Typed -> if (page != null) Result(state) else null
            is StoreInput.LookUp -> null // it has closed the settings already
            is StoreInput.Tap -> when (val t = input.target) {
                is SettingsTap -> if (page != null) tap(state, page, t) else Result(state)
                else -> if (page != null) Result(state) else null
            }
            // Nothing under the page is pulled down either.
            is StoreInput.Pull -> if (page != null) Result(state) else null
            is StoreInput.DataChanged -> null
            // A removal's results, the media's loads and player events, a turn of the turntable: the store's own.
            is RemoveInput, is MediaInput, is StoreInput.Turn, is StoreInput.Inspect -> null
        }
    }

    /** On Search's keys, Start goes to the results. */
    private fun startIsSearchs(state: StoreState): Boolean =
        (state.top as? Page.SearchPage)?.zone == SearchZone.KEYS

    fun open(state: StoreState): Result =
        Result(state.copy(settings = state.settings ?: SettingsPage()), listOf(SettingsEffect.Check))

    private fun close(state: StoreState) = Result(state.copy(settings = null))

    private fun values(state: StoreState) = state.data.settings

    private fun with(state: StoreState, page: SettingsPage, effects: List<Effect> = emptyList()) =
        Result(state.copy(settings = page), effects)

    private fun withValues(state: StoreState, page: SettingsPage, v: SettingsValues, vararg effects: Effect) =
        Result(state.copy(settings = page, data = state.data.copy(settings = v)), effects.toList())

    // ---------- buttons ----------

    private fun press(state: StoreState, page: SettingsPage, b: Button): Result {
        val v = values(state)
        val rows = SettingsRow.of(page.section, v)
        val i = page.rowIndex(rows)
        return when (b) {
            Button.B -> if (page.removal != null) with(state, page.copy(removal = null)) else close(state)
            Button.START -> close(state)
            Button.L1, Button.R1 -> with(
                state,
                page.copy(section = page.section.step(if (b == Button.R1) 1 else -1), removal = null, notice = null),
            )
            Button.UP, Button.DOWN -> {
                if (rows.isEmpty()) return Result(state)
                val to = (i + if (b == Button.DOWN) 1 else -1).coerceIn(0, rows.size - 1)
                with(state, moved(page, rows, to))
            }
            Button.LEFT, Button.RIGHT -> rows.getOrNull(i)?.let { step(state, page, it, if (b == Button.RIGHT) 1 else -1) } ?: Result(state)
            Button.A -> rows.getOrNull(i)?.let { act(state, page, it) } ?: Result(state)
            else -> Result(state)
        }
    }

    /** The cursor on [rows]' row [to]; what was shown for the last row goes. */
    private fun moved(page: SettingsPage, rows: List<SettingsRow>, to: Int): SettingsPage {
        val key = rows[to].key
        val same = page.cursors[page.section]?.id == key
        return page.copy(
            cursors = page.cursors + (page.section to Cursor(to, key)),
            removal = if (same) page.removal else null,
            notice = if (same) page.notice else null,
        )
    }

    /** A row's action (A, or a tap on it). */
    private fun act(state: StoreState, page: SettingsPage, row: SettingsRow): Result {
        val v = values(state)
        return when (row) {
            SettingsRow.LibraryMode -> withValues(state, page, v.copy(libraryMode = !v.libraryMode), SettingsEffect.LibraryMode(!v.libraryMode))
            SettingsRow.KeepZip -> withValues(state, page, v.copy(keepZip = !v.keepZip), SettingsEffect.KeepZip(!v.keepZip))
            SettingsRow.Discs, SettingsRow.SpeedLimit -> step(state, page, row, 1)
            SettingsRow.Concurrent -> Result(state)
            // Any folder the picker offers: downloads are written through its grant, not by path.
            SettingsRow.DownloadFolder -> with(state, page.copy(picking = row, notice = null), listOf(SettingsEffect.PickFolder(null)))
            SettingsRow.Music -> withValues(state, page, v.copy(musicOn = !v.musicOn), SettingsEffect.MusicOn(!v.musicOn))
            SettingsRow.BottomScreen -> withValues(state, page, v.copy(bottomScreen = !v.bottomScreen), SettingsEffect.BottomScreen(!v.bottomScreen))
            SettingsRow.Volume -> Result(state)
            SettingsRow.Root, SettingsRow.RomsTree, is SettingsRow.Folder ->
                with(state, page.copy(picking = row, notice = null), listOf(SettingsEffect.PickFolder(v.rootDocId)))
            SettingsRow.AllFiles -> Result(state, listOf(SettingsEffect.AllFilesAccess))
            // Nothing to allow without Vita3K ZX (the row says so).
            SettingsRow.Vita3k -> if (!v.vita3kInstalled) Result(state)
            else with(state, page.copy(picking = row, notice = null), listOf(SettingsEffect.PickVita3k))
            is SettingsRow.SteamVisibility -> step(state, page, row, if (row.filter in v.steamFilters.hidden) -1 else 1)
            SettingsRow.Steam -> Result(state, listOf(SettingsEffect.SteamAccess))
            SettingsRow.RefreshAll -> refresh(state, page, v.consoles.map { it.id }.filterNot { it in AbandonwareCatalog.editions })
            is SettingsRow.Refresh -> refresh(state, page, listOf(row.consoleId))
            is SettingsRow.Bios -> {
                // The first A plans it and shows what goes and what stays; the next removes it.
                val asked = page.removal?.takeIf { it.file.key == row.file.key }
                when {
                    asked == null -> with(
                        state, page.copy(removal = SystemRemoval(row.file), notice = null), listOf(SettingsEffect.PlanRemoval(row.file)),
                    )
                    asked.plan == null || asked.plan.blocked != null -> Result(state) // still planned, or it can't go now
                    else -> with(state, page.copy(removal = null), listOf(SettingsEffect.Remove(row.file)))
                }
            }
            is SettingsRow.About -> Result(state)
        }
    }

    private fun refresh(state: StoreState, page: SettingsPage, consoleIds: List<String>): Result {
        val v = values(state)
        val ids = consoleIds.filterNot { it in v.refreshing }
        if (ids.isEmpty()) return Result(state)
        return withValues(state, page, v.copy(refreshing = v.refreshing + ids), SettingsEffect.Refresh(ids))
    }

    /** Left/Right on a row: a toggle off/on, the volume a step, a choice the next or the one before. */
    private fun step(state: StoreState, page: SettingsPage, row: SettingsRow, by: Int): Result {
        val v = values(state)
        val on = by > 0
        return when (row) {
            SettingsRow.LibraryMode -> if (v.libraryMode == on) Result(state)
            else withValues(state, page, v.copy(libraryMode = on), SettingsEffect.LibraryMode(on))
            is SettingsRow.SteamVisibility -> withValues(state, page,
                v.copy(steamFilters = v.steamFilters.with(row.filter, on)), SettingsEffect.SteamVisibility(row.filter, on))
            SettingsRow.KeepZip -> if (v.keepZip == on) Result(state)
            else withValues(state, page, v.copy(keepZip = on), SettingsEffect.KeepZip(on))
            SettingsRow.Music -> if (v.musicOn == on) Result(state)
            else withValues(state, page, v.copy(musicOn = on), SettingsEffect.MusicOn(on))
            SettingsRow.BottomScreen -> if (v.bottomScreen == on) Result(state)
            else withValues(state, page, v.copy(bottomScreen = on), SettingsEffect.BottomScreen(on))
            SettingsRow.Volume -> {
                val to = (v.musicVolume + by).coerceIn(0, SettingsValues.MUSIC_VOLUME_MAX)
                if (to == v.musicVolume) Result(state)
                else withValues(state, page, v.copy(musicVolume = to), SettingsEffect.MusicVolume(to))
            }
            SettingsRow.Discs -> {
                val all = DiscLayout.entries
                val to = all[((v.discLayout.ordinal + by) % all.size + all.size) % all.size]
                withValues(state, page, v.copy(discLayout = to), SettingsEffect.Discs(to))
            }
            SettingsRow.Concurrent -> {
                val to = (v.concurrentDownloads + by).coerceIn(1, SettingsValues.CONCURRENT_MAX)
                if (to == v.concurrentDownloads) Result(state)
                else withValues(state, page, v.copy(concurrentDownloads = to), SettingsEffect.Concurrent(to))
            }
            SettingsRow.SpeedLimit -> {
                val steps = SettingsValues.SPEED_STEPS
                val to = steps[((SettingsValues.speedStep(v.speedLimit) + by) % steps.size + steps.size) % steps.size]
                withValues(state, page, v.copy(speedLimit = to), SettingsEffect.SpeedLimit(to))
            }
            is SettingsRow.Folder -> {
                val c = v.console(row.consoleId) ?: return Result(state)
                // The built-in folder (""), then ES-DE's; a folder of the owner's own steps on from the start.
                val choices = listOf("") + v.folderChoices.filter { it != c.builtIn }
                val at = choices.indexOf(if (c.overridden) c.folder.orEmpty() else "")
                val to = if (at < 0) (if (by > 0) 0 else choices.size - 1) else ((at + by) % choices.size + choices.size) % choices.size
                folder(state, page, c, choices[to])
            }
            else -> Result(state)
        }
    }

    /** [c] mapped to [folder] ("": its built-in folder), at once in the state. */
    private fun folder(state: StoreState, page: SettingsPage, c: ConsoleSetting, folder: String): Result {
        val v = values(state)
        val now = c.mappedTo(folder)
        return withValues(
            state, page.copy(folders = page.folders + (c.id to folder)), v.copy(consoles = v.consoles.map { if (it.id == c.id) now else it }),
            SettingsEffect.Folder(c.id, folder),
        )
    }

    // ---------- taps ----------

    private fun tap(state: StoreState, page: SettingsPage, t: SettingsTap): Result {
        val v = values(state)
        return when (t) {
            SettingsTap.Close -> close(state)
            is SettingsTap.Section -> with(state, page.copy(section = t.section, removal = null, notice = null))
            is SettingsTap.Row, is SettingsTap.Step -> {
                val key = if (t is SettingsTap.Row) t.key else (t as SettingsTap.Step).key
                val rows = SettingsRow.of(page.section, v)
                val i = rows.indexOfFirst { it.key == key }
                if (i < 0) return Result(state)
                // The cursor goes to the row, also when its action changes nothing (About, All files, the volume's notch).
                val at = moved(page, rows, i)
                val there = state.copy(settings = at)
                if (t is SettingsTap.Step) step(there, at, rows[i], t.by) else act(there, at, rows[i])
            }
            SettingsTap.ConfirmRemoval -> {
                val r = page.removal
                if (r?.plan == null || r.plan.blocked != null) Result(state)
                else with(state, page.copy(removal = null), listOf(SettingsEffect.Remove(r.file)))
            }
            SettingsTap.CancelRemoval -> with(state, page.copy(removal = null))
        }
    }

    // ---------- the settings' inputs ----------

    private fun input(state: StoreState, input: SettingsInput): Result {
        val page = state.settings
        return when (input) {
            is SettingsInput.Loaded -> loaded(state, input.values)
            is SettingsInput.FolderSet -> {
                if (page == null || page.folders[input.consoleId] != input.folder) Result(state)
                else with(state, page.copy(folders = page.folders - input.consoleId))
            }
            // Back from the system's page, say: what the page shows is read again (nothing while it is closed).
            SettingsInput.Resumed -> Result(state, if (page != null) listOf(SettingsEffect.Check) else emptyList())
            is SettingsInput.RemovalPlanned -> {
                val r = page?.removal
                if (r == null || r.file.key != input.file.key) Result(state)
                else with(state, page.copy(removal = r.copy(plan = input.plan)))
            }
            is SettingsInput.Notice -> if (page == null) Result(state) else with(state, page.copy(notice = SettingsNotice(input.key, input.text)))
            is SettingsInput.Picked -> picked(state, input)
        }
    }

    /** The preferences read: a console's folder set and not yet written stays what was set. */
    private fun loaded(state: StoreState, values: SettingsValues): Result {
        val page = state.settings
        val waiting = page?.folders.orEmpty().filter { (id, folder) -> values.console(id)?.holds(folder) == false }
        val shown = if (waiting.isEmpty()) values
        else values.copy(consoles = values.consoles.map { c -> waiting[c.id]?.let(c::mappedTo) ?: c })
        val data = state.data.copy(settings = shown)
        return Result(if (page == null) state.copy(data = data) else state.copy(settings = page.copy(folders = waiting), data = data))
    }

    private fun picked(state: StoreState, p: SettingsInput.Picked): Result {
        val page = state.settings ?: return Result(state)
        val row = page.picking ?: return Result(state)
        val done = page.copy(picking = null)
        if (p.uri == null) return with(state, done) // cancelled
        val v = values(state)
        fun notice(text: String) = with(state, done.copy(notice = SettingsNotice(row.key, text)))
        // Vita3K's own provider's folder: the grant is kept (or refused, with why) by the backend.
        if (row == SettingsRow.Vita3k) return with(state, done, listOf(SettingsEffect.Vita3kTree(p.uri)))
        if (row == SettingsRow.DownloadFolder) {
            return withValues(state, done, v.copy(downloadFolder = p.uri), SettingsEffect.DownloadTree(p.uri))
        }
        // Another provider's folder (Downloads, a cloud's): not one of the storage's.
        val docId = p.docId?.takeIf { LibraryPaths.pathOfDocId(it) != null } ?: return notice("Pick a folder on the device's storage")
        return when (row) {
            SettingsRow.Root -> {
                val path = LibraryPaths.pathOfDocId(docId)!!
                // The library folder picked is also the one frontends are told about.
                withValues(state, done, v.copy(root = path, rootDocId = docId, romsTree = docId), SettingsEffect.Tree(p.uri, docId, path))
            }
            SettingsRow.RomsTree -> {
                val notice = if (docId == v.rootDocId) null else SettingsNotice(row.key, "That isn't the library folder")
                withValues(state, done.copy(notice = notice), v.copy(romsTree = docId), SettingsEffect.Tree(p.uri, docId, root = null))
            }
            is SettingsRow.Folder -> {
                val c = v.console(row.consoleId) ?: return with(state, done)
                val name = LibraryPaths.folderUnder(v.rootDocId, docId) ?: return notice("Pick a folder directly in the library folder")
                folder(state, done, c, if (name == c.builtIn) "" else name)
            }
            else -> with(state, done)
        }
    }
}
