package com.santiifm.milou.store.effects

import com.santiifm.milou.core.install.DiscLayout
import com.santiifm.milou.core.install.DiskView
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.InstallPlanner
import com.santiifm.milou.core.platform.ArchivePolicy
import com.santiifm.milou.data.library.DiskFileOps
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import com.santiifm.milou.data.repository.SettingsRepository
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameFacts
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.Version
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: what the library has of a game, by who put it there (the installs and their files) rather than by names
 * alone. A version is installed when every disc of it is; a disc is when its install's game files are on disk, or,
 * for games put in by hand, when the library has a file or folder of the disc's name. So one disc of three, the
 * playlist of two, or the game folder they share doesn't make a version installed, and a disc extracted under names
 * of its own does. A version is in the place its discs share (a file, or the game's folder), or at its playlist when
 * they lie apart (the flat layout); it installs where [InstallPlanner.folderOf] says its discs go.
 */
@Singleton
class InstallFacts internal constructor(
    private val libraryDao: LibraryDao,
    private val consoleDao: ConsoleDao,
    private val locator: LibraryLocator,
    private val settings: SettingsRepository,
    private val disk: DiskView,
) {
    @Inject constructor(libraryDao: LibraryDao, consoleDao: ConsoleDao, locator: LibraryLocator, settings: SettingsRepository) :
        this(libraryDao, consoleDao, locator, settings, DiskFileOps)

    /** [versions] with [Version.inLibrary] set when the library has the whole version, and the discs it has. */
    suspend fun mark(consoleId: String, versions: GameVersions): GameVersions {
        val owned = owned(consoleId, versions)
        fun Version.marked() = copy(
            inLibrary = key in owned.places,
            present = discs.map { it.fileName }.filterTo(HashSet()) { it in owned.discs },
        )
        // Another of its files the library has (an aftermarket build, a hack) is one of its versions to the owner.
        val (had, rest) = versions.others.map { it.marked() }.partition { it.inLibrary || it.present.isNotEmpty() }
        return GameVersions(versions.versions.map { it.marked() } + had, rest)
    }

    /**
     * Where a console's games go, as the library maps it (the owner's folder for the console, if they chose one): its
     * platform's folder, or for a console without one its download folder; null when its emulator installs them, or
     * when library install is off or lacks storage access (downloads then go to the download folder the owner picked).
     */
    suspend fun consoleFolder(consoleId: String): String? {
        if (!locator.libraryModeActive()) return null
        val root = locator.root()
        val base = root.parentFile ?: root
        val platform = locator.platformFor(consoleId) ?: return relative(base, fallbackOf(consoleId))
        if (platform.archivePolicy == ArchivePolicy.EMULATOR_INSTALL) return null
        return relative(base, File(root, platform.id))
    }

    /**
     * Where each version installs, and where the library has the versions it has whole. Nowhere to install to when
     * library install is off or lacks storage access: the download goes to the download folder, not the library.
     */
    suspend fun of(consoleId: String, versions: GameVersions): GameFacts {
        val libraryActive = locator.libraryModeActive()
        val root = locator.root()
        val base = root.parentFile ?: root
        val platform = locator.platformFor(consoleId)
        val layout = runCatching { DiscLayout.valueOf(settings.discLayout.first()) }.getOrDefault(DiscLayout.SUBFOLDER)
        // A console without a library folder: its files go to the download folder (rom packs and the like).
        val unmapped = if (platform == null) relative(base, fallbackOf(consoleId)) else null
        fun installsTo(v: Version?): String? {
            if (!libraryActive) return null
            platform ?: return unmapped
            val first = v?.discs?.firstOrNull() ?: return relative(base, File(root, platform.id))
            return InstallPlanner.folderOf(platform, first.fileName, layout)?.let { relative(base, File(root, it)) }
        }
        val all = versions.versions + versions.others
        return GameFacts(
            installsTo = installsTo(versions.default),
            installed = owned(consoleId, versions).places,
            installsToOf = all.mapNotNull { v -> installsTo(v)?.let { v.key to it } }.toMap(),
        )
    }

    private suspend fun fallbackOf(consoleId: String): File =
        locator.fallbackDir(consoleDao.getConsoleById(consoleId)?.name ?: consoleId)

    /** What the library has of a game: where each version it has whole is, and the discs it has. */
    private class Owned(
        /** By [Version.key]. */
        val places: Map<String, String>,
        /** By [com.santiifm.milou.store.model.CatalogFile.fileName]. */
        val discs: Set<String>,
    )

    private suspend fun owned(consoleId: String, versions: GameVersions): Owned {
        val all = versions.versions + versions.others
        val discs = all.flatMap { it.discs }
        if (discs.isEmpty()) return Owned(emptyMap(), emptySet())
        val root = locator.root()
        val base = root.parentFile ?: root

        // What the installs of the discs put in place, as long as it is still there (a removal hides its files first).
        val installs = discs.map { it.fileName }.distinct().chunked(MAX_ARGS)
            .flatMap { libraryDao.installsOf(consoleId, it) }
        val recorded = installs.associate { install ->
            install.fileName to libraryDao.installFiles(consoleId, install.fileName).filter { disk.exists(File(it.path)) }
        }
        val gameFiles = recorded.mapValues { (_, rows) -> rows.filter { it.kind !in NOT_THE_GAME }.map { File(it.path) } }
            .filterValues { it.isNotEmpty() }
        val playlists = recorded.mapValues { (_, rows) -> rows.filter { it.kind == FileKind.PLAYLIST.name }.map { File(it.path) } }

        // Games put in by hand: the library's files and folders named like the discs, and the versions' playlists (as
        // long as they are there: one deleted by hand stays in the library's list until the next scan).
        val names = (discs.map { it.nameKey } + all.map { VersionGrouper.versionKey(it.key) }).distinct()
        val entries: Map<String, List<LibraryEntryEntity>> = names.chunked(MAX_ARGS)
            .flatMap { libraryDao.entriesForKeys(consoleId, it) }
            .filter { disk.exists(File(it.path)) }
            .groupBy { it.nameKey }

        val present = discs.associate { d -> d.fileName to (gameFiles[d.fileName] ?: entries[d.nameKey]?.map { File(it.path) }) }
        val places = LinkedHashMap<String, String>()
        for (v in all) {
            if (v.discs.isEmpty()) continue
            val files = v.discs.map { present[it.fileName] }
            if (files.any { it.isNullOrEmpty() }) continue
            val tops = files.flatMap { it.orEmpty() }.map { placeOf(base, root, it) }.distinct()
            val playlist = v.discs.firstNotNullOfOrNull { playlists[it.fileName]?.firstOrNull() }
                ?: entries[VersionGrouper.versionKey(v.key)]?.firstOrNull { it.path.endsWith(".m3u", ignoreCase = true) }
                    ?.let { File(it.path) }
            places[v.key] = tops.singleOrNull() ?: playlist?.let { placeOf(base, root, it) } ?: tops.first()
        }
        return Owned(places, present.filterValues { !it.isNullOrEmpty() }.keys)
    }

    companion object {
        /** SQLite's limit on bound arguments is 999 on older Androids. */
        private const val MAX_ARGS = 900

        /** Recorded files that don't make a disc installed: the game's playlist, a readme. */
        private val NOT_THE_GAME = setOf(FileKind.PLAYLIST.name, FileKind.JUNK.name)

        /** "ROMs/psx" for [file] under [base]; the absolute path when it isn't under it. */
        fun relative(base: File, file: File): String {
            val path = file.absolutePath
            val under = path.startsWith(base.absolutePath + File.separator)
            return (if (under) path.substring(base.absolutePath.length + 1) else path).replace('\\', '/')
        }

        /**
         * Where the library has a file, as the bottom screen shows it: the file or the game folder directly in the
         * console's folder ("ROMs/psx/Final Fantasy VII (USA)" for a disc inside that folder); outside the library
         * root (a rom pack), the file itself.
         */
        fun placeOf(base: File, root: File, file: File): String {
            val rootPath = root.absolutePath
            if (!file.absolutePath.startsWith(rootPath + File.separator)) return relative(base, file)
            var f = file
            while (true) {
                val console = f.parentFile?.parentFile ?: break
                if (console.absolutePath == rootPath) break
                f = f.parentFile ?: break
            }
            return relative(base, f)
        }
    }
}
