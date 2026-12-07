package com.santiifm.milou.store.model

/**
 * A game's facts for the store's pages: what the meta line and the description show. Every field is null until a
 * source knows it (game_meta, from the media index); nothing is ever made up.
 */
data class GameMeta(
    val genre: String? = null,
    val year: String? = null,
    val developer: String? = null,
    val publisher: String? = null,
    val description: String? = null,
    val floppy: Boolean? = null,
) {
    companion object {
        val NONE = GameMeta()
    }
}

/** Where a game installs, and where the library has it, for the bottom screen. */
data class GameFacts(
    /**
     * Where the default version installs, relative to the library root's parent: "ROMs/psp", a multi-disc game's own
     * folder ("ROMs/psx/Final Fantasy VII (USA)"), "ROMs/bios", or a rom pack's download folder. Null when it doesn't
     * go into the library (a PS Vita game: the emulator installs it).
     */
    val installsTo: String?,
    /**
     * Where the library has each version it has whole (every disc), by [Version.key]: the file or folder the discs
     * share, or their playlist when they are apart ("ROMs/psp/LocoRoco (USA).iso", "ROMs/psx/Final Fantasy VII (USA)").
     */
    val installed: Map<String, String> = emptyMap(),
    /** Where each version installs, by [Version.key] (one of a version not known: [installsTo]). */
    val installsToOf: Map<String, String> = emptyMap(),
) {
    /** Where [versionKey] installs (the default version's place when null or not known). */
    fun installsTo(versionKey: String?): String? = versionKey?.let { installsToOf[it] } ?: installsTo
}
