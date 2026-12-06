package com.santiifm.milou.store.model

/** A PS Vita DLC on its game's page: its name, its size, and its folder in Vita3K's `ux0/addcont/<title id>/`. */
data class Dlc(val contentId: String, val name: String, val size: Long, val folder: String)

/** Why a game's DLC can't go into Vita3K now. */
enum class DlcBlock { NO_LIBRARY, NO_GRANT, NO_ZX, NO_GAME }

/** A PS Vita version's DLC (its title id's): [items] by name, why none can be got now, and which folders Vita3K has. */
data class VersionDlc(val items: List<Dlc>, val block: DlcBlock?, val installed: Set<String>)

/** A PS Vita game's DLC, by [Version.key]; only the versions whose title id has some. */
data class GameDlc(val byVersion: Map<String, VersionDlc>)
