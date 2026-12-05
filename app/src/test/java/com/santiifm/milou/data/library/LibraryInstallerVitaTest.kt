package com.santiifm.milou.data.library

import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.withRomInfo
import com.santiifm.milou.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment
import java.io.File

/**
 * A finished PS Vita download put into the library the way DownloadService does it: nothing may land in the ROMs
 * folder (a `.pkg` in `ROMs/psvita` is a Cocoon game that doesn't start). The PKG goes to the Vita installer
 * ([VitaInstaller.stage]), which Vita3K installs it from; the stub comes once it has (VitaInstallerTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryInstallerVitaTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication()
    private val db = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()

    @After
    fun tearDown() = db.close()

    private lateinit var roms: File
    private lateinit var file: DownloadableFileEntity
    private lateinit var pkg: File

    private fun installer(emulatorInstall: (suspend (DownloadableFileEntity, File) -> InstallOutcome)?): LibraryInstaller {
        // The installer tells frontends about what it wrote through shared storage: there has to be a volume.
        ShadowEnvironment.addExternalDir(tmp.newFolder("storage").absolutePath)
        roms = tmp.newFolder("ROMs")
        val settings = Settings(roms)
        runBlocking {
            db.manufacturerDao().insertManufacturer(ManufacturerEntity("sony", "Sony"))
            db.consoleDao().insertConsole(ConsoleEntity(VITA, "Playstation Vita", "sony", "[]"))
        }
        file = DownloadableFileEntity(
            name = "", fileName = "Gravity Rush (USA).pkg", consoleId = VITA,
            downloadUrl = "http://zeus.dl.playstation.net/cdn/UP9000/PCSA00011_00/file.pkg", fileSize = 4,
        ).withRomInfo("GAME")
        pkg = tmp.newFile("download.pkg").apply { writeBytes(byteArrayOf(0x7f, 0x50, 0x4b, 0x47)) }
        val locator = LibraryLocator(app, settings, db.consoleDao())
        val scanner = LibraryScanner(locator, db.consoleDao(), db.libraryDao())
        return if (emulatorInstall == null) LibraryInstaller(
            locator, settings, db.libraryDao(), db.browseDao(), db.consoleDao(), scanner, FrontendNotifier(app), LibraryLock(),
            SevenZipArchives(),
        ) else LibraryInstaller(
            locator, settings, db.libraryDao(), db.browseDao(), db.consoleDao(), scanner, FrontendNotifier(app), LibraryLock(),
            DiskFileOps, SevenZipArchives(), emulatorInstall,
        )
    }

    @Test
    fun `a PKG goes to the Vita installer, not into ROMs`() = runBlocking {
        val given = mutableListOf<Pair<String, File>>()
        val installer = installer { f, source -> given += f.fileName to source; InstallOutcome.Staged(VitaInstaller.READY) }

        val outcome = installer.install(file, pkg)

        assertEquals(InstallOutcome.Staged(VitaInstaller.READY), outcome)
        assertEquals(listOf("Gravity Rush (USA).pkg" to pkg), given)
        assertEquals("nothing in the library", emptyList<String>(), roms.walk().filter { it.isFile }.map { it.path }.toList())
        assertNull("no install recorded: that is the stub's, once Vita3K has the game", db.libraryDao().install(VITA, file.fileName))
    }

    @Test
    fun `without the Vita installer the install fails, and the download is left as it was`() = runBlocking {
        val installer = installer(null)

        val outcome = installer.install(file, pkg)

        assertEquals(InstallOutcome.Failed("Nothing here installs this console's games"), outcome)
        assertEquals(emptyList<String>(), roms.walk().filter { it.isFile }.map { it.path }.toList())
        assertTrue(pkg.isFile && pkg.length() == 4L)
        assertNull(db.libraryDao().install(VITA, file.fileName))
    }

    private class Settings(roms: File) : SettingsRepository {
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
        override val libraryRoot = MutableStateFlow(roms.absolutePath)
        override val keepZip = MutableStateFlow(true)
        override val discLayout = MutableStateFlow("SUBFOLDER")
        override val platformOverrides = MutableStateFlow(emptyMap<String, String>())
        override val browseFilter = MutableStateFlow("")
        override val browseGrid = MutableStateFlow(true)
        override val romsTreeUri = MutableStateFlow("")

        override suspend fun setLibraryMode(enabled: Boolean) {}
        override suspend fun setLibraryRoot(path: String) {}
        override suspend fun setKeepZip(enabled: Boolean) {}
        override suspend fun setDiscLayout(layout: String) {}
        override suspend fun setPlatformOverride(consoleId: String, platformId: String) {}
        override suspend fun setBrowseFilter(encoded: String) {}
        override suspend fun setBrowseGrid(grid: Boolean) {}
        override suspend fun setRomsTreeUri(uri: String) {}
    }

    private companion object {
        const val VITA = "sony_playstation_vita"
    }
}
