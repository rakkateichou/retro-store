package com.santiifm.milou.store.model

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import com.santiifm.milou.core.naming.RomName

/**
 * Something the store shows as one object on a shelf: a store [Game], or a file in the ROM library that isn't one
 * (a homebrew like Apotris). [id] is stable across reloads, so the cursor can follow its item when a row changes.
 */
sealed interface StoreItem {
    val id: String
    val consoleId: String
    val parts: TitleParts
    /** The default version's size (every disc), or the library file's. */
    val size: Long
    /** The name box art is looked up by (No-Intro style, without an extension). */
    val coverName: String

    data class OfGame(val game: Game) : StoreItem {
        override val id: String get() = idOf(game.key)
        override val consoleId: String get() = game.consoleId
        override val parts: TitleParts get() = game.parts
        override val size: Long get() = game.defaultSize
        override val coverName: String
            get() = when {
                consoleId == "steam" || consoleId in AbandonwareCatalog.editions -> game.key.titleKey
                game.defaultRegions.isEmpty() -> game.title
                else -> "${game.title} (${game.defaultRegions.joinToString(", ")})"
            }
    }

    data class OfFile(val file: LibraryFile) : StoreItem {
        override val id: String get() = "file:${file.path}"
        override val consoleId: String get() = file.consoleId
        override val parts: TitleParts get() = TitleParts.of(file.title)
        override val size: Long get() = file.size
        override val coverName: String get() = file.name.substringBeforeLast('.').ifEmpty { file.name }
    }

    /**
     * A game as the download list knows it (Downloads tab): the same id as its [OfGame], so opening it shows the game's
     * page, and its versions load by [download]'s key.
     */
    data class OfDownload(val download: GameDownload) : StoreItem {
        override val id: String get() = idOf(download.key)
        override val consoleId: String get() = download.key.consoleId
        override val parts: TitleParts get() = download.parts
        override val size: Long get() = download.totalBytes
        override val coverName: String get() = RomName.multiDiscBaseName(download.name)
    }

    companion object {
        fun idOf(key: GameKey): String = "game:${key.consoleId}/${key.titleKey}"
    }
}

/** The store game behind an item, if it is one. */
val StoreItem.game: Game? get() = (this as? StoreItem.OfGame)?.game

/** The store game an item is (a shelf's game, a download's game); null for a library file. */
val StoreItem.gameKey: GameKey?
    get() = when (this) {
        is StoreItem.OfGame -> game.key
        is StoreItem.OfDownload -> download.key
        is StoreItem.OfFile -> null
    }
