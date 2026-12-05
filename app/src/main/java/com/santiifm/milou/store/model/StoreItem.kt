package com.santiifm.milou.store.model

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
            get() = if (game.defaultRegions.isEmpty()) game.title else "${game.title} (${game.defaultRegions.joinToString(", ")})"
    }

    data class OfFile(val file: LibraryFile) : StoreItem {
        override val id: String get() = "file:${file.path}"
        override val consoleId: String get() = file.consoleId
        override val parts: TitleParts get() = TitleParts.of(file.title)
        override val size: Long get() = file.size
        override val coverName: String get() = file.name.substringBeforeLast('.').ifEmpty { file.name }
    }

    companion object {
        fun idOf(key: GameKey): String = "game:${key.consoleId}/${key.titleKey}"
    }
}

/** The store game behind an item, if it is one. */
val StoreItem.game: Game? get() = (this as? StoreItem.OfGame)?.game

val StoreItem.gameKey: GameKey? get() = game?.key
