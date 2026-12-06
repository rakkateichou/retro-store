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
     * Milou r: [consoleId]'s catalog came in or changed (a scrape, Refresh catalog). A console whose emulator installs
     * the games (PS Vita) is scanned again: its stubs are filed by the catalog's title ids, which a scan before the
     * catalog came didn't have.
     */
    suspend fun catalogChanged(consoleId: String) {
        if (locator.platformFor(consoleId)?.archivePolicy == ArchivePolicy.EMULATOR_INSTALL) scanConsole(consoleId)
    }

    private suspend fun scanLocked(consoleId: String, root: File) {
        val platform = locator.platformFor(consoleId)
        if (platform == null) {
            libraryDao.clearConsole(consoleId)
            return
        }
        var entries = entriesIn(File(root, platform.id), platform.id, consoleId)
        if (platform.archivePolicy == ArchivePolicy.EMULATOR_INSTALL) entries = entries.map { byTitleId(it) }
        libraryDao.replaceConsole(consoleId, entries)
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
