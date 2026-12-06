package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.StoreItem

/**
 * Work the reducer asks for. [com.santiifm.milou.store.effects.StoreController] runs it off the main thread and
 * reports back with [StoreInput.DataChanged]; nothing waits for it.
 */
sealed interface Effect {
    /** The shelves, the featured games, the library: at start, and whenever the catalog or the library changes. */
    data object LoadStore : Effect

    /** What the cursor is on now (the bottom screen shows it). Its versions and facts are loaded once it rests there. */
    data class Focus(val item: StoreItem?) : Effect

    /** A page opened: its versions and facts now. */
    data class LoadVersions(val key: GameKey) : Effect

    /** A page opened: the games like it, for the bottom screen. */
    data class LoadSimilar(val key: GameKey) : Effect

    data class Search(val query: String) : Effect

    /** The console's games from [from] on (its page loads more as the cursor nears the end). */
    data class LoadConsole(val consoleId: String, val from: Int) : Effect

    /** Get: every disc of the version [versionKey] ([com.santiifm.milou.store.model.Version.key]; null: the default). */
    data class Get(val key: GameKey, val versionKey: String?) : Effect

    /** Stop the game's queued and running downloads. */
    data class Cancel(val key: GameKey) : Effect

    /** Get a PS Vita DLC ([com.santiifm.milou.store.model.Dlc.contentId]) of [consoleId]. */
    data class GetDlc(val consoleId: String, val contentId: String) : Effect

    /** Stop a PS Vita DLC's download. */
    data class CancelDlc(val contentId: String) : Effect

    /** B with nowhere to go back to: the store closes. */
    data object Leave : Effect
}
