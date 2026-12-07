package com.santiifm.milou.data.library

import android.util.Log
import com.santiifm.milou.core.library.RomExtensions
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.platform.ArchivePolicy
import com.santiifm.milou.core.psn.DptStub
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.dao.PsnContentDao
import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lists what is already in the ROM library, so the catalog can show "in library" and avoid duplicates.
 * Files match catalog entries by name ("Game (USA).zip" and "Game (USA).gba" are the same game), including
 * games kept in a folder of their own (bin/cue sets, multi-disc folders).
 *
 * Milou r: only game files count ([RomExtensions]: the platform's ROM extensions, never a save or save state), and a
 * folder only when it holds one. Emulators keep their data in the ROM folders on the Thor (Azahar's `n3ds/nand`,
 * PPSSPP's `psp/PSP`, a melonDS `.ml1` next to the `.nds`), and those used to keep games "in library".
 *
 * Milou r: a PS Vita stub (`.dpt`) counts as the catalog game whose title id it names, whatever it is called (the
 * owner's `GRAVITY RUSH.dpt` is Gravity Rush (USA), PCSA00011), and by its file name only when the catalog has no
 * file of that title id.
 *
 * Milou r: a game whose name the catalog doesn't know counts as the catalog file of its title it most likely is
 * ([LibraryTitles]).
 */
@Singleton
class LibraryScanner internal constructor(
    private val locator: LibraryLocator,
    private val consoleDao: ConsoleDao,
    private val libraryDao: LibraryDao,
    /** A console's catalog name key of a PS Vita title id ([PsnContentDao.nameKeyOf]). */
    private val nameKeyOfTitle: suspend (consoleId: String, titleId: String) -> String? = { _, _ -> null },
) {
    @Inject constructor(locator: LibraryLocator, consoleDao: ConsoleDao, libraryDao: LibraryDao, psn: PsnContentDao) :
        this(locator, consoleDao, libraryDao, psn::nameKeyOf)

    private val mutex = Mutex()
    private val _changes = MutableStateFlow(0L)
    /**
     * Bumped after every scan, so screens can refresh "in library" badges. Milou r: a counter (it was the time in
     * milliseconds, so two bumps in one millisecond were one).
     */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    suspend fun scanAll() = withContext(Dispatchers.IO) {
        if (!locator.hasAllFilesAccess()) return@withContext
        mutex.withLock {
            _scanning.value = true
            try {
                val root = locator.root()
                val consoles = consoleDao.getAllConsoles().first()
                for (console in consoles) scanLocked(console.id, root)
                libraryDao.retainConsoles(consoles.map { it.id })
            } catch (e: Exception) {
                Log.e(TAG, "Library scan failed: ${e.message}", e)
            } finally {
                _scanning.value = false
                markChanged()
            }
        }
    }

    suspend fun scanConsole(consoleId: String) = withContext(Dispatchers.IO) {
        if (!locator.hasAllFilesAccess()) return@withContext
        mutex.withLock {
            try {
                scanLocked(consoleId, locator.root())
            } catch (e: Exception) {
                Log.e(TAG, "Library scan of $consoleId failed: ${e.message}", e)
            }
            markChanged()
        }
    }

    /**
     * Milou r: [consoleId]'s catalog came in or changed (a scrape, Refresh catalog), so its library is scanned again:
     * games are filed by the catalog's titles ([byTitle]) and PS Vita stubs by its title ids, which a scan before the
     * catalog came didn't have.
     */
    suspend fun catalogChanged(consoleId: String) = scanConsole(consoleId)

    private suspend fun scanLocked(consoleId: String, root: File) {
        if (consoleId == "steam") return // GameNative supplies authoritative installation status.
        val platform = locator.platformFor(consoleId)
        if (platform == null) {
            libraryDao.clearConsole(consoleId)
            return
        }
        var entries = entriesIn(File(root, platform.id), platform.id, consoleId)
        if (platform.archivePolicy == ArchivePolicy.EMULATOR_INSTALL) entries = entries.map { byTitleId(it) }
        libraryDao.replaceConsole(consoleId, byTitle(consoleId, entries))
    }

    /**
     * Milou r: [entries] with each one whose name the catalog doesn't know filed under the catalog file of its title
     * that it most likely is ([LibraryTitles]): `Metal Gear Solid (Disc 1) (v1.1)` and its `.bin` and `.cue` are
     * `Metal Gear Solid (USA) (Disc 1) (Rev 1)`. One without a catalog file of its title keeps its own name.
     */
    private suspend fun byTitle(consoleId: String, entries: List<LibraryEntryEntity>): List<LibraryEntryEntity> {
        if (entries.isEmpty()) return entries
        val known = HashSet<String>()
        entries.mapTo(LinkedHashSet()) { it.nameKey }.chunked(MAX_KEYS).forEach { known += libraryDao.knownKeys(consoleId, it) }
        val strays = entries.filter { it.nameKey !in known }
        if (strays.isEmpty()) return entries
        val infos = strays.associate { e -> File(e.path).let { e.path to LibraryTitles.info(it.name, it.isDirectory) } }
        val titles = infos.values.flatMapTo(LinkedHashSet()) { LibraryTitles.titles(it.title) }.toList()
        val byKey = HashMap<String, MutableList<LibraryTitles.Candidate>>()
        titles.chunked(MAX_TITLES).forEach { some ->
            for (f in libraryDao.filesOfTitles(consoleId, some, some.map(LibraryTitles::key).distinct())) {
                byKey.getOrPut(LibraryTitles.key(f.title)) { ArrayList() } +=
                    LibraryTitles.Candidate(f.nameKey, f.fileName.ifEmpty { f.name }, f.disc, f.regionRank, f.flags)
            }
        }
        if (byKey.isEmpty()) return entries
        return entries.map { e ->
            val info = infos[e.path] ?: return@map e
            val candidates = LibraryTitles.titleKeys(info.title).flatMap { byKey[it].orEmpty() }.distinctBy { it.nameKey }
            LibraryTitles.best(info, candidates)?.let { e.copy(nameKey = it) } ?: e
        }
    }

    /** A PS Vita stub [entry], filed under the catalog game of the title id it names (when the catalog has it). */
    private suspend fun byTitleId(entry: LibraryEntryEntity): LibraryEntryEntity {
        val file = File(entry.path)
        if (!DptStub.isStub(file.name) || !file.isFile || file.length() > DptStub.MAX_BYTES) return entry
        val titleId = runCatching { DptStub.titleIdOf(file.readText()) }.getOrNull() ?: return entry
        val nameKey = nameKeyOfTitle(entry.consoleId, titleId)?.takeIf { it.isNotEmpty() } ?: return entry
        return entry.copy(nameKey = nameKey)
    }

    fun markChanged() {
        _changes.update { it + 1 }
    }

    companion object {
        private const val TAG = "LibraryScanner"

        /** Name keys per [LibraryDao.knownKeys] (each is bound twice; SQLite takes 999 arguments). */
        private const val MAX_KEYS = 450

        /** Titles per [LibraryDao.filesOfTitles] (bound as written and in lower case). */
        private const val MAX_TITLES = 400

        /**
         * Milou r: the library entries of the platform folder [dir] ([platformId]'s) for [consoleId], three levels
         * down: each game file ([RomExtensions.isRom]), and each folder that holds one (a game in a folder of its own
         * also counts under the folder's name). Hidden files are skipped.
         */
        fun entriesIn(dir: File, platformId: String, consoleId: String): List<LibraryEntryEntity> =
            ArrayList<LibraryEntryEntity>().also { collect(dir, platformId, consoleId, depth = 0, out = it) }

        /** Adds what [dir] holds to [out]; returns whether that included a game file. */
        private fun collect(dir: File, platformId: String, consoleId: String, depth: Int, out: MutableList<LibraryEntryEntity>): Boolean {
            val children = dir.listFiles() ?: return false
            var found = false
            for (f in children) {
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth >= 2) continue
                    val at = out.size
                    if (collect(f, platformId, consoleId, depth + 1, out)) {
                        out.add(at, LibraryEntryEntity(consoleId, RomName.nameKey(name), f.absolutePath, 0L, f.lastModified()))
                        found = true
                    }
                } else if (RomExtensions.isRom(platformId, name)) {
                    out += LibraryEntryEntity(consoleId, RomName.parse(name).nameKey, f.absolutePath, f.length(), f.lastModified())
                    found = true
                }
            }
            return found
        }
    }
}
