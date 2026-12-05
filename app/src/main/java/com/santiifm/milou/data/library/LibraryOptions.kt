package com.santiifm.milou.data.library

import com.santiifm.milou.core.install.LibraryPaths
import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.data.local.DEFAULT_LIBRARY_ROOT
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/** A console and the library folder its games go to (null: none, they go to Download/Milou). */
data class ConsoleFolder(val consoleId: String, val consoleName: String, val folder: String?, val overridden: Boolean)

/**
 * Milou r: what the ROM library's settings do, for both settings screens (the old Settings > ROM library and the
 * store's): the library folder, the console folders, the scans they start.
 */
@Singleton
class LibraryOptions @Inject constructor(
    private val settings: SettingsRepository,
    private val locator: LibraryLocator,
    private val scanner: LibraryScanner,
    consoleDao: ConsoleDao,
) {
    /** Every console, by name, with the folder its games go to. */
    val folders: Flow<List<ConsoleFolder>> = combine(consoleDao.getAllConsoles(), settings.platformOverrides) { consoles, overrides ->
        consoles.sortedBy { it.name.lowercase() }.map { c ->
            val o = overrides[c.id]
            ConsoleFolder(c.id, c.name, PlatformCatalog.forConsole(c.id, c.name, o)?.id, o != null)
        }
    }

    fun hasAllFilesAccess(): Boolean = locator.hasAllFilesAccess()

    /** Why [path] can't be the library folder, or null when it can. */
    fun rootError(path: String): String? =
        if (!clean(path).startsWith("/")) "Use a full path, like $DEFAULT_LIBRARY_ROOT" else null

    /** Makes [path] the library folder (see [rootError]) and scans it. */
    suspend fun setRoot(path: String) {
        if (rootError(path) != null) return
        settings.setLibraryRoot(clean(path))
        scanner.scanAll()
    }

    /** Maps a console to another library folder; blank goes back to the built-in one. Its folder is scanned. */
    suspend fun setFolder(consoleId: String, folder: String) {
        settings.setPlatformOverride(consoleId, LibraryPaths.sanitizeFolder(folder))
        locator.forget()
        scanner.scanConsole(consoleId)
    }

    suspend fun rescan() = scanner.scanAll()

    private fun clean(path: String) = path.trim().trimEnd('/')
}
