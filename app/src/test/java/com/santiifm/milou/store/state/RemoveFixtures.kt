package com.santiifm.milou.store.state

import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.core.install.KeptFile
import com.santiifm.milou.core.install.PlannedFile
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.ui.screens.details.removalSummary

/** Removal plans for the store's tests, as the remover would make them. */
object RemoveFixtures {
    const val ROOT = "/storage/emulated/0/ROMs"

    /**
     * A plan of [scope] deleting [files] (paths under [ROOT], to their sizes); one game file of 1.7 GB when none are
     * given. [kept]: saves found next to it.
     */
    fun plan(
        scope: RemovalScope,
        files: Map<String, Long> = mapOf("psp/Game (USA).iso" to 1_812_725_760L),
        kept: List<String> = emptyList(),
    ) = RemovalPlan(
        scope = scope,
        title = (scope as? RemovalScope.Title)?.title ?: "Game",
        versions = listOf("Game (USA).zip"),
        delete = files.map { (path, size) -> PlannedFile("$ROOT/$path", size, FileKind.ROM, "Game (USA).zip") },
        keep = kept.map { KeptFile("$ROOT/$it", KeepReason.SAVE_OR_STATE) },
        playlists = emptyList(),
        folders = emptyList(),
        cancels = emptyList(),
        downloads = emptyList(),
    )

    fun summary(plan: RemovalPlan, cocoon: Boolean = false) = removalSummary(plan, ROOT, cocoon)
}
