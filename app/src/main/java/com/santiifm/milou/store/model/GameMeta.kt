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
) {
    companion object {
        val NONE = GameMeta()
    }
}

/** Where a game installs, and where the library has it, for the bottom screen. */
data class GameFacts(
    /** "ROMs/psp": the console's library folder. Null when the console has no library folder. */
    val installsTo: String?,
    /**
     * Where the library has each version the library has, by [Version.key]: the file or folder, relative to the
     * library root's parent ("ROMs/psp/LocoRoco (USA).iso").
     */
    val installed: Map<String, String> = emptyMap(),
)
