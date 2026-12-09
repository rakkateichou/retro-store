package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.RemovalAsk
import com.santiifm.milou.store.state.SettingsRow
import com.santiifm.milou.store.state.SettingsSection
import com.santiifm.milou.store.state.SettingsValues
import com.santiifm.milou.store.state.StoreState
import java.io.File
import com.santiifm.milou.store.steam.SteamFilter
import java.net.URLDecoder

/** What a row's right side is. */
enum class SettingKind { TOGGLE, SLIDER, CHOICE, ACTION, INFO }

/** A mark by a row's value: done (a check), wants attention (an amber dot), under way (a spinner). */
enum class SettingMark { OK, ATTENTION, BUSY }

/** One row of the settings page, as both screens draw it. */
data class SettingRowModel(
    val key: String,
    val title: String,
    val value: String?,
    val kind: SettingKind,
    val on: Boolean = false,
    /** A slider's step, of [SettingsValues.MUSIC_VOLUME_MAX]. */
    val step: Int = 0,
    val mark: SettingMark? = null,
    /** The value is the owner's own choice (a console folder they mapped). */
    val own: Boolean = false,
    /** It does nothing now (the volume while the music is off): drawn faint. */
    val dim: Boolean = false,
    /** What the row does, for the bottom screen. */
    val help: String,
    /** More lines for the bottom screen (a credit's). */
    val lines: List<String> = emptyList(),
)

/** The settings page for the top screen (pure): the section tabs, the rows, the cursor's row, its notice. */
data class SettingsModel(
    val section: SettingsSection,
    val rows: List<SettingRowModel>,
    val focus: Int,
    val notice: String?,
    /** The focused system file's removal, once planned; [removing] while it is planned. */
    val removal: RemovalAsk?,
    val removing: Boolean,
    /** Said when the section has no rows. */
    val empty: String?,
) {
    val focused: SettingRowModel? get() = rows.getOrNull(focus)

    companion object {
        fun of(state: StoreState): SettingsModel? {
            val page = state.settings ?: return null
            val v = state.data.settings
            val rows = SettingsRow.of(page.section, v)
            val focus = page.rowIndex(rows)
            val key = rows.getOrNull(focus)?.key
            val removal = page.removal?.takeIf { key == SettingsRow.Bios(it.file).key }
            return SettingsModel(
                section = page.section,
                rows = rows.map { row(it, v) },
                focus = focus,
                notice = page.notice?.takeIf { it.key == key }?.text,
                removal = removal?.plan,
                removing = removal != null && removal.plan == null,
                empty = when {
                    rows.isNotEmpty() || !v.loaded -> null
                    page.section == SettingsSection.SYSTEM -> "No system files in the library. BIOS files the store installs are listed here."
                    else -> null
                },
            )
        }

        /** "No limit", "512 KB/s", "2 MB/s". */
        fun speedText(kbs: Float): String = when {
            !kbs.isFinite() || kbs <= 0f -> "No limit"
            kbs < 1024f -> "${kbs.toInt()} KB/s"
            else -> "${(kbs / 1024f).let { if (it % 1f == 0f) it.toInt().toString() else "%.1f".format(it) }} MB/s"
        }

        /** A picked tree's folder as the owner knows it: "Download/Games" for primary:Download/Games. */
        fun folderName(uri: String): String {
            val id = URLDecoder.decode(uri.substringAfterLast("/tree/", "").substringBefore('/'), "UTF-8")
            return id.substringAfter(':').ifEmpty { id }.ifEmpty { uri }
        }

        fun row(row: SettingsRow, v: SettingsValues): SettingRowModel = when (row) {
            SettingsRow.LibraryMode -> SettingRowModel(
                row.key, "Install into the ROM library", null, SettingKind.TOGGLE, on = v.libraryMode,
                help = "Games go straight into the library folder, in the folders Cocoon, ES-DE and Daijishō read " +
                    "(ROMs/<platform>). Off: they go to the download folder.",
            )
            SettingsRow.DownloadFolder -> SettingRowModel(
                row.key, "Download folder", v.downloadFolder?.let(::folderName) ?: "No folder picked", SettingKind.ACTION,
                mark = if (v.downloadFolder == null) SettingMark.ATTENTION else null,
                help = "Where games go while they don't install into the library (install is off, or all files " +
                    "access isn't granted). A picks the folder.",
            )
            SettingsRow.Concurrent -> SettingRowModel(
                row.key, "Downloads at once", "${v.concurrentDownloads}", SettingKind.CHOICE,
                help = "How many downloads run at the same time, from 1 to ${SettingsValues.CONCURRENT_MAX}; the " +
                    "others wait their turn. Left and Right change it.",
            )
            SettingsRow.SpeedLimit -> SettingRowModel(
                row.key, "Speed limit", speedText(v.speedLimit), SettingKind.CHOICE,
                help = "The most all downloads together may take. Left and Right change it.",
            )
            SettingsRow.Root -> SettingRowModel(
                row.key, "Library folder", v.root, SettingKind.ACTION,
                help = "A picks the folder. Frontends like Cocoon are told about new games in the folder picked.",
            )
            SettingsRow.KeepZip -> SettingRowModel(
                row.key, "Keep .zip for cartridge systems", null, SettingKind.TOGGLE, on = v.keepZip,
                help = "RetroArch and most emulators of cartridge systems read zips. Off: always unpacked.",
            )
            SettingsRow.Discs -> SettingRowModel(
                row.key, "Multi-disc games", v.discLayout.title, SettingKind.CHOICE,
                help = "Each multi-disc game in a folder of its own, or its discs side by side in the console's folder. " +
                    "Either way an .m3u lists the discs.",
            )
            is SettingsRow.Folder -> {
                val c = v.console(row.consoleId)
                SettingRowModel(
                    row.key, c?.name ?: row.consoleId,
                    c?.folder?.let { File(v.root).name + "/" + it } ?: "Download/Milou",
                    SettingKind.CHOICE, own = c?.overridden == true,
                    help = "Where this console's games go. Left and Right: ES-DE's folders (the first is the " +
                        "built-in one). A: a folder of your own in the library folder.",
                )
            }
            SettingsRow.AllFiles -> SettingRowModel(
                row.key, "All files access", if (v.allFilesAccess) "Granted" else "Not granted", SettingKind.ACTION,
                mark = if (v.allFilesAccess) SettingMark.OK else SettingMark.ATTENTION,
                help = "Needed to install games into the library folder and to remove them. Without it downloads go to " +
                    "the download folder. A opens the system's page for it.",
            )
            SettingsRow.RomsTree -> SettingRowModel(
                row.key, "Frontend refresh", v.romsTree?.substringAfter(':') ?: "No folder picked", SettingKind.ACTION,
                mark = if (v.treeGranted) SettingMark.OK else SettingMark.ATTENTION,
                help = "Pick the library folder once, and Cocoon shows a new game about 15 seconds after it is " +
                    "installed (otherwise at its next scan, which can take hours).",
            )
            SettingsRow.Vita3k -> SettingRowModel(
                row.key, "Vita3K storage",
                when {
                    !v.vita3kInstalled -> "Vita3K ZX isn't installed"
                    v.vita3kGranted -> "Allowed"
                    else -> "Not allowed"
                },
                SettingKind.ACTION,
                mark = when {
                    !v.vita3kInstalled -> null
                    v.vita3kGranted -> SettingMark.OK
                    else -> SettingMark.ATTENTION
                },
                help = vita3kRowState(v.vita3kInstalled, v.vita3kGranted, problem = null).text +
                    if (v.vita3kInstalled) " A opens the list." else "",
            )
            SettingsRow.Music -> SettingRowModel(
                row.key, "Music", null, SettingKind.TOGGLE, on = v.musicOn,
                help = "Background music while the store is open. It fades for trailers with sound.",
            )
            SettingsRow.Volume -> SettingRowModel(
                row.key, "Music volume", "${v.musicVolume}", SettingKind.SLIDER, step = v.musicVolume, dim = !v.musicOn,
                help = "Left and Right set the music's volume, from 0 to ${SettingsValues.MUSIC_VOLUME_MAX}.",
            )
            SettingsRow.BottomScreen -> SettingRowModel(
                row.key, "Bottom screen", null, SettingKind.TOGGLE, on = v.bottomScreen,
                help = "The store on the bottom screen while it is open: the game under the cursor, its versions, the " +
                    "keyboard. Off: the bottom screen stays as it is.",
            )
            is SettingsRow.SteamVisibility -> when (row.filter) {
                SteamFilter.HIGH_REQUIREMENTS -> SettingRowModel(row.key, "Hide demanding Steam games", null,
                    SettingKind.TOGGLE, on = row.filter in v.steamFilters.hidden,
                    help = "Hide Steam games with demanding minimum PC requirements from browsing and recommendations. Installed games stay available in your library and search.")
                SteamFilter.MULTIPLAYER_ONLY -> SettingRowModel(row.key, "Hide multiplayer-only Steam games", null,
                    SettingKind.TOGGLE, on = row.filter in v.steamFilters.hidden,
                    help = "Hide multiplayer-only Steam games from browsing and recommendations. Installed games stay available in your library and search.")
            }
            SettingsRow.Steam -> SettingRowModel(row.key, "Steam library", "Manage in GameNative", SettingKind.ACTION,
                help = "Connect your signed-in Steam library. GameNative handles downloads, and installed games get a Cocoon shortcut.")
            SettingsRow.RefreshAll -> SettingRowModel(
                row.key, "Refresh every console", null, SettingKind.ACTION,
                mark = if (v.refreshing.isNotEmpty()) SettingMark.BUSY else null,
                help = "Every console's catalog again, one after the other. It goes on if you leave the store.",
            )
            is SettingsRow.Refresh -> SettingRowModel(
                row.key, v.console(row.consoleId)?.name ?: row.consoleId, null, SettingKind.ACTION,
                mark = when (row.consoleId) {
                    in v.refreshing -> SettingMark.BUSY
                    in v.needingRefresh -> SettingMark.ATTENTION
                    else -> null
                },
                help = if (row.consoleId in v.needingRefresh) {
                    "Some of this console's catalog didn't come in. A gets what is missing again."
                } else {
                    "A gets this console's catalog again, for games its sources added since."
                },
            )
            is SettingsRow.Bios -> SettingRowModel(
                row.key, row.file.title, "${row.file.consoleName} · ${StoreSize.text(row.file.size)}", SettingKind.ACTION,
                help = row.file.paths.joinToString("\n") +
                    "\n\nA shows what removing it does; A again removes it. Files that were there before stay.",
            )
            is SettingsRow.About -> v.credits.getOrNull(row.index).let { c ->
                SettingRowModel(
                    row.key, c?.title.orEmpty(), c?.by?.ifEmpty { null }, SettingKind.INFO,
                    help = c?.lines?.joinToString("\n").orEmpty(), lines = c?.lines.orEmpty(),
                )
            }
        }
    }
}
