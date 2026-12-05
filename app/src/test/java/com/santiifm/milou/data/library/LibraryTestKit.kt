package com.santiifm.milou.data.library

import android.Manifest
import android.app.Application
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

/** Settings for the library's tests: library mode on, the library root in a temporary folder. */
class FakeLibrarySettings(root: File) : SettingsRepository {
    override val downloadDirectory = MutableStateFlow("")
    override val separateByConsole = MutableStateFlow(true)
    override val limitSpeed = MutableStateFlow(Float.POSITIVE_INFINITY)
    override val autoUnzip = MutableStateFlow(true)
    override val concurrentDownloads = MutableStateFlow(3)
    override val consoleDownloadDirectories = MutableStateFlow(emptyMap<String, String>())

    override suspend fun updateDownloadDirectory(path: String) = emptyPreferences()
    override suspend fun setSeparateByConsole(enabled: Boolean) = emptyPreferences()
    override suspend fun setLimitSpeed(limit: Float) = emptyPreferences()
    override suspend fun setAutoUnzip(enabled: Boolean) = emptyPreferences()
    override suspend fun setConcurrentDownloads(count: Int) = emptyPreferences()
    override suspend fun updateConsoleDownloadDirectory(consoleId: String, path: String) {}

    override val libraryMode = MutableStateFlow(true)
    override val libraryRoot = MutableStateFlow(root.absolutePath)
    override val keepZip = MutableStateFlow(true)
    override val discLayout = MutableStateFlow("SUBFOLDER")
    override val platformOverrides = MutableStateFlow(emptyMap<String, String>())
    override val browseFilter = MutableStateFlow("")
    override val browseGrid = MutableStateFlow(true)
    override val romsTreeUri = MutableStateFlow("")

    override suspend fun setLibraryMode(enabled: Boolean) { libraryMode.value = enabled }
    override suspend fun setLibraryRoot(path: String) { libraryRoot.value = path }
    override suspend fun setKeepZip(enabled: Boolean) { keepZip.value = enabled }
    override suspend fun setDiscLayout(layout: String) { discLayout.value = layout }
    override suspend fun setPlatformOverride(consoleId: String, platformId: String) {
        platformOverrides.value = platformOverrides.value + (consoleId to platformId)
    }
    override suspend fun setBrowseFilter(encoded: String) {}
    override suspend fun setBrowseGrid(grid: Boolean) {}
    override suspend fun setRomsTreeUri(uri: String) {}
}

/**
 * The library's real parts over an in-memory database (Robolectric), with the library root in [tmp]: settings, the
 * locator, the scanner. With the all-files grant, which [LibraryLocator.hasAllFilesAccess] checks against the first
 * shared storage volume (there has to be one).
 */
class LibraryTestKit(val app: Application, tmp: File) {
    val roms: File = File(tmp, "ROMs").apply { mkdirs() }
    val db: MilouDatabase = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    val settings = FakeLibrarySettings(roms)
    val locator by lazy { LibraryLocator(app, settings, db.consoleDao()) }
    val scanner by lazy { LibraryScanner(locator, db.consoleDao(), db.libraryDao()) }

    init {
        ShadowEnvironment.addExternalDir(File(tmp, "storage").apply { mkdirs() }.absolutePath)
        shadowOf(app).grantPermissions(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
    }

    /** Adds consoles by id (milou's ids: "nintendo_nintendo_ds"...). */
    fun consoles(vararg ids: String) = runBlocking {
        db.manufacturerDao().insertManufacturer(ManufacturerEntity("m", "M"))
        ids.forEach { db.consoleDao().insertConsole(ConsoleEntity(it, it, "m", "[]")) }
    }

    /** A file under the library root, with [size] bytes. */
    fun file(path: String, size: Int = 16): File =
        File(roms, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size) { 7 }) }

    fun close() = db.close()
}
