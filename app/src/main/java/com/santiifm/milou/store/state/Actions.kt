package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.Version
import com.santiifm.milou.store.model.game
import com.santiifm.milou.store.model.gameKey

/**
 * What a game's action button shows: Get with a size, Installed, its download's progress, its place in line, or
 * nothing yet ([Checking]).
 */
sealed interface ActionState {
    /** [rest]: the discs it gets when the library has the others ("Disc 2"); null: the whole game. */
    data class Get(val size: Long, val rest: String? = null) : ActionState
    data object Installed : ActionState
    /** The library has some of the game, and until its versions load it isn't known whether all of it: no flip. */
    data object Checking : ActionState
    /** [cancellable]: Cancel stops it; not a PS Vita game on its way into Vita3K, nothing of the app's runs for it. */
    data class Progress(
        val progress: Float,
        val done: Long,
        val total: Long,
        val installing: Boolean,
        val cancellable: Boolean = true,
    ) : ActionState
    data class Queued(val position: Int) : ActionState
}

object Actions {
    /**
     * [version]: the selected one (its size on Get, its own Installed); null: the one the game shows first
     * ([com.santiifm.milou.store.model.GameVersions.shown]: one the library has, else the default), as soon as its
     * versions are loaded. Until then a game the library has some of is [ActionState.Checking]: the version it has may
     * lack a disc (Get the rest) or be another region's.
     */
    fun of(data: StoreData, item: StoreItem, version: Version? = null): ActionState {
        val dl = data.downloadOf(item.gameKey)
        when (dl?.phase) {
            DownloadPhase.DOWNLOADING, DownloadPhase.INSTALLING ->
                return ActionState.Progress(dl.progress, dl.doneBytes, dl.totalBytes, dl.phase == DownloadPhase.INSTALLING, dl.open)
            DownloadPhase.QUEUED -> return ActionState.Queued(dl.position)
            else -> Unit
        }
        if (item is StoreItem.OfFile) return ActionState.Installed
        // Just finished: the library's scan may not have caught up yet.
        val done = dl?.phase == DownloadPhase.DONE && (version == null || dl.name.startsWith(version.key))
        if (done) return ActionState.Installed
        val known = version ?: item.gameKey?.let { data.versions[it]?.shown }
        if (known == null && item.game?.owned == true) return ActionState.Checking
        if (known?.inLibrary == true) return ActionState.Installed
        return ActionState.Get(known?.sizeToGet ?: item.size, known?.rest)
    }
}
