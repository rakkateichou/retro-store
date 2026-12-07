package com.santiifm.milou.store.state

import com.santiifm.milou.store.abandonware.AbandonwareCatalog

import com.santiifm.milou.data.local.DEFAULT_LIBRARY_ROOT
import com.santiifm.milou.store.StorePrefs
import com.santiifm.milou.store.steam.SteamFilter
import com.santiifm.milou.store.steam.SteamFilters
import com.santiifm.milou.util.Constants

/*
 * The store's settings page (Start): its sections and rows, what the settings are ([SettingsValues], from the
 * preferences and the system), and the inputs, taps and effects that belong to it. The reducer is [SettingsReducer].
 */

/** The page's sections, in L1/R1 order. */
enum class SettingsSection(val title: String) {
    LIBRARY("Library"), ACCESS("Access"), SOUND("Music and screens"), CATALOG("Catalog"), SYSTEM("System files"), ABOUT("About");

    fun step(by: Int): SettingsSection = entries[((ordinal + by) % entries.size + entries.size) % entries.size]
}

/** How a multi-disc game is laid out in the library (the settings store it by name). */
enum class DiscLayout(val title: String) {
    SUBFOLDER("Game folder + .m3u"), FLAT("Discs side by side + .m3u");

    companion object {
        fun of(stored: String): DiscLayout = entries.firstOrNull { it.name == stored } ?: SUBFOLDER
    }
}

/** A console as the settings show it. */
data class ConsoleSetting(
    val id: String,
    val name: String,
    /** The library folder its games go to (null: none, they go to the download folder). */
    val folder: String?,
    /** The owner mapped it to [folder]; otherwise [folder] is the built-in one. */
    val overridden: Boolean,
    /** Its built-in folder (null: none). */
    val builtIn: String?,
) {
    /** Mapped to [to] ("": its built-in folder). */
    fun mappedTo(to: String): ConsoleSetting = copy(folder = to.ifEmpty { builtIn }, overridden = to.isNotEmpty())

    /** It is mapped to [to] ("": its built-in folder). */
    fun holds(to: String): Boolean = if (to.isEmpty()) !overridden else overridden && folder == to
}

/** A BIOS file an install put in the library's `bios` folder: the System files list. */
data class SystemFile(
    val consoleId: String,
    val consoleName: String,
    /** The catalog file it was installed from (its install's key). */
    val fileName: String,
    val title: String,
    /** Where it is, under the library root ("bios/scph1001.bin"). */
    val paths: List<String>,
    val size: Long,
) {
    val key: String get() = "$consoleId/$fileName"
}

/** An entry of About: a source of the store's data or media, a track of its music, the app it grew from. */
data class Credit(val title: String, val by: String, val lines: List<String>)

/** What the settings are now, as the store shows them. Read from the preferences and the system; never guessed. */
data class SettingsValues(
    val loaded: Boolean = false,
    val musicOn: Boolean = true,
    val musicVolume: Int = StorePrefs.MUSIC_VOLUME_DEFAULT,
    val bottomScreen: Boolean = true,
    val libraryMode: Boolean = true,
    val root: String = DEFAULT_LIBRARY_ROOT,
    /** The library folder's document id ("primary:ROMs"), when it is in shared storage. */
    val rootDocId: String? = "primary:ROMs",
    val keepZip: Boolean = true,
    val discLayout: DiscLayout = DiscLayout.SUBFOLDER,
    val allFilesAccess: Boolean = false,
    /** Downloads that run at once; the others wait their turn. */
    val concurrentDownloads: Int = Constants.DEFAULT_CONCURRENT_DOWNLOADS,
    /** The download speed limit in KB/s; infinity (or 0) is none. */
    val speedLimit: Float = Float.POSITIVE_INFINITY,
    /** The download folder's tree, for downloads that don't install into the library; null: none picked. */
    val downloadFolder: String? = null,
    /** The folder granted for frontend refresh, as its tree's document id; null: none. */
    val romsTree: String? = null,
    /** Vita3K ZX is installed: PS Vita games install into it. */
    val vita3kInstalled: Boolean = false,
    /** The grant on Vita3K's storage is kept: installs and removals reach it. */
    val vita3kGranted: Boolean = false,
    val consoles: List<ConsoleSetting> = emptyList(),
    /** The folders a console can be mapped to (ES-DE's platform folders), in order. */
    val folderChoices: List<String> = emptyList(),
    /** Consoles whose catalog a refresh would repair (some of their sources failed, or they have no files yet). */
    val needingRefresh: Set<String> = emptySet(),
    /** Consoles whose refresh runs or waits its turn. */
    val refreshing: Set<String> = emptySet(),
    val systemFiles: List<SystemFile> = emptyList(),
    val credits: List<Credit> = emptyList(),
    val steamAvailable: Boolean = false,
    val steamFilters: SteamFilters = SteamFilters(),
) {
    /** Frontend refresh works: the folder granted is the library folder. */
    val treeGranted: Boolean get() = romsTree != null && romsTree == rootDocId

    /** Downloads go to the download folder, not into the library: install into it is off, or not allowed. */
    val usesDownloadFolder: Boolean get() = !libraryMode || !allFilesAccess

    fun console(id: String): ConsoleSetting? = consoles.firstOrNull { it.id == id }

    companion object {
        const val MUSIC_VOLUME_MAX = StorePrefs.MUSIC_VOLUME_MAX
        const val CONCURRENT_MAX = 5

        /** The speed limit's steps in KB/s, from none (infinity) up. */
        val SPEED_STEPS: List<Float> = listOf(Float.POSITIVE_INFINITY, 256f, 512f, 1024f, 2048f, 5120f, 10240f, 20480f)

        /** The step of [kbs], or the first one above it (a limit set by an older version may be between steps). */
        fun speedStep(kbs: Float): Int =
            if (!kbs.isFinite() || kbs <= 0f) 0
            else SPEED_STEPS.indices.drop(1).firstOrNull { SPEED_STEPS[it] >= kbs } ?: SPEED_STEPS.lastIndex
    }
}

/** A row of the page, by what it sets or does. */
sealed interface SettingsRow {
    val key: String

    data object LibraryMode : SettingsRow { override val key = "library_mode" }
    data object Root : SettingsRow { override val key = "root" }
    data object KeepZip : SettingsRow { override val key = "keep_zip" }
    data object Discs : SettingsRow { override val key = "discs" }
    /** Where downloads go while they don't install into the library. */
    data object DownloadFolder : SettingsRow { override val key = "download_folder" }
    data object Concurrent : SettingsRow { override val key = "concurrent" }
    data object SpeedLimit : SettingsRow { override val key = "speed_limit" }
    data class Folder(val consoleId: String) : SettingsRow { override val key get() = "folder:$consoleId" }

    data object AllFiles : SettingsRow { override val key = "all_files" }
    data object RomsTree : SettingsRow { override val key = "roms_tree" }
    /** The grant on Vita3K ZX's storage, which PS Vita installs and removals need. */
    data object Vita3k : SettingsRow { override val key = "vita3k" }

    data object Music : SettingsRow { override val key = "music" }
    data object Volume : SettingsRow { override val key = "volume" }
    data object BottomScreen : SettingsRow { override val key = "bottom_screen" }

    data class SteamVisibility(val filter: SteamFilter) : SettingsRow { override val key = filter.key }
    data object Steam : SettingsRow { override val key = "steam_library" }
    data object RefreshAll : SettingsRow { override val key = "refresh_all" }
    data class Refresh(val consoleId: String) : SettingsRow { override val key get() = "refresh:$consoleId" }

    data class Bios(val file: SystemFile) : SettingsRow { override val key get() = "bios:${file.key}" }

    data class About(val index: Int) : SettingsRow { override val key get() = "about:$index" }

    companion object {
        /** A section's rows for [v]. */
        fun of(section: SettingsSection, v: SettingsValues): List<SettingsRow> = when (section) {
            SettingsSection.LIBRARY -> listOf(LibraryMode) + (if (v.usesDownloadFolder) listOf(DownloadFolder) else emptyList()) +
                listOf(Root, KeepZip, Discs, Concurrent, SpeedLimit) + v.consoles.map { Folder(it.id) }
            SettingsSection.ACCESS -> listOf(AllFiles, RomsTree, Vita3k)
            SettingsSection.SOUND -> listOf(Music, Volume, BottomScreen)
            SettingsSection.CATALOG -> (if (v.steamAvailable) listOf(Steam) + SteamFilter.entries.map(::SteamVisibility) else emptyList()) + listOf(RefreshAll) + v.consoles.filterNot { it.id in AbandonwareCatalog.editions }.map { Refresh(it.id) }
            SettingsSection.SYSTEM -> v.systemFiles.map { Bios(it) }
            SettingsSection.ABOUT -> v.credits.indices.map { About(it) }
        }
    }
}

/** A system file's removal, planned before A removes it: [plan] is null while it is planned. */
data class SystemRemoval(val file: SystemFile, val plan: RemovalAsk? = null)

/** What a removal would do, as the owner sees it before confirming. */
data class RemovalAsk(
    /** The files that go, with their sizes, under the library root. */
    val goes: List<Pair<String, Long>>,
    /** The files that stay, with why. */
    val stays: List<Pair<String, String>>,
    /** Why it can't go now (it installs, no storage access); null: it can. */
    val blocked: String? = null,
)

/** A message on a row, until the cursor moves: what a pick or a removal came to. */
data class SettingsNotice(val key: String, val text: String)

/** The settings page, open over the store (the top screen's whole and the bottom screen's). */
data class SettingsPage(
    val section: SettingsSection = SettingsSection.LIBRARY,
    /** Each section's cursor: its row by place and key, so it stays on its row when rows come or go. */
    val cursors: Map<SettingsSection, Cursor> = emptyMap(),
    /** The folder picker is open for this row; its answer comes back as [SettingsInput.Picked]. */
    val picking: SettingsRow? = null,
    val removal: SystemRemoval? = null,
    val notice: SettingsNotice? = null,
    /**
     * Each console's folder the owner set ("": its built-in folder) until the preferences have it: the folder is
     * written once the steps rest ([SettingsInput.FolderSet]), and what is read before that doesn't step it back.
     */
    val folders: Map<String, String> = emptyMap(),
) {
    /** The cursor's row of [rows]: on its key if it is still there, else at its place. */
    fun rowIndex(rows: List<SettingsRow>): Int {
        if (rows.isEmpty()) return 0
        val c = cursors[section] ?: return 0
        val at = c.id?.let { id -> rows.indexOfFirst { it.key == id } } ?: -1
        return if (at >= 0) at else c.index.coerceIn(0, rows.size - 1)
    }

    fun row(values: SettingsValues): SettingsRow? = SettingsRow.of(section, values).let { it.getOrNull(rowIndex(it)) }
}

/** The settings' own inputs: what was read, picked or planned. */
sealed interface SettingsInput : StoreInput {
    data class Loaded(val values: SettingsValues) : SettingsInput

    /** A console's folder was written, or failed to be: from now on the preferences say what it is. */
    data class FolderSet(val consoleId: String, val folder: String) : SettingsInput

    /** The folder picker closed: the tree picked ([uri] and its document id), or nulls when it was cancelled. */
    data class Picked(val uri: String?, val docId: String?) : SettingsInput

    /** The store is in front again (back from the system's settings, say): what the system grants is read again. */
    data object Resumed : SettingsInput

    data class RemovalPlanned(val file: SystemFile, val plan: RemovalAsk) : SettingsInput

    data class Notice(val key: String, val text: String) : SettingsInput
}

/** Taps on the settings page (either screen). */
sealed interface SettingsTap : TapTarget {
    data class Section(val section: SettingsSection) : SettingsTap
    /** A row: the cursor goes there and it does what A does. */
    data class Row(val key: String) : SettingsTap
    /** A row's arrows (a slider's, a choice's): the cursor goes there and it steps [by]. */
    data class Step(val key: String, val by: Int) : SettingsTap
    data object Close : SettingsTap
    data object ConfirmRemoval : SettingsTap
    data object CancelRemoval : SettingsTap
}

/** The settings' work: run by [com.santiifm.milou.store.effects.SettingsController], or the activity for [Ask]. */
sealed interface SettingsEffect : Effect {
    data class MusicOn(val on: Boolean) : SettingsEffect
    data class MusicVolume(val step: Int) : SettingsEffect
    data class BottomScreen(val on: Boolean) : SettingsEffect
    data class LibraryMode(val on: Boolean) : SettingsEffect
    data class SteamVisibility(val filter: SteamFilter, val on: Boolean) : SettingsEffect
    data class KeepZip(val on: Boolean) : SettingsEffect
    data class Discs(val layout: DiscLayout) : SettingsEffect
    data class Concurrent(val count: Int) : SettingsEffect
    /** The speed limit in KB/s; infinity is none. */
    data class SpeedLimit(val kbs: Float) : SettingsEffect
    /** A tree the picker granted for the download folder: kept, and made the download folder. */
    data class DownloadTree(val uri: String) : SettingsEffect
    /** Maps [consoleId] to [folder] under the library ("": its built-in folder). */
    data class Folder(val consoleId: String, val folder: String) : SettingsEffect

    /** A tree the picker granted: kept, and made the library folder ([root]) or the frontend refresh folder. */
    data class Tree(val uri: String, val docId: String, val root: String?) : SettingsEffect

    /** The tree picked for Vita3K's storage: kept if it is the whole of it (the waiting PS Vita installs go on). */
    data class Vita3kTree(val uri: String) : SettingsEffect

    /** The page opened, or the store came back: grants, consoles to repair and system files are read again. */
    data object Check : SettingsEffect

    data class Refresh(val consoleIds: List<String>) : SettingsEffect
    data class PlanRemoval(val file: SystemFile) : SettingsEffect
    data class Remove(val file: SystemFile) : SettingsEffect

    /** What only the activity can do: a screen of the system's, on the top screen, back to the page after. */
    sealed interface Ask : SettingsEffect

    /** The folder picker (Android's), opening at [initialDocId]. */
    data class PickFolder(val initialDocId: String?) : Ask

    /** The system's "All files access" page for the app. */
    data object SteamAccess : Ask
    data object AllFilesAccess : Ask

    /** The folder picker, opening at Vita3K ZX's storage. */
    data object PickVita3k : Ask
}
