package com.santiifm.milou.data.library

import android.Manifest
import android.app.Application
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import com.santiifm.milou.core.install.ArchiveEntry
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.withRomInfo
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.repository.SettingsRepository
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.key
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowEnvironment
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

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
class LibraryTestKit(
    val app: Application,
    private val tmp: File,
    val fs: CaseFoldingFileOps = CaseFoldingFileOps(),
    private val archives: Archives = ZipArchives(),
) {
    val roms: File = File(tmp, "ROMs").apply { mkdirs() }
    val db: MilouDatabase = Room.inMemoryDatabaseBuilder(app, MilouDatabase::class.java).allowMainThreadQueries().build()
    val settings = FakeLibrarySettings(roms)
    val locator by lazy { LibraryLocator(app, settings, db.consoleDao()) }
    val scanner by lazy { LibraryScanner(locator, db.consoleDao(), db.libraryDao(), db.psnContentDao()::nameKeyOf) }
    val lock = LibraryLock()
    val installer by lazy {
        LibraryInstaller(
            locator, settings, db.libraryDao(), db.browseDao(), db.consoleDao(), scanner, FrontendNotifier(app), lock, fs,
            archives,
        )
    }
    val queue = FakeRemovalDownloads()
    val remover by lazy {
        LibraryRemover(lock, db.libraryDao(), db.consoleDao(), locator, scanner, FrontendNotifier(app), queue, fs)
    }
    private val downloads = File(tmp, "downloads").apply { mkdirs() }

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

    /** A catalog file of [consoleId], in the database. */
    fun catalog(consoleId: String, fileName: String, size: Long = 16, source: String = "GAME"): DownloadableFileEntity =
        runBlocking {
            val file = DownloadableFileEntity(
                name = "", fileName = fileName, consoleId = consoleId, downloadUrl = "http://127.0.0.1:9/$fileName",
                fileSize = size,
            ).withRomInfo(source)
            db.downloadableFileDao().insertFiles(listOf(file))
            db.browseDao().queuedFile(consoleId, fileName, source)!!
        }

    /** A finished download of [name] holding [size] bytes. */
    fun download(name: String, size: Int = 16): File =
        File(downloads, name).apply { writeBytes(ByteArray(size) { 3 }) }

    /** A finished download of [name], a zip of [entries] (name to size). */
    fun zip(name: String, vararg entries: Pair<String, Int>): File =
        File(downloads, name).apply {
            ZipOutputStream(outputStream()).use { zip ->
                for ((entry, size) in entries) {
                    zip.putNextEntry(ZipEntry(entry))
                    zip.write(ByteArray(size) { 5 })
                    zip.closeEntry()
                }
            }
        }

    /** Installs [source] as [file]'s download. */
    fun install(file: DownloadableFileEntity, source: File): InstallOutcome = runBlocking { installer.install(file, source) }

    /** The recorded files of [file]'s install, relative to the library root, with their flags. */
    fun recorded(file: DownloadableFileEntity): List<String> = runBlocking {
        db.libraryDao().installFiles(file.consoleId, file.fileName)
            .map { "${File(it.path).relativeTo(roms).invariantSeparatorsPath}${if (it.preexisting) " (preexisting)" else ""}" }
            .sorted()
    }

    /** The removal of [file]'s whole title. */
    fun titleOf(file: DownloadableFileEntity) = RemovalScope.Title(file.consoleId, file.title)

    fun plan(scope: RemovalScope): RemovalPlan = runBlocking { remover.plan(scope) }

    fun remove(plan: RemovalPlan): RemovalResult = runBlocking { remover.remove(plan) }

    /** Plans [scope]'s removal and confirms it. */
    fun remove(scope: RemovalScope): RemovalResult = remove(plan(scope))

    fun scan(consoleId: String) = runBlocking { scanner.scanConsole(consoleId) }

    /** [path] relative to the library root ('/'), or as it is when it is outside it. */
    fun rel(path: String): String = File(path).let { f ->
        if (f.absolutePath.startsWith(roms.absolutePath)) f.relativeTo(roms).invariantSeparatorsPath else f.invariantSeparatorsPath
    }

    fun rels(paths: List<String>): List<String> = paths.map(::rel).sorted()

    /** The library entries of a console, relative to the root. */
    fun entries(consoleId: String): List<String> = runBlocking {
        db.libraryDao().allEntries().filter { it.consoleId == consoleId }.map { rel(it.path) }.sorted()
    }

    fun close() = db.close()
}

/**
 * The downloads list as a removal sees it: [listed] is what it shows, [runs] the runs a test keeps going (its own jobs),
 * [discarded] what the removal took off it. A discard stops the download's run and waits for it to end, as the queue's.
 */
class FakeRemovalDownloads : RemovalDownloads {
    val listed = mutableListOf<DownloadItemModel>()
    val runs = ConcurrentHashMap<DownloadKey, Job>()
    val discarded = mutableListOf<DownloadKey>()

    override fun listed(): List<DownloadItemModel> = listed.toList()

    override fun running(key: DownloadKey): Boolean = runs[key]?.isActive == true

    override suspend fun discard(key: DownloadKey) {
        discarded += key
        listed.removeAll { it.key == key }
        runs.remove(key)?.let { it.cancel(); it.join() }
    }
}

/**
 * The real disk, but case-insensitive like the Thor's shared storage (FUSE over casefolded f2fs): a path names the
 * file of any case in its folder. Test machines' disks may be case-sensitive (CI on Linux).
 */
open class CaseFoldingFileOps : FileOps {
    /** The file [file] names, under whatever case it has on disk; null when there is none. */
    fun resolve(file: File): File? {
        if (file.exists()) return file
        val parent = file.parentFile?.let { resolve(it) } ?: return null
        return parent.listFiles()?.firstOrNull { it.name.equals(file.name, ignoreCase = true) }
    }

    override fun exists(file: File) = resolve(file) != null
    override fun isDirectory(file: File) = resolve(file)?.isDirectory == true
    override fun isSymbolicLink(file: File) = resolve(file)?.let { DiskFileOps.isSymbolicLink(it) } == true
    override fun size(file: File) = resolve(file)?.takeIf { it.isFile }?.length() ?: 0L
    override fun list(dir: File) = resolve(dir)?.let { DiskFileOps.list(it) }
    override fun canonical(file: File) = DiskFileOps.canonical(resolve(file) ?: file)
    override fun readText(file: File, max: Long) = resolve(file)?.let { DiskFileOps.readText(it, max) }
    override fun move(from: File, to: File) = DiskFileOps.move(resolve(from) ?: throw IOException("No such file: $from"), to)
    override fun delete(file: File) = resolve(file)?.let { DiskFileOps.delete(it) } ?: false
}

/** Plain zips through java.util.zip: 7-Zip's native library is Android's. */
open class ZipArchives : Archives {
    private fun files(zip: ZipFile) = zip.entries().toList().filterNot { it.isDirectory }

    override fun list(source: File): List<ArchiveItem>? = try {
        ZipFile(source).use { zip -> files(zip).mapIndexed { i, e -> ArchiveItem(i, ArchiveEntry(e.name, e.size)) } }
    } catch (e: IOException) {
        null
    }

    override fun extract(source: File, targets: Map<Int, File>, onProgress: (Float) -> Unit): List<File> =
        ZipFile(source).use { zip ->
            val entries = files(zip)
            targets.map { (i, target) ->
                target.parentFile!!.mkdirs()
                zip.getInputStream(entries[i]).use { input -> target.outputStream().use { input.copyTo(it) } }
                target
            }
        }
}
