package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.Dlc
import com.santiifm.milou.store.model.DlcBlock
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.VersionDlc
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.StoreReducer.Result

/** A DLC's row: the DLC, and what its Get shows (null: it can't be got now, the size shows instead). */
data class DlcRow(val dlc: Dlc, val action: ActionState?)

/**
 * Milou r: a PS Vita game's DLC on its page, as part of [StoreReducer] (pure). The rows are the selected version's
 * (its title id's), between the action and the media strip: Down from the action goes onto them, Down from the last
 * onto the strip, Up from the strip back onto the last; A gets the DLC under the cursor. A DLC can be got once Vita3K
 * has the game ([DlcBlock]); until then its row shows its size and the page says why, briefly ([blockText]).
 */
internal object DlcFlow {
    /** The DLC of the page's selected version (the default until the versions are loaded); null when it has none. */
    fun of(state: StoreState, page: Page.GamePage): VersionDlc? {
        val dlc = page.item.gameKey?.let { state.data.dlc[it] } ?: return null
        val key = StoreReducer.selectedVersion(state, page)?.key
            ?: page.item.gameKey?.let { state.data.versions[it] }?.default?.key
        return key?.let { dlc.byVersion[it] }?.takeIf { it.items.isNotEmpty() }
    }

    fun rows(state: StoreState, page: Page.GamePage): List<DlcRow> {
        val v = of(state, page) ?: return emptyList()
        return v.items.map { DlcRow(it, action(state.data, v, it)) }
    }

    /** Installed when Vita3K has its folder, or its download just finished; its download's progress; or Get. */
    fun action(data: StoreData, v: VersionDlc, dlc: Dlc): ActionState? {
        if (dlc.folder in v.installed) return ActionState.Installed
        val dl = data.dlcDownloads[dlc.contentId]
        when (dl?.phase) {
            DownloadPhase.DOWNLOADING, DownloadPhase.INSTALLING ->
                return ActionState.Progress(dl.progress, dl.doneBytes, dl.totalBytes, dl.phase == DownloadPhase.INSTALLING, dl.open)
            DownloadPhase.QUEUED -> return ActionState.Queued(dl.position)
            DownloadPhase.DONE -> return ActionState.Installed
            else -> Unit
        }
        return if (v.block != null) null else ActionState.Get(dlc.size)
    }

    /** The row under the cursor: [Page.GamePage.dlc] within the rows there are now; -1 when it is off them. */
    fun focused(state: StoreState, page: Page.GamePage): Int {
        if (page.dlc < 0 || page.media.onStrip) return -1
        val n = of(state, page)?.items?.size ?: 0
        return if (n == 0) -1 else page.dlc.coerceAtMost(n - 1)
    }

    /** Why the page's DLC can't be got now, as the page says it. */
    fun blockText(block: DlcBlock): String = when (block) {
        DlcBlock.NO_LIBRARY -> "DLC installs into Vita3K with Install into the ROM library on"
        DlcBlock.NO_GRANT -> "DLC needs Vita3K's storage: allow it in Settings > Access"
        DlcBlock.NO_ZX -> "DLC installs into Vita3K ZX, which isn't installed"
        DlcBlock.NO_GAME -> "DLC can be added once Vita3K has the game"
    }

    /** A press on a game page that the DLC rows take; null for the page's own (B, X, the strip, Remove...). */
    fun press(state: StoreState, page: Page.GamePage, b: Button): Result? {
        if (page.media.viewer != null) return null
        val rows = rows(state, page)
        if (rows.isEmpty()) return null
        val at = focused(state, page)
        fun to(i: Int) = Result(StoreReducer.replaceTop(state, page.copy(dlc = i, onRemove = false, media = PageMedia())))
        if (at >= 0) {
            return when (b) {
                Button.UP -> to(at - 1)
                Button.DOWN -> when {
                    at < rows.size - 1 -> to(at + 1)
                    else -> {
                        val items = MediaReducer.items(state, page)
                        if (items.isEmpty()) Result(state)
                        else Result(StoreReducer.replaceTop(state, page.copy(dlc = -1, media = PageMedia(tile = 0, tileId = items[0].id))))
                    }
                }
                Button.A -> get(state, page, rows[at])
                // Not onto Remove from here: it is right of the action only.
                Button.LEFT, Button.RIGHT -> Result(state)
                else -> null
            }
        }
        return when {
            b == Button.DOWN && !page.media.onStrip -> to(0)
            b == Button.UP && page.media.onStrip -> to(rows.size - 1)
            else -> null
        }
    }

    fun tap(state: StoreState, t: TapTarget): Result {
        val page = state.gamePage ?: return Result(state)
        val rows = rows(state, page)
        return when (t) {
            is TapTarget.DlcRow -> when {
                t.index !in rows.indices -> Result(state)
                focused(state, page) == t.index -> if (t.gets) get(state, page, rows[t.index]) else Result(state)
                else -> Result(StoreReducer.replaceTop(state, page.copy(dlc = t.index, onRemove = false, media = PageMedia())))
            }
            is TapTarget.GetDlc -> rows.firstOrNull { it.dlc.contentId == t.contentId }?.let { get(state, page, it) } ?: Result(state)
            is TapTarget.CancelDlc -> {
                val dl = state.data.dlcDownloads[t.contentId]
                if (dl?.open == true) Result(state, listOf(Effect.CancelDlc(t.contentId))) else Result(state)
            }
            else -> Result(state)
        }
    }

    private fun get(state: StoreState, page: Page.GamePage, row: DlcRow): Result =
        if (row.action is ActionState.Get) Result(state, listOf(Effect.GetDlc(page.item.consoleId, row.dlc.contentId)))
        else Result(state)

    /** A page's cursor after new data: off the rows once there are none (their game's DLC changed, or a version). */
    fun settle(state: StoreState, page: Page.GamePage): Page.GamePage =
        if (page.dlc >= 0 && focused(state, page) < 0) page.copy(dlc = -1) else page
}

/**
 * A PS Vita game's DLC rows as a screen shows them: [shown] of the [rows] (the cursor's among them), the cursor's
 * ([focused], -1 for none), and why none can be got now ([note]).
 */
data class DlcListModel(val rows: List<DlcRow>, val focused: Int, val note: String?, val shown: IntRange) {
    val current: DlcRow? get() = rows.getOrNull(focused)

    companion object {
        /** Rows on the top screen's page, and on the bottom screen's install panel. */
        const val TOP_ROWS = 3
        const val BOTTOM_ROWS = 4

        fun of(state: StoreState, page: Page.GamePage, rows: Int): DlcListModel? {
            val v = DlcFlow.of(state, page) ?: return null
            val all = DlcFlow.rows(state, page)
            val focused = DlcFlow.focused(state, page)
            return DlcListModel(all, focused, v.block?.let(DlcFlow::blockText), window(all.size, focused, rows))
        }

        /** [rows] of [count] rows, [focused] among them (in the middle when it can be), from the top when none is. */
        fun window(count: Int, focused: Int, rows: Int): IntRange {
            val first = (focused - rows / 2).coerceIn(0, (count - rows).coerceAtLeast(0))
            return first until minOf(count, first + rows)
        }
    }
}
