package com.santiifm.milou.store.state

import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.LibraryFile
import com.santiifm.milou.store.model.ShelfKind
import com.santiifm.milou.store.model.StoreItem

/** Small stores for the reducer's and the views' tests. */
object StoreFixtures {
    const val PSP = "sony_playstation_portable"
    const val SNES = "nintendo_super_nintendo_entertainment_system"
    const val GBA = "nintendo_gameboy_advance"
    const val PSX = "sony_playstation"

    fun game(consoleId: String, title: String, size: Long = 100_000_000L, owned: Boolean = false, versions: Int = 1) = Game(
        key = GameKey(consoleId, title.lowercase()),
        title = title,
        displayTitle = title,
        defaultFileId = title.hashCode().toLong(),
        defaultRegions = listOf("USA"),
        defaultSize = size,
        versionCount = versions,
        fileCount = versions,
        otherCount = 0,
        hasAchievements = false,
        owned = owned,
    )

    fun shelf(kind: ShelfKind, title: String, consoleId: String?, vararg titles: String) = ShelfRow(
        key = "$kind:${consoleId ?: title}",
        kind = kind,
        title = title,
        consoleId = consoleId,
        items = titles.map { StoreItem.OfGame(game(consoleId ?: PSP, it)) },
    )

    fun apotris() = LibraryFile(GBA, "Apotris.gba", "Apotris", "/sdcard/ROMs/gba/Apotris.gba", 600_000L, isFolder = false)

    val featured = listOf(game(PSP, "WipEout Pure"), game(SNES, "Chrono Trigger"), game(PSP, "LocoRoco"))

    val shelves = listOf(
        shelf(ShelfKind.FEATURED, "Featured", null, "WipEout Pure", "LocoRoco", "Patapon", "Daxter", "Lumines"),
        shelf(ShelfKind.CONSOLE, "PlayStation Portable", PSP, *(1..12).map { "PSP Game $it" }.toTypedArray()),
        shelf(ShelfKind.CONSOLE, "Super Nintendo", SNES, "Chrono Trigger", "Super Metroid", "EarthBound"),
    )

    /** A loaded store: three featured games, three shelves. */
    fun loaded(): StoreState = StoreReducer.reduce(
        StoreState(),
        StoreInput.CatalogLoaded(featured, shelves, emptyList(), emptyList(), emptyList()),
    ).state
}
