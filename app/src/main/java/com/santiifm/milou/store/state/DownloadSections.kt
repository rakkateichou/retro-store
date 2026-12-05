package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem

/**
 * The Downloads tab (pure): Downloading, Up next (waiting, in line order), Didn't finish (failed or stopped; only when
 * there are some), Finished (newest first). Each is a row of the downloads' games.
 */
object DownloadSections {
    const val ACTIVE = "DL:active"
    const val NEXT = "DL:next"
    const val STOPPED = "DL:stopped"
    const val DONE = "DL:done"

    fun of(downloads: List<GameDownload>): List<ShelfRow> {
        fun row(key: String, title: String, items: List<GameDownload>) =
            ShelfRow(key, ShelfKind.LIBRARY, title, null, items.map { StoreItem.OfDownload(it) })
        val active = downloads.filter { it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.INSTALLING }
        val next = downloads.filter { it.phase == DownloadPhase.QUEUED }.sortedBy { if (it.position > 0) it.position else Int.MAX_VALUE }
        val stopped = downloads.filter { it.phase == DownloadPhase.FAILED || it.phase == DownloadPhase.STOPPED }
        val done = downloads.filter { it.phase == DownloadPhase.DONE }
        return listOfNotNull(
            row(ACTIVE, "Downloading", active).takeIf { active.isNotEmpty() },
            row(NEXT, "Up next", next).takeIf { next.isNotEmpty() },
            row(STOPPED, "Didn't finish", stopped).takeIf { stopped.isNotEmpty() },
            row(DONE, "Finished", done).takeIf { done.isNotEmpty() },
        )
    }
}
