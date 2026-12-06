package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.CatalogFile
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.Version

/** What one Get downloads (pure). */
object GetPlan {
    /**
     * Every disc of the version [versionKey] (when null or gone, the one the game shows first: [GameVersions.shown])
     * that the library doesn't have yet, in disc
     * order: Final Fantasy VII (USA) is three downloads, or one when two of its discs are in ([Version.toGet]).
     *
     * Not the version's playlist (.m3u): the library installer writes the game folder's own playlist once two discs of
     * a game are in, and starting a RetroAchievements playlist would queue its discs a second time (a download started
     * again replaces its finished entry, so discs already in would download again).
     */
    fun files(versions: GameVersions, versionKey: String?): List<CatalogFile> {
        val all = versions.versions + versions.others
        val version = versionKey?.let { k -> all.firstOrNull { it.key == k } } ?: versions.shown ?: return emptyList()
        return version.toGet.sortedBy { it.disc }
    }
}
