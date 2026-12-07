package com.santiifm.milou.store.effects

import com.santiifm.milou.store.steam.SteamFilter
import com.santiifm.milou.store.steam.SteamLibrary
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.KeepReason
import com.santiifm.milou.core.install.LibraryPaths
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.LibraryOptions
import com.santiifm.milou.data.library.LibraryRemover
import com.santiifm.milou.data.library.LibraryScanner
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.data.library.VitaGrant
import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.repository.SettingsRepository
import com.santiifm.milou.store.StorePrefs
import com.santiifm.milou.store.audio.MusicTracks
import com.santiifm.milou.store.boot.CatalogBootstrap
import com.santiifm.milou.store.screen2.CompanionPrefs
import com.santiifm.milou.store.state.ConsoleSetting
import com.santiifm.milou.store.state.Credits
import com.santiifm.milou.store.state.DiscLayout
import com.santiifm.milou.store.state.RemovalAsk
import com.santiifm.milou.store.state.SettingsValues
import com.santiifm.milou.store.state.SystemFile
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the store's settings page reads and changes: the store's and the library's settings, the grants, Refresh
 * catalog, the system files. An interface so the settings controller is tested without the app.
 */
interface SettingsBackend {
    /** The settings as they are now, and again at every change. */
    val values: Flow<SettingsValues>

    fun setMusicOn(on: Boolean)
    fun setMusicVolume(step: Int)
    fun setBottomScreen(on: Boolean)
    suspend fun setLibraryMode(on: Boolean)
    suspend fun setKeepZip(on: Boolean)
    fun setSteamFilter(filter: SteamFilter, on: Boolean)
    suspend fun setDiscLayout(layout: DiscLayout)
    suspend fun setConcurrentDownloads(count: Int)

    /** The download speed limit in KB/s; infinity is none. */
    suspend fun setSpeedLimit(kbs: Float)

    /** Keeps the grant of the tree the picker gave and makes it the download folder. */
    suspend fun takeDownloadTree(uri: String)

    /** Maps a console to [folder] under the library ("": its built-in folder) and scans it. */
    suspend fun setFolder(consoleId: String, folder: String)

    /** Keeps the grant of the tree the picker gave, for frontend refresh; [root]: and makes it the library folder. */
    suspend fun takeTree(uri: String, root: String?)

    /**
     * Keeps the grant of the tree picked for Vita3K's storage, if it is the whole of it, and moves the waiting PS Vita
     * installs on; returns why it isn't kept, or null.
     */
    suspend fun takeVita3kTree(uri: String): String?

    /**
     * Reads again what no setting announces: all files access, Vita3K and its grant, the consoles a refresh would
     * repair, the system files.
     */
    suspend fun check()

    /** Refresh catalog for [consoleIds], one after the other; it goes on when the store is left. */
    fun refresh(consoleIds: List<String>)

    /** What removing [file] would do. */
    suspend fun planRemoval(file: SystemFile): RemovalAsk

    /** Removes [file] as last planned; returns why not, or null once it went. */
    suspend fun remove(file: SystemFile): String?
}

@Singleton
class AppSettings @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val storePrefs: StorePrefs,
    private val steam: SteamLibrary,
    private val screens: CompanionPrefs,
    private val settings: SettingsRepository,
    private val options: LibraryOptions,
    private val locator: LibraryLocator,
    private val scanner: LibraryScanner,
    private val bootstrap: CatalogBootstrap,
    private val remover: LibraryRemover,
    private val libraryDao: LibraryDao,
    private val consoleDao: ConsoleDao,
    /** Lazily: made with the library installer anyway, only kicked here after a grant. */
    private val vita: dagger.Lazy<VitaInstaller>,
) : SettingsBackend {
    /** Refreshes and removals outlive the store's screens. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Read at each [check] (null until the first). */
    private val access = MutableStateFlow<Boolean?>(null)
    private val repair = MutableStateFlow<Set<String>>(emptySet())
    private val refreshing = MutableStateFlow<Set<String>>(emptySet())
    private val systemFiles = MutableStateFlow<List<SystemFile>>(emptyList())
    /** Vita3K ZX installed, and the grant on its storage kept: read at each [check]. */
    private val vita3k = MutableStateFlow(false to false)
    private val credits by lazy {
        runCatching { context.assets.open("${MusicTracks.DIR}/CREDITS.txt").bufferedReader().use { it.readText() } }
            .map { Credits.of(it) }.getOrDefault(Credits.SOURCES)
    }

    /** The plans shown, by [SystemFile.key]: what the owner confirms is what goes. */
    private val plans = ConcurrentHashMap<String, RemovalPlan>()

    private val music = combine(storePrefs.musicOn, storePrefs.musicVolume, screens.enabled) { on, volume, bottom ->
        Triple(on, volume, bottom)
    }

    private val library = combine(
        settings.libraryMode, settings.libraryRoot, settings.keepZip, settings.discLayout, settings.romsTreeUri,
    ) { mode, root, zip, layout, tree ->
        SettingsValues(
            libraryMode = mode, root = root, rootDocId = LibraryPaths.primaryDocId(root), keepZip = zip,
            discLayout = DiscLayout.of(layout), romsTree = treeDocId(tree),
        )
    }

    private val downloads = combine(settings.concurrentDownloads, settings.limitSpeed, settings.downloadDirectory) { n, kbs, dir ->
        Triple(n, kbs, dir.ifEmpty { null })
    }

    private val found = combine(access, repair, refreshing, systemFiles, vita3k) { a, r, busy, bios, vita ->
        Found(a, r, busy, bios, vita.first, vita.second)
    }

    override val values: Flow<SettingsValues> = combine(music, library, downloads, options.folders, found) {
            (on, volume, bottom), lib, (concurrent, kbs, folder), folders, f ->
        lib.copy(
            concurrentDownloads = concurrent,
            speedLimit = kbs,
            downloadFolder = folder,
            loaded = true,
            musicOn = on,
            musicVolume = volume,
            bottomScreen = bottom,
            allFilesAccess = f.access == true,
            vita3kInstalled = f.vita3kInstalled,
            vita3kGranted = f.vita3kGranted,
            steamAvailable = SteamLibrary.accessIntent().resolveActivity(context.packageManager) != null &&
                context.packageManager.resolveActivity(SteamLibrary.installIntent(1), 0) != null,
            consoles = folders.filterNot { it.consoleId == "steam" }.map { c ->
                ConsoleSetting(c.consoleId, c.consoleName, c.folder, c.overridden, PlatformCatalog.forConsole(c.consoleId, c.consoleName)?.id)
            },
            folderChoices = FOLDER_CHOICES,
            needingRefresh = f.repair,
            refreshing = f.refreshing,
            systemFiles = f.systemFiles,
            credits = credits,
        )
    }.combine(storePrefs.steamFilters) { values, filters -> values.copy(steamFilters = filters) }

    private data class Found(
        val access: Boolean?,
        val repair: Set<String>,
        val refreshing: Set<String>,
        val systemFiles: List<SystemFile>,
        val vita3kInstalled: Boolean,
        val vita3kGranted: Boolean,
    )

    override fun setMusicOn(on: Boolean) = storePrefs.setMusicOn(on)

    override fun setMusicVolume(step: Int) = storePrefs.setMusicVolume(step)

    override fun setBottomScreen(on: Boolean) = screens.setEnabled(on)

    override suspend fun setLibraryMode(on: Boolean) = settings.setLibraryMode(on)

    override fun setSteamFilter(filter: SteamFilter, on: Boolean) {
        storePrefs.setSteamFilter(filter, on)
        scope.launch { steam.refresh() }
    }

    override suspend fun setKeepZip(on: Boolean) = settings.setKeepZip(on)

    override suspend fun setDiscLayout(layout: DiscLayout) = settings.setDiscLayout(layout.name)

    override suspend fun setFolder(consoleId: String, folder: String) = options.setFolder(consoleId, folder)

    override suspend fun setConcurrentDownloads(count: Int) {
        settings.setConcurrentDownloads(count)
    }

    override suspend fun setSpeedLimit(kbs: Float) {
        settings.setLimitSpeed(kbs)
    }

    override suspend fun takeDownloadTree(uri: String) {
        keepGrant(uri)
        settings.updateDownloadDirectory(uri)
    }

    private fun keepGrant(uri: String) {
        try {
            context.contentResolver.takePersistableUriPermission(
                Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "The picked folder's grant can't be kept: ${e.message}")
        }
    }

    override suspend fun takeTree(uri: String, root: String?) {
        keepGrant(uri)
        settings.setRomsTreeUri(uri)
        if (root != null && root != settings.libraryRoot.first()) options.setRoot(root)
    }

    override suspend fun takeVita3kTree(uri: String): String? = withContext(Dispatchers.IO) {
        val why = VitaGrant.accept(context.contentResolver, Uri.parse(uri))
        readVita3k()
        // The installs waiting for the grant go on at once.
        if (why == null) vita.get().kick()
        why
    }

    private fun readVita3k() {
        val installed = try {
            context.packageManager.getPackageInfo(Vita3k.ZX, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        vita3k.value = installed to (VitaGrant.tree(context.contentResolver) != null)
    }

    override suspend fun check() = withContext(Dispatchers.IO) {
        readVita3k()
        repair.value = bootstrap.needingRefresh()
        systemFiles.value = systemFiles()
        val now = options.hasAllFilesAccess()
        val granted = now && access.value == false
        access.value = now
        if (granted) scanner.scanAll() // granted meanwhile, as the old settings do: the library can be read now
    }

    override fun refresh(consoleIds: List<String>) {
        refreshing.update { it + consoleIds }
        scope.launch {
            for (id in consoleIds) {
                try {
                    bootstrap.refresh(listOf(id))
                } catch (e: Exception) {
                    Log.w(TAG, "Refreshing $id failed: ${e.message}", e)
                } finally {
                    refreshing.update { it - id }
                    repair.value = runCatching { bootstrap.needingRefresh() }.getOrDefault(repair.value)
                }
            }
        }
    }

    override suspend fun planRemoval(file: SystemFile): RemovalAsk = withContext(Dispatchers.IO) {
        val plan = remover.plan(RemovalScope.Install(file.consoleId, file.fileName))
        plans[file.key] = plan
        val root = locator.root().absolutePath.trimEnd('/') + "/"
        fun shown(path: String) = path.removePrefix(root)
        RemovalAsk(
            goes = plan.present.map { shown(it.path) to it.size },
            stays = plan.keep.map { shown(it.path) to why(it.why) },
            blocked = when {
                !options.hasAllFilesAccess() -> "Needs all files access (Access)"
                plan.blocked != null -> "It's being installed"
                plan.isEmpty -> "None of it is in the library"
                else -> null
            },
        )
    }

    // Once it starts, the remover finishes a removal even if the page goes.
    override suspend fun remove(file: SystemFile): String? = withContext(Dispatchers.IO) {
        val plan = plans.remove(file.key) ?: return@withContext "Look at it again first"
        val message = when (val result = remover.remove(plan)) {
            is RemovalResult.Removed -> null
            is RemovalResult.Changed -> "It changed meanwhile: look at it again"
            is RemovalResult.Failed -> result.reason
            is RemovalResult.Partial -> "Gone from the library; some files are deleted at the next start"
        }
        systemFiles.value = systemFiles()
        message
    }

    /** The library's BIOS files that installs put there: every install with a file of the bios folder. */
    private suspend fun systemFiles(): List<SystemFile> {
        val names = consoleDao.getAllConsoles().first().associate { it.id to it.name }
        val root = locator.root().absolutePath.trimEnd('/') + "/"
        return libraryDao.installsIn(InstallEntity.INSTALLED).mapNotNull { install ->
            val bios = libraryDao.installFiles(install.consoleId, install.fileName)
                .filter { it.kind == FileKind.BIOS.name && !it.preexisting && File(it.path).exists() }
            if (bios.isEmpty()) return@mapNotNull null
            SystemFile(
                consoleId = install.consoleId,
                consoleName = names[install.consoleId] ?: install.consoleId,
                fileName = install.fileName,
                title = RomName.parse(install.fileName).baseName,
                paths = bios.map { it.path.removePrefix(root) },
                size = bios.sumOf { it.size },
            )
        }.sortedWith(compareBy({ it.consoleName.lowercase() }, { it.title.lowercase() }))
    }

    /** The saved tree's document id, only while the app still holds a persisted grant for it (a copied setting can
     *  name a tree another package was granted). */
    private fun treeDocId(uri: String): String? =
        TreeGrant.docId(uri, context.contentResolver.persistedUriPermissions.filter { it.isWritePermission }.map { it.uri.toString() }) {
            runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(it)) }.getOrNull()
        }

    companion object {
        private const val TAG = "StoreSettings"

        /** ES-DE's platform folders, by name. */
        val FOLDER_CHOICES: List<String> = PlatformCatalog.ALL.map { it.id }.distinct().sorted()

        fun why(reason: KeepReason): String = when (reason) {
            KeepReason.SAVE_OR_STATE -> "a save"
            KeepReason.SHARED -> "another game's"
            KeepReason.PREEXISTING -> "it was there before"
            KeepReason.NOT_A_ROM -> "not a game file"
            KeepReason.OUTSIDE_LIBRARY -> "outside the library"
            KeepReason.BIOS -> "a system file"
            KeepReason.LISTS_KEPT_FILES -> "lists files that stay"
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsBackendModule {
    @Binds
    abstract fun bindSettingsBackend(impl: AppSettings): SettingsBackend
}
