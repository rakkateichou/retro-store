package com.santiifm.milou.store.model

/**
 * One version of a game: what one Get downloads. A multi-disc game's version holds every disc, so Final Fantasy VII
 * (USA) is one version of three discs and 1.38 GB, not three versions.
 */
data class Version(
    /** The name the version's files share without their disc groups: "Final Fantasy VII (USA)". */
    val key: String,
    /**
     * What the version is called next to the others: its regions ("USA, Europe"), plus the revision when two versions
     * share the regions ("USA (Rev 1)"), or the rest of the name when that isn't enough. Hidden versions are called by
     * [key].
     */
    val label: String,
    val regions: List<String>,
    val languages: List<String>,
    /** "Rev 1", "v1.1"... or null. */
    val revision: String?,
    /** [com.santiifm.milou.core.naming.RomFlags] bits. */
    val flags: Int,
    /** [CatalogFile.GAME] or [CatalogFile.RETROACHIEVEMENTS]: where the files come from. */
    val source: String,
    /** What Get downloads: one file per disc, in disc order, then the playlist (.m3u) when the source has one. */
    val files: List<CatalogFile>,
    /** Every disc, summed (a playlist is a few bytes and isn't counted). */
    val size: Long,
    /** RetroAchievements has this version: it comes from the RetroAchievements source, or that source has a twin. */
    val hasAchievements: Boolean,
    /**
     * The library has the version. The catalog sets it when a file of it (or its game folder or playlist) is there;
     * the store's backend when every disc is ([com.santiifm.milou.store.effects.InstallFacts]).
     */
    val inLibrary: Boolean = false,
    /** Milou r: the discs the library has already, by [CatalogFile.fileName] (the store's backend sets it). */
    val present: Set<String> = emptySet(),
) {
    val discs: List<CatalogFile> get() = files.filterNot { it.isPlaylist }

    /** The discs the library doesn't have: what Get downloads (every disc when it has them all, to get it again). */
    val toGet: List<CatalogFile> get() = discs.filterNot { it.fileName in present }.ifEmpty { discs }

    /** What Get downloads, summed: [size] unless some discs are in already. */
    val sizeToGet: Long get() = if (present.isEmpty()) size else toGet.sumOf { it.fileSize }

    /**
     * The discs Get downloads when the library has the others ("Disc 2", "Discs 2 and 3"): Get says it gets the rest of
     * a game the owner has (Milou r: one disc of Metal Gear Solid's two showed a plain Get). Null when it gets it whole.
     */
    val rest: String? get() {
        if (present.isEmpty() || toGet.size == discs.size) return null
        val n = toGet.map { it.disc }.filter { it > 0 }.sorted()
        return when {
            n.isEmpty() || n.size != toGet.size -> null
            n.size == 1 -> "Disc ${n[0]}"
            else -> "Discs ${n.dropLast(1).joinToString(", ")} and ${n.last()}"
        }
    }
}

/** The versions of one game. */
data class GameVersions(
    /** The versions the store offers, the default (USA first) first. */
    val versions: List<Version>,
    /** Demos, betas, hacks, bad dumps, BIOS and the like: the "+N other files" behind the versions. */
    val others: List<Version>,
) {
    val default: Version? get() = versions.firstOrNull()

    /**
     * The version a game shows first: one the library has whole, else the one it has the most discs of, else the
     * store's [default] (Milou r: a game the owner has in another version than the store's first said Get).
     */
    val shown: Version? get() = versions.firstOrNull { it.inLibrary }
        ?: versions.filter { it.present.isNotEmpty() }.maxByOrNull { it.present.size }
        ?: default

    /** Not a game the store lists: nothing but hidden files. */
    val isEmpty: Boolean get() = versions.isEmpty()
}
