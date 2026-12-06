package com.santiifm.milou.data.library

import android.util.Log
import com.santiifm.milou.core.install.Blocked
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.PlaylistChange
import com.santiifm.milou.core.install.QueuedDownload
import com.santiifm.milou.core.install.RecordedFile
import com.santiifm.milou.core.install.RecordedInstall
import com.santiifm.milou.core.install.RemovalInput
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalPlanner
import com.santiifm.milou.core.install.RemovalCapability
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.core.install.VitaFolder
import com.santiifm.milou.core.naming.RomFlags
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.psn.DptStub
import com.santiifm.milou.core.psn.VitaDocIds
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.dao.PsnContentDao
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.store.catalog.VersionGrouper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** What a removal does with the downloads list: DownloadService's, behind an interface for tests. */
interface RemovalDownloads {
    /** Every download in the list, whatever its status. */
    fun listed(): List<DownloadItemModel>

    /**
     * Whether [key]'s run hasn't ended, whatever its entry shows: a torrent's shows COMPLETED from its last byte until
     * its install starts (it waits for the disk to flush first).
     */
    fun running(key: DownloadKey): Boolean

    /**
     * Stops [key]'s download if it is queued or running, takes it off the list and out of the saved queue, and
     * deletes its unfinished data; returns once its run has ended.
     */
    suspend fun discard(key: DownloadKey)
}

/** [RemovalDownloads] over the app's DownloadService (lazily: the service removes installs through the remover). */
@Singleton
class ServiceDownloads @Inject constructor(private val service: dagger.Lazy<DownloadService>) : RemovalDownloads {
    override fun listed(): List<DownloadItemModel> = service.get().getDownloads()

    override fun running(key: DownloadKey): Boolean = service.get().isRunning(key)

    override suspend fun discard(key: DownloadKey) = service.get().discardDownload(key)
}

/**
 * Milou r: what a removal of PS Vita games needs besides the library: Vita3K's storage, and the title id of a catalog
 * file (`psn_content`).
 */
class VitaRemoval(val storage: VitaStorage, val titleIdOf: suspend (fileId: Long) -> String?)

sealed interface RemovalResult {
    data class Removed(val bytes: Long, val files: Int) : RemovalResult

    /** The library changed since [RemovalPlan] was shown (an install finished meanwhile): confirm [plan] instead. */
    data class Changed(val plan: RemovalPlan) : RemovalResult

    /** Nothing was removed. */
    data class Failed(val reason: String) : RemovalResult

    /**
     * Gone from the library, but [left] couldn't be deleted yet: the library's files are hidden until the next start
     * tries again; a PS Vita game's folders Vita3K's storage kept ("Vita3K: ux0/patch/PCSA00011") stay there, as
     * nothing tries them again.
     */
    data class Partial(val left: List<String>, val reason: String) : RemovalResult {
        /** Of [left], the folders in Vita3K's storage. */
        val vitaLeft: Int get() = left.count { it.startsWith(LibraryRemover.VITA_LEFT) }

        /** Of [left], the library's files: the next start deletes them. */
        val filesLeft: Int get() = left.size - vitaLeft
    }
}

/**
 * Milou r: removes games from the ROM library (research `removal`, section 7), the way [RemovalPlanner] plans it.
 * [remove] runs the plan the owner confirmed:
 * 1. takes [LibraryLock] and plans again: if anything differs from what the owner saw, nothing happens
 *    ([RemovalResult.Changed]), and a download of the title that went on to install meanwhile blocks it; only then
 *    are the title's queued and running downloads cancelled, and the plan made once more;
 * 2. from here on it finishes even if its caller goes (a page closed mid-removal);
 * 3. journals: the installs become REMOVING with only the files that go (copies put in by hand are adopted as
 *    installs of their own);
 * 4. hides each file in place (`.<name>.rs-removing`): a failure renames them back and undoes the journal; once all
 *    are hidden the journal is HIDDEN;
 * 5. commits: the library entries of the files and folders, and the downloads' saved queue rows, go, and the
 *    screens are told at once ([LibraryScanner.markChanged]), before any rescan;
 * 6. deletes the files, then the folders left empty, rewrites or deletes the playlists;
 * 7. closes the journal: an install goes once its files have; one with leftovers stays HIDDEN for [recover].
 * Then it tells the frontends, rescans the console and takes the title's downloads off the list.
 */
@Singleton
class LibraryRemover internal constructor(
    private val lock: LibraryLock,
    private val dao: LibraryDao,
    private val consoleDao: ConsoleDao,
    private val locator: LibraryLocator,
    private val scanner: LibraryScanner,
    private val notifier: FrontendNotifier,
    private val downloads: RemovalDownloads,
    private val fs: FileOps,
    /** PS Vita games' data in Vita3K; null: none can be seen (as without the grant). */
    private val vita: VitaRemoval? = null,
) {
    @Inject constructor(
        lock: LibraryLock,
        dao: LibraryDao,
        consoleDao: ConsoleDao,
        locator: LibraryLocator,
        scanner: LibraryScanner,
        notifier: FrontendNotifier,
        downloads: ServiceDownloads,
        /** Always there in the app; tests of other consoles leave them out. */
        vitaStorage: SafVitaStorage? = null,
        psn: PsnContentDao? = null,
    ) : this(
        lock, dao, consoleDao, locator, scanner, notifier, downloads, DiskFileOps,
        if (vitaStorage == null || psn == null) null else VitaRemoval(vitaStorage) { psn.byFileId(it)?.titleId },
    )

    /** What removing [scope] would do, for the owner to confirm. */
    suspend fun plan(scope: RemovalScope): RemovalPlan = withContext(Dispatchers.IO) { planNow(scope) }

    /**
     * Removes one install (Downloads' "delete file"): its own files, the playlist rewritten for the discs left. False
     * only when library mode is off and there is no install of [file]: the caller then deletes it from its download
     * folder. With library mode on nothing but recorded installs is deleted, so that fallback never runs.
     */
    suspend fun removeInstall(file: DownloadableFileEntity): Boolean = withContext(Dispatchers.IO) {
        val install = dao.install(file.consoleId, file.fileName)
        if (install == null || install.state != InstallEntity.INSTALLED) return@withContext locator.libraryModeActive()
        val scope = RemovalScope.Install(file.consoleId, file.fileName)
        // No plan is shown here: a PS Vita game's own data in Vita3K stays (only its stub goes), as before #26.
        val result = remove(planNow(scope, vita = false), vita = false)
        if (result is RemovalResult.Changed) remove(result.plan, vita = false)
        true
    }

    suspend fun remove(plan: RemovalPlan): RemovalResult = remove(plan, vita = true)

    /** [vita]: a PS Vita game's folders in Vita3K's storage are planned (false: only the library's stub). */
    private suspend fun remove(plan: RemovalPlan, vita: Boolean): RemovalResult = withContext(Dispatchers.IO) {
        if (!locator.hasAllFilesAccess()) return@withContext RemovalResult.Failed(NO_ACCESS)
        if (plan.blocked == Blocked.INSTALLING) return@withContext RemovalResult.Failed(INSTALLING)

        val result = lock.withLock {
            // Nothing is touched, the title's downloads included, unless what the owner confirmed still holds.
            refusal(plan, planNow(plan.scope, vita)) ?: run {
                // Now they stop (one waiting for this lock to install gives up), and the plan is made once more.
                for (d in plan.cancels) downloads.discard(DownloadKey(d.consoleId, d.fileName, d.source))
                val now = planNow(plan.scope, vita)
                // The downloads cancelled are no longer listed: their queue rows go too.
                refusal(plan, now) ?: withContext(NonCancellable) { execute(now, plan.downloads.map { it.fileName }) }
            }
        }
        if (result is RemovalResult.Removed || result is RemovalResult.Partial) withContext(NonCancellable) {
            val platform = locator.platformFor(plan.scope.consoleId)
            if (platform != null) notifier.libraryChanged(locator.root(), listOf(platform.id), emptyList())
            scanner.scanConsole(plan.scope.consoleId)
            // The title's finished, failed and stopped downloads leave the list too (Retry would install it again).
            for (d in plan.downloads - plan.cancels.toSet()) downloads.discard(DownloadKey(d.consoleId, d.fileName, d.source))
        }
        result
    }

    /** Why [now] (planned under the lock) can't go ahead as the owner confirmed [plan]; null when it can. */
    private fun refusal(plan: RemovalPlan, now: RemovalPlan): RemovalResult? = when {
        now.blocked == Blocked.NO_ACCESS -> RemovalResult.Failed(NO_ACCESS)
        now.blocked == Blocked.INSTALLING -> RemovalResult.Failed(INSTALLING)
        !now.sameAs(plan) -> RemovalResult.Changed(now)
        else -> null
    }

    /**
     * Finishes the removals a crash or a failed delete left (installs still REMOVING or HIDDEN): the owner confirmed
     * them, so their files go: a file's hidden copy, or the file itself where hiding never got to it. Once a journal is
     * HIDDEN a file at the old path is a new one (the owner copied the game back after a removal left something), and
     * it stays. At start, before the library scan; only with all files access (without it the deletes fail and the
     * files may look gone: the journals wait for a start that has it).
     */
    suspend fun recover() = withContext(Dispatchers.IO) {
        if (!locator.hasAllFilesAccess()) {
            Log.i(TAG, "No all files access: the unfinished removals wait")
            return@withContext
        }
        val finished = lock.withLock {
            val journals = dao.installsIn(InstallEntity.REMOVING) + dao.installsIn(InstallEntity.HIDDEN)
            for (install in journals) {
                val hiddenOnly = install.state == InstallEntity.HIDDEN
                val scope = RemovalScope.Install(install.consoleId, install.fileName)
                val plan = RemovalPlanner.plan(inputFor(scope, listOf(install), journal = true), fs)
                dao.deleteEntries(entriesOf(plan.delete.map { it.path }, plan.folders))
                for (d in plan.delete) {
                    val file = File(d.path)
                    try {
                        val hidden = hidden(file)
                        if (fs.exists(hidden)) fs.delete(hidden) else if (!hiddenOnly) fs.delete(file)
                    } catch (e: IOException) {
                        Log.w(TAG, "Still can't delete ${d.path}: ${e.message}")
                    }
                }
                finish(plan, plan.delete.map { it.path })
                close(install, plan.delete.mapTo(HashSet()) { RemovalPlan.keyOf(it.path) }, hiddenOnly)
            }
            journals.size
        }
        if (finished > 0) {
            Log.i(TAG, "Finished $finished removals from before")
            scanner.markChanged()
        }
    }

    // Planning

    private suspend fun planNow(scope: RemovalScope, vita: Boolean = true): RemovalPlan {
        val installs = when (scope) {
            is RemovalScope.Title -> titleFiles(scope).map { it.fileName }.distinct()
                .chunked(MAX_ARGS).flatMap { dao.installsOf(scope.consoleId, it) }
            is RemovalScope.Install -> listOfNotNull(dao.install(scope.consoleId, scope.fileName))
            is RemovalScope.Local -> emptyList()
        }.filter { it.state == InstallEntity.INSTALLED }
        return RemovalPlanner.plan(inputFor(scope, installs, journal = false, vita = vita), fs)
    }

    /**
     * The plan's input from the database: [installs] are the scope's (or, for [journal], the one journal). [vita]: a
     * PS Vita game's folders in Vita3K's storage are looked for.
     */
    private suspend fun inputFor(scope: RemovalScope, installs: List<InstallEntity>, journal: Boolean, vita: Boolean = true): RemovalInput {
        val root = locator.root()
        val platform = locator.platformFor(scope.consoleId)
        val consoleName = consoleDao.getConsoleById(scope.consoleId)?.name ?: scope.consoleId
        val catalog = when {
            journal -> emptyList()
            scope is RemovalScope.Title -> titleFiles(scope)
            scope is RemovalScope.Install -> dao.catalogFiles(scope.consoleId, scope.fileName)
            else -> emptyList()
        }
        val recorded = installs.map { install ->
            val files = dao.installFiles(install.consoleId, install.fileName)
            RecordedInstall(install.fileName, install.root, install.folder, files.map { RecordedFile(it.path, it.size, kindOf(it.kind), it.preexisting) })
        }
        val ownKeys = recorded.flatMap { r -> r.files.map { RemovalPlan.keyOf(it.path) } }.toSet()
        val ownFolders = recorded.mapNotNull { it.folder?.let(RemovalPlan::keyOf) }.toSet()
        val inScope: (InstallFileEntity) -> Boolean = { c -> c.consoleId == scope.consoleId && installs.any { it.fileName == c.fileName } }

        // Copies of the title put in by hand: its library entries that no install of it records.
        val handCopied = when (scope) {
            is RemovalScope.Title -> {
                val keys = (catalog.map { it.nameKey } + catalog.map { VersionGrouper.versionKey(it.name) }).filter { it.isNotEmpty() }.distinct()
                keys.chunked(MAX_ARGS).flatMap { dao.entriesForKeys(scope.consoleId, it) }.map { it.path }.distinct().filter { path ->
                    val key = RemovalPlan.keyOf(path)
                    key !in ownKeys && key !in ownFolders && ownKeys.none { it.startsWith(under(key)) }
                }
            }
            is RemovalScope.Local -> listOf(scope.path)
            is RemovalScope.Install -> emptyList()
        }
        val handKeys = handCopied.map(RemovalPlan::keyOf)

        // The playlist of one disc, found by name (a journal's too: a recovery rewrites it); and every playlist the
        // installs recorded.
        val byName = if (scope is RemovalScope.Install && !scope.fileName.startsWith(ADOPTED) && platform != null &&
            platform.discBased && RomName.parse(scope.fileName).disc > 0
        ) RemovalPlanner.playlistOf(root, platform, scope.fileName) else null
        val playlistKeys = recorded.flatMap { r -> r.files.filter { it.kind == FileKind.PLAYLIST }.map { RemovalPlan.keyOf(it.path) } } +
            listOfNotNull(byName?.let { RemovalPlan.keyOf(it.path) })

        val claims = (ownKeys + handKeys + playlistKeys).distinct().chunked(MAX_ARGS).flatMap { dao.claims(it) } +
            handKeys.flatMap { dao.claimsUnder(under(it)) }
        val elsewhere = claims.filterNot(inScope)
        val othersState = if (journal) elsewhere.map { it.consoleId to it.fileName }.distinct()
            .associateWith { (c, f) -> dao.install(c, f)?.state } else emptyMap()
        // A journal's files only stay for installs that keep them; another unfinished removal's claim doesn't count.
        val claimedElsewhere = elsewhere.filter { !journal || othersState[it.consoleId to it.fileName] !in JOURNALS }
            .mapTo(HashSet()) { it.pathKey }
        val recordedPlaylists = claims.filter { it.pathKey in playlistKeys }.groupBy { it.pathKey }
            .mapValues { (_, c) -> c.any { it.preexisting } }

        val listed = if (journal) emptyList() else {
            val names = when (scope) {
                is RemovalScope.Title -> catalog.map { it.fileName }.toSet()
                is RemovalScope.Install -> setOf(scope.fileName)
                is RemovalScope.Local -> emptySet()
            }
            downloads.listed().filter { it.consoleId == scope.consoleId && it.fileName in names }
        }
        val bios = if (journal) recorded.any { r -> r.files.any { it.kind == FileKind.BIOS } }
        else catalog.isNotEmpty() && catalog.all { it.flags and RomFlags.BIOS != 0 }

        val vitaFolders = if (journal || !vita || RemovalCapability.of(platform?.id) != RemovalCapability.VITA) emptyList()
        else vitaFolders(catalog.filter { c -> recorded.any { it.fileName == c.fileName } }, recorded.flatMap { r -> r.files.map { it.path } } + handCopied)

        return RemovalInput(
            scope = scope,
            title = when (scope) {
                is RemovalScope.Title -> catalog.firstOrNull()?.title?.takeIf { it.isNotBlank() } ?: scope.title
                is RemovalScope.Install -> RomName.parse(scope.fileName.substringAfterLast('/')).baseName
                is RemovalScope.Local -> File(scope.path).nameWithoutExtension
            },
            root = root,
            platform = platform,
            packBase = locator.fallbackDir(consoleName).parentFile,
            bios = bios,
            inStore = scope !is RemovalScope.Local,
            installs = recorded,
            claimedElsewhere = claimedElsewhere,
            recordedPlaylists = recordedPlaylists,
            handCopied = handCopied,
            downloads = listed.map { QueuedDownload(it.consoleId, it.fileName, it.source) },
            // A run that hasn't ended is cancelled too though its entry shows COMPLETED: a torrent's, from its last byte
            // until its install sets COPYING. Left alone it went on to install once the removal let go of the lock,
            // and the game was back in the library right after the owner removed it.
            cancels = listed.filter {
                it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.COMPLETED && downloads.running(DownloadKey(it.consoleId, it.fileName, it.source))
            }.map { QueuedDownload(it.consoleId, it.fileName, it.source) },
            installing = listed.any { it.status == DownloadStatus.UNZIPPING || it.status == DownloadStatus.COPYING },
            access = locator.hasAllFilesAccess(),
            titleExtensions = when (scope) {
                is RemovalScope.Local -> listOf(scope.path).filterNot { fs.isDirectory(File(it)) }
                else -> catalog.map { it.leafName }
            }.mapNotNullTo(HashSet()) { name -> name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.isNotEmpty() } },
            vitaFolders = vitaFolders,
        )
    }

    /**
     * A PS Vita removal's folders in Vita3K's storage: the app, patch and add-ons of the title ids of the stubs among
     * [paths] (a stub put in by hand names its game only inside) and of [installed], the scope's catalog files the
     * library has an install of (its stub may be gone). Never of a catalog file the library has nothing of: another
     * region's game, put into Vita3K some other way, isn't this removal's. Null without the grant.
     */
    private suspend fun vitaFolders(installed: List<DownloadableFileEntity>, paths: List<String>): List<VitaFolder>? {
        val vita = vita?.takeIf { it.storage.granted() } ?: return null
        val fromStubs = paths.filter { DptStub.isStub(File(it).name) }
            .mapNotNull { fs.readText(File(it), DptStub.MAX_BYTES.toLong())?.let(DptStub::titleIdOf) }
        val titleIds = (installed.mapNotNull { vita.titleIdOf(it.id) } + fromStubs).filter(DptStub::isTitleId).distinct()
        return titleIds.flatMap(VitaDocIds::removable).mapNotNull { path ->
            vita.storage.stat(path)?.let { VitaFolder(path, vita.storage.sizeOf(path)) }
        }
    }

    /** A title's catalog files; none for a blank title (which would be every file without one). */
    private suspend fun titleFiles(scope: RemovalScope.Title): List<DownloadableFileEntity> =
        if (scope.title.isBlank()) emptyList() else dao.titleFiles(scope.consoleId, scope.title)

    // Removing

    private suspend fun execute(plan: RemovalPlan, alsoQueued: List<String>): RemovalResult {
        val consoleId = plan.scope.consoleId
        val root = locator.root()

        // 3. The journal: the installs as they were (to undo it), then REMOVING with only the files that go.
        val before = plan.versions.mapNotNull { dao.install(consoleId, it) }
        val beforeFiles = before.flatMap { dao.installFiles(it.consoleId, it.fileName) }
        val byKey = beforeFiles.associateBy { it.fileName to it.pathKey }
        val adopted = plan.delete.filter { it.owner == null }.takeIf { it.isNotEmpty() }?.let {
            InstallEntity(consoleId, "$ADOPTED${System.currentTimeMillis()}:${plan.title}", it.joinToString("\n") { f -> f.path },
                System.currentTimeMillis(), InstallEntity.REMOVING, root.absolutePath, null)
        }
        val rows = plan.delete.map { d ->
            val owner = d.owner ?: adopted!!.fileName
            val key = RemovalPlan.keyOf(d.path)
            byKey[owner to key] ?: InstallFileEntity(consoleId, owner, d.path, key, d.size, d.kind.name, preexisting = false)
        }
        val journaled = before.map { it.copy(state = InstallEntity.REMOVING) } + listOfNotNull(adopted)
        dao.journal(journaled, rows)

        // 4. Hide: same folder, so an atomic rename; the scanner and the frontends skip dot files.
        val hiddenFiles = ArrayList<Pair<File, File>>()
        for (d in plan.present) {
            val file = File(d.path)
            val hidden = hidden(file)
            try {
                fs.move(file, hidden)
                hiddenFiles += file to hidden
            } catch (e: IOException) {
                Log.w(TAG, "Could not hide ${d.path}: ${e.message}; undoing")
                for ((original, moved) in hiddenFiles.asReversed()) {
                    try { fs.move(moved, original) } catch (e2: IOException) { Log.e(TAG, "Could not rename $moved back: ${e2.message}") }
                }
                dao.unjournal(before, beforeFiles, listOfNotNull(adopted))
                return RemovalResult.Failed("Couldn't remove ${file.name}: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        dao.setState(consoleId, journaled.map { it.fileName }, InstallEntity.HIDDEN)

        // 5. Commit: gone from the library for every console filed there; the screens show it at once.
        val playlistDeletes = plan.playlists.filterIsInstance<PlaylistChange.Delete>().map { it.path }
        val entries = entriesOf(plan.delete.map { it.path } + playlistDeletes, plan.folders)
        dao.commitRemoval(entries, consoleId, (plan.versions + plan.downloads.map { it.fileName } + alsoQueued).distinct())
        scanner.markChanged()

        // 6. Delete; a file that is already gone counts as deleted.
        val left = ArrayList<String>()
        var reason = ""
        for ((original, moved) in hiddenFiles) {
            try {
                fs.delete(moved)
            } catch (e: IOException) {
                left += original.path
                reason = e.message ?: e.javaClass.simpleName
                Log.w(TAG, "Could not delete ${original.path}: $reason")
            }
        }
        finish(plan, plan.delete.map { it.path })

        // A PS Vita game: its app, patch and add-ons in Vita3K's storage (never ux0/user, its saves). An app's
        // param.sfo goes first: a folder this leaves half there (the app killed, the provider failing) never looks
        // installed (VitaInstaller), so a Get installs it again.
        val vitaKept = ArrayList<String>()
        for (folder in plan.vitaFolders) {
            val storage = vita?.storage
            val marker = VitaDocIds.markerOf(folder.path)
            if (storage == null || !VitaDocIds.isRemovable(folder.path) || (marker != null && !storage.delete(marker)) ||
                !storage.delete(folder.path)
            ) {
                vitaKept += folder.path
                Log.w(TAG, "Could not delete ${folder.path} in Vita3K's storage")
            }
        }

        // 7. Close the journal.
        val deleteKeys = plan.delete.mapTo(HashSet()) { RemovalPlan.keyOf(it.path) }
        journaled.forEach { close(it, deleteKeys, hiddenOnly = true) }
        if (left.isEmpty() && vitaKept.isEmpty()) {
            return RemovalResult.Removed(plan.present.sumOf { it.size } + plan.vitaFolders.sumOf { it.size }, plan.present.size)
        }
        val why = listOfNotNull(
            if (left.isEmpty()) null else "Couldn't delete ${left.size} ${if (left.size == 1) "file" else "files"}: $reason",
            if (vitaKept.isEmpty()) null else "Vita3K's storage kept ${vitaKept.joinToString(" and ")}",
        ).joinToString("; ")
        return RemovalResult.Partial(left + vitaKept.map { "$VITA_LEFT$it" }, why)
    }

    /** After the files: the folders left empty go, the playlists change. */
    private suspend fun finish(plan: RemovalPlan, deleted: List<String>) {
        for (folder in plan.folders) {
            val dir = File(folder)
            try {
                if (fs.isDirectory(dir) && !fs.isSymbolicLink(dir) && fs.list(dir)?.isEmpty() == true) fs.delete(dir)
            } catch (e: IOException) {
                Log.w(TAG, "Could not delete the folder $folder: ${e.message}")
            }
        }
        val deletedKeys = deleted.mapTo(HashSet(), RemovalPlan::keyOf)
        for (change in plan.playlists) {
            val m3u = File(change.path)
            if (!m3u.name.endsWith(".m3u", ignoreCase = true)) continue
            try {
                when (change) {
                    is PlaylistChange.Delete -> fs.delete(m3u)
                    is PlaylistChange.Rewrite -> {
                        rewrite(m3u, change.lines)
                        keepClaimed(m3u, change.lines, plan, deletedKeys)
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "Could not change the playlist ${change.path}: ${e.message}")
            }
        }
    }

    private fun rewrite(m3u: File, lines: List<String>) {
        val tmp = File(m3u.parentFile, ".${m3u.name}.rs-tmp")
        tmp.writeText(lines.joinToString("\n", postfix = "\n"))
        try {
            fs.move(tmp, m3u)
        } catch (_: IOException) {
            fs.delete(m3u)
            fs.move(tmp, m3u)
        }
    }

    /**
     * A rewritten playlist stays some install's, so that removing the last discs deletes it: when only the removed
     * installs recorded it, the install of a disc it still lists takes it over.
     */
    private suspend fun keepClaimed(m3u: File, lines: List<String>, plan: RemovalPlan, deletedKeys: Set<String>) {
        val key = RemovalPlan.keyOf(m3u.path)
        val removed = plan.versions.toSet()
        if (dao.claims(listOf(key)).any { !(it.consoleId == plan.scope.consoleId && it.fileName in removed) }) return
        val discKeys = lines.map { RemovalPlan.keyOf(File(m3u.parentFile, it).path) }.filter { it !in deletedKeys }
        val heir = discKeys.chunked(MAX_ARGS).flatMap { dao.claims(it) }
            .firstOrNull { !(it.consoleId == plan.scope.consoleId && it.fileName in removed) } ?: return
        dao.putInstallFiles(listOf(InstallFileEntity(heir.consoleId, heir.fileName, m3u.path, key, fs.size(m3u), FileKind.PLAYLIST.name)))
    }

    /**
     * Ends a journal: the rows of files that are gone go, and so do those of files the removal keeps (not in
     * [deleteKeys]); the install goes once it has none. [hiddenOnly]: every file was hidden, so a file is gone once its
     * hidden copy is (one at the old path is new).
     */
    private suspend fun close(install: InstallEntity, deleteKeys: Set<String>, hiddenOnly: Boolean) {
        for (row in dao.installFiles(install.consoleId, install.fileName)) {
            val file = File(row.path)
            if (row.pathKey !in deleteKeys || (!fs.exists(hidden(file)) && (hiddenOnly || !fs.exists(file)))) {
                dao.deleteInstallFile(row.consoleId, row.fileName, row.pathKey)
            }
        }
        if (dao.installFiles(install.consoleId, install.fileName).isEmpty()) dao.deleteInstall(install.consoleId, install.fileName)
    }

    /** The library entries (every console's) of [paths] and of what is in [folders]. */
    private suspend fun entriesOf(paths: List<String>, folders: List<String>) = run {
        val keys = paths.mapTo(HashSet(), RemovalPlan::keyOf)
        val folderKeys = folders.map(RemovalPlan::keyOf)
        dao.allEntries().filter { e ->
            val key = RemovalPlan.keyOf(e.path)
            key in keys || folderKeys.any { key == it || key.startsWith(under(it)) }
        }
    }

    private fun kindOf(name: String) = runCatching { FileKind.valueOf(name) }.getOrDefault(FileKind.ROM)

    /** What path keys under the folder [key] start with: paths have the system's separator (a backslash on Windows). */
    private fun under(key: String) = key + File.separatorChar

    companion object {
        private const val TAG = "LibraryRemover"
        private const val MAX_ARGS = 900

        /** The file name of a game put in by hand, adopted into the journal for its removal. */
        const val ADOPTED = "rs-adopted:"

        /** How [RemovalResult.Partial.left] names a folder Vita3K's storage kept. */
        const val VITA_LEFT = "Vita3K: "

        /** The states of an unfinished removal. */
        private val JOURNALS = setOf(InstallEntity.REMOVING, InstallEntity.HIDDEN)

        const val NO_ACCESS = "No access to all files"
        const val INSTALLING = "It's being installed: remove it once that's done"

        /** Where a file waits, hidden, between the commit and its delete. */
        fun hidden(file: File): File = File(file.parentFile, ".${file.name}.rs-removing")
    }
}
