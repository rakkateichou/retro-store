package com.santiifm.milou.data.library

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.util.Log
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.psn.DptStub
import com.santiifm.milou.core.psn.ParamSfo
import com.santiifm.milou.core.psn.Vita3k
import com.santiifm.milou.core.psn.VitaDocIds
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.dao.PsnContentDao
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.util.FileSizeFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton

/** What [VitaInstaller] needs of the device: whether the app is in front, which Vita3K is installed, starting it. */
interface VitaDevice {
    /** Whether one of the app's activities is started: only then may it start Vita3K (Android 10+). */
    val inFront: StateFlow<Boolean>

    /** Which of [Vita3k.PACKAGES] are installed. */
    fun installed(): Set<String>

    /** Starts an activity of another app. Throws when it can't. */
    fun start(intent: Intent)

    /** The shared storage's root ("/storage/emulated/0"), where Vita3K's own storage is. */
    val storageRoot: String

    /** Free bytes in shared storage, where Vita3K's copy of a PKG goes. */
    fun freeSpace(): Long
}

/** [VitaDevice] on Android. */
class AndroidVitaDevice(private val context: Context, foreground: AppForeground) : VitaDevice {
    override val inFront: StateFlow<Boolean> = foreground.inFront

    override fun installed(): Set<String> = Vita3k.PACKAGES.filterTo(HashSet()) {
        try {
            context.packageManager.getPackageInfo(it, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    override fun start(intent: Intent) = context.startActivity(intent)

    override val storageRoot: String get() = Environment.getExternalStorageDirectory().absolutePath

    override fun freeSpace(): Long = Environment.getExternalStorageDirectory().usableSpace
}

/**
 * Milou r: installs PS Vita games into Vita3K ZX (research/vita.md 7.5; plan #26). A PS Vita catalog file is the
 * game's PKG from Sony's CDN, which only Vita3K can install, with the zRIF licence `psn_content` keeps for it. The
 * steps, each of which waits when it can't go on and goes on by itself when it can:
 * 1. [stage]: the finished download ([com.santiifm.milou.data.service.DownloadService] checked its size and SHA-256)
 *    moves out of the download cache into `files/vita/` and becomes a job in `files/vita/jobs.json`: no database
 *    change, and it survives a restart. Nothing goes into `ROMs/psvita`: Cocoon takes any file there for a game.
 * 2. With the owner's grant on Vita3K's storage ([VitaGrant]) the PKG is copied into it, to
 *    `retrostore-inbox/<content id>.pkg` (Vita3K can't read Retro Store's files), and the app's copy goes.
 * 3. **Only while the app is in front** ([VitaDevice.inFront]): Android blocks activity starts from the background,
 *    and a PKG can take hours to download, so a job waits here for the next time the app is opened (or a Get of the
 *    game) instead. Vita3K is started with `--pkg <inbox file> --zrif <zRIF>`, which installs and quits without
 *    booting the game; one job at a time.
 * 4. Every [pollMs] the installer looks for the app's `param.sfo` (its TITLE_ID the job's) and an `eboot.bin` whose
 *    size stays the same, and waits for the app to be back in front (Vita3K has quit). A job with nothing installed 2
 *    minutes after the hand-off (or still no `param.sfo` and `eboot.bin` after 20) failed: it waits for a Get of the
 *    game to try again, unless the game turns up in Vita3K meanwhile (Vita3K was slow).
 * 5. The inbox PKG goes, and the game's stub `ROMs/psvita/<name>.dpt` (exactly `[vita_game_id] <TID>`, no newline,
 *    written atomically, at the top of the folder: Cocoon doesn't look in subfolders) is written and recorded as the
 *    file's install, unless a stub of the title is there already (the owner's `GRAVITY RUSH.dpt`): no second one. Then
 *    the library is scanned and Cocoon told.
 *
 * A DLC ([VitaDlcFile]) goes the same way with its own zRIF, from `psn_dlc`: Vita3K's pkg installer puts it in
 * `ux0/addcont/<title id>/<folder>`. It is installed once that folder is there (and no `<folder>_dec` beside it, which
 * Vita3K decrypts into and renames), seen twice with the app in front; no stub is written for it.
 *
 * zRIFs are never logged, and never leave the database but in Vita3K's start intent.
 */
@Singleton
class VitaInstaller internal constructor(
    private val storage: VitaStorage,
    private val psn: PsnContentDao,
    private val libraryDao: LibraryDao,
    private val locator: LibraryLocator,
    private val scanner: LibraryScanner,
    private val notifier: FrontendNotifier,
    private val lock: LibraryLock,
    private val device: VitaDevice,
    /** Where staged PKGs and the jobs file are. */
    private val dir: File,
    private val scope: CoroutineScope,
    private val pollMs: Long = POLL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        storage: SafVitaStorage,
        psn: PsnContentDao,
        libraryDao: LibraryDao,
        locator: LibraryLocator,
        scanner: LibraryScanner,
        notifier: FrontendNotifier,
        lock: LibraryLock,
        foreground: AppForeground,
    ) : this(
        storage, psn, libraryDao, locator, scanner, notifier, lock, AndroidVitaDevice(context, foreground),
        File(context.filesDir, "vita"), CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    /** A game on its way into Vita3K. [stage]: [STAGED], [INBOX] or [HANDED]. */
    data class VitaJob(
        val consoleId: String,
        val fileName: String,
        val titleId: String,
        val contentId: String,
        val stage: String,
        /** When Vita3K was started for it. */
        val handedAt: Long = 0,
        /** Hand-offs that installed nothing: such a job waits for a Get of the game. */
        val failures: Int = 0,
        /** A DLC's folder in `ux0/addcont/<titleId>/` ([VitaDlcFile]); null for a game. */
        val dlc: String? = null,
    ) {
        fun sameGame(other: VitaJob) = consoleId == other.consoleId && fileName == other.fileName
    }

    /**
     * Tells the downloads list where a game's install has got to: (console, catalog file name, message). Set by the
     * download service.
     */
    @Volatile
    var onMessage: ((consoleId: String, fileName: String, message: String) -> Unit)? = null

    /**
     * Held only to read or write the jobs file, never while waiting for anything else: [stage] takes it holding
     * [LibraryLock], and [process] takes [LibraryLock] to write a stub.
     */
    private val jobsMutex = Mutex()
    /** One [process] at a time (it may copy gigabytes into Vita3K's storage). */
    private val processMutex = Mutex()
    private val jobsFile = File(dir, "jobs.json")
    /** The eboot.bin size the last look saw (1 for a DLC's folder), by content id. */
    private val ebootSizes = HashMap<String, Long>()
    private var poller: Job? = null
    /** The staged files [stage] is moving in, not yet in the jobs file: [sweep] leaves them. */
    private val staging = HashSet<String>()
    /** Whether [sweep] has looked through the app's files, and Vita3K's inbox, in this process. */
    private var sweptFiles = false
    private var sweptInbox = false

    init {
        scope.launch { device.inFront.collect { if (it) process() } }
    }

    /** The SHA-256 a PS Vita catalog file's PKG must have, when NoPayStation's list has one. */
    suspend fun sha256Of(file: DownloadableFileEntity): String? = licenceOf(file)?.sha256

    /** What installing a download takes: its title and content ids, its SHA-256, and a DLC's folder. */
    private data class Licence(val titleId: String, val contentId: String, val sha256: String?, val dlc: String?)

    /**
     * [file]'s `psn_content` row, by its name (the download's file may be from before a refresh of the catalog), or a
     * DLC's `psn_dlc` row, by the content id its name carries.
     */
    private suspend fun licenceOf(file: DownloadableFileEntity): Licence? = if (VitaDlcFile.isDlc(file)) {
        VitaDlcFile.contentIdOf(file.fileName)?.let { psn.dlc(file.consoleId, it) }
            ?.let { Licence(it.titleId, it.contentId, it.sha256, it.folder) }
    } else {
        psn.byFile(file.consoleId, file.fileName)?.let { Licence(it.titleId, it.contentId, it.sha256, null) }
    }

    /** A DLC's download, from what a saved queue keeps of it (its console and file name); null when the list has it no more. */
    suspend fun dlcFile(consoleId: String, fileName: String): DownloadableFileEntity? =
        VitaDlcFile.contentIdOf(fileName)?.let { psn.dlc(consoleId, it) }?.let(VitaDlcFile::of)

    /**
     * What a PS Vita game's page says of [titleId]'s DLC: why none can go into Vita3K now (no grant, no Vita3K ZX, the
     * game not in Vita3K), and which DLC folders Vita3K has (none known without the grant).
     */
    fun dlcState(titleId: String): VitaDlcState {
        if (!storage.granted()) return VitaDlcState(VitaDlcState.Block.NO_GRANT, emptySet())
        val installed = storage.list(VitaDocIds.addcont(titleId)).orEmpty()
            .filter { it.directory && dlcIn(titleId, it.path.substringAfterLast('/')) }
            .mapTo(HashSet()) { it.path.substringAfterLast('/') }
        val block = when {
            Vita3k.installer(device.installed()) == null -> VitaDlcState.Block.NO_ZX
            !installedIn(titleId) -> VitaDlcState.Block.NO_GAME
            else -> null
        }
        return VitaDlcState(block, installed)
    }

    /**
     * Before [file] is downloaded: what makes the download needless. Its PKG is waiting for Vita3K already (the job
     * then tries again now, also after failed hand-offs), or Vita3K has the title installed (then only its stub is
     * written, unless there is one). Returns what the downloads list says then, or null to download it.
     */
    suspend fun shortcut(file: DownloadableFileEntity): String? {
        val row = licenceOf(file) ?: return null
        val waiting = jobsMutex.withLock {
            val jobs = load()
            val job = jobs.firstOrNull { it.consoleId == file.consoleId && it.fileName == file.fileName } ?: return@withLock false
            if (job.failures != 0) save(jobs.map { if (it == job) it.copy(failures = 0) else it })
            true
        }
        if (waiting) {
            kick()
            return READY
        }
        if (row.dlc != null) {
            return if (storage.granted() && dlcIn(row.titleId, row.dlc)) already(VitaDocIds.dlc(row.titleId, row.dlc)) else null
        }
        if (storage.granted() && installedIn(row.titleId)) {
            val where = lock.withLock { placeStub(file.consoleId, file.fileName, row.titleId) }
            return already(where)
        }
        return null
    }

    /**
     * Takes [file]'s finished, checked download [source] (in the download cache) for Vita3K: moves it to
     * `files/vita/` and makes it a job. Called by the library installer, which holds [LibraryLock].
     */
    suspend fun stage(file: DownloadableFileEntity, source: File): InstallOutcome {
        val row = licenceOf(file)
            ?: return InstallOutcome.Failed(
                "No PS Vita licence for this file: refresh the console's catalog in Settings (Start) > Catalog",
            )
        if (!DptStub.isTitleId(row.titleId)) return InstallOutcome.Failed("Not a PS Vita title id: ${row.titleId}")
        dir.mkdirs()
        val staged = stagedFile(row.contentId)
        synchronized(staging) { staging += staged.name }
        try {
            staged.delete()
            if (!source.renameTo(staged)) {
                source.copyTo(staged, overwrite = true)
                source.delete()
            }
            jobsMutex.withLock {
                val jobs = load().filterNot { it.consoleId == file.consoleId && it.fileName == file.fileName }
                save(jobs + VitaJob(file.consoleId, file.fileName, row.titleId, row.contentId, STAGED, dlc = row.dlc))
            }
        } finally {
            synchronized(staging) { staging -= staged.name }
        }
        kick()
        return InstallOutcome.Staged(if (storage.granted()) READY else NEEDS_GRANT)
    }

    /**
     * The owner let go of [fileName]'s download (Downloads' "Delete File", a removal of the game): its job goes, with
     * the PKG it has in the app's files and its copy in Vita3K's inbox, so the game never goes to Vita3K after all.
     */
    suspend fun drop(consoleId: String, fileName: String) {
        val job = jobsMutex.withLock {
            val jobs = load()
            val job = jobs.firstOrNull { it.consoleId == consoleId && it.fileName == fileName } ?: return
            save(jobs.filterNot { it.sameGame(job) })
            job
        }
        stagedFile(job.contentId).delete()
        if (jobsMutex.withLock { load() }.none { it.contentId == job.contentId } && storage.granted()) {
            storage.delete(VitaDocIds.inboxPkg(job.contentId))
        }
        Log.i(TAG, "PS Vita install of $fileName dropped")
    }

    /** Moves the jobs on, in the background. */
    fun kick() {
        scope.launch { process() }
    }

    /** The jobs as they are now (for tests and the settings row). */
    suspend fun jobs(): List<VitaJob> = jobsMutex.withLock { load() }

    /**
     * Moves each job as far as it can go now. A job changed meanwhile (a Get of the game made it try again, a new
     * download replaced it) keeps that change: this run's step of it is dropped and the next run takes it.
     */
    suspend fun process() {
        val handedLeft = processMutex.withLock {
            sweep()
            // The hand-offs first: one that ends here lets a game waiting for it go to Vita3K in this same run.
            for (first in jobsMutex.withLock { load() }.sortedBy { if (it.stage == HANDED) 0 else 1 }) {
                var job = first
                while (true) {
                    val handing = jobsMutex.withLock { load() }.any { it.stage == HANDED && !it.sameGame(job) }
                    val next = try {
                        step(job, handing)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "PS Vita install of ${job.fileName}: ${e.message}")
                        note(job, couldNot(e.message ?: e.javaClass.simpleName))
                        job
                    }
                    if (next == job) break
                    // Each step is saved as it is made: a hand-off that fails next keeps the copy made before it.
                    val kept = jobsMutex.withLock {
                        val jobs = load()
                        jobs.any { it == job }.also { if (it) save(jobs.mapNotNull { j -> if (j == job) next else j }) }
                    }
                    if (!kept) break
                    // Copied into Vita3K's storage: the app's copy goes, and the job goes on to the hand-off.
                    if (job.stage == STAGED && next?.stage == INBOX) stagedFile(job.contentId).delete() else break
                    job = next
                }
            }
            jobsMutex.withLock { load() }.any { it.stage == HANDED }
        }
        // Only in front: the install is done once the app is back in front (Vita3K has quit), which runs this anyway.
        if (handedLeft && device.inFront.value) poll()
    }

    /** Looks again in [pollMs] while a hand-off is under way. */
    private fun poll() {
        synchronized(this) {
            if (poller?.isActive == true) return
            poller = scope.launch {
                delay(pollMs)
                synchronized(this@VitaInstaller) { poller = null }
                process()
            }
        }
    }

    /** [job] moved as far as it goes now; null when it is done. Called holding [processMutex]. */
    private suspend fun step(job: VitaJob, handing: Boolean): VitaJob? {
        if (!storage.granted()) {
            note(job, NEEDS_GRANT)
            return job
        }
        val vita3k = Vita3k.installer(device.installed()) ?: run {
            note(job, NO_ZX)
            return job
        }
        return when (job.stage) {
            STAGED -> {
                val staged = stagedFile(job.contentId)
                if (!staged.isFile) {
                    // An older run made the copy and deleted the app's own before it saved the step.
                    if (storage.stat(VitaDocIds.inboxPkg(job.contentId))?.directory == false) return job.copy(stage = INBOX)
                    note(job, GONE)
                    return null
                }
                val needed = staged.length() + SPACE_MARGIN
                if (device.freeSpace() < needed) {
                    note(job, noSpace(needed))
                    return job
                }
                note(job, COPYING)
                storage.write(VitaDocIds.inboxPkg(job.contentId), staged)
                // The app's copy goes once this step is saved ([process]).
                job.copy(stage = INBOX)
            }
            INBOX -> {
                // Vita3K has it after all (a hand-off taken for failed that it finished later): confirmed as a
                // hand-off is, never installed again.
                installedSize(job)?.let { size ->
                    ebootSizes[job.contentId] = size
                    note(job, INSTALLING)
                    return job.copy(stage = HANDED, handedAt = clock(), failures = 0)
                }
                when {
                    handing -> note(job, WAITS_FOR_ANOTHER)
                    job.failures > 0 -> note(job, HANDOFF_FAILED)
                    // A DLC goes in over its game only (the game removed meanwhile takes its DLC folders with it).
                    job.dlc != null && !installedIn(job.titleId) -> note(job, NO_GAME)
                    !device.inFront.value -> note(job, READY)
                    else -> {
                        val zrif = if (job.dlc != null) psn.dlc(job.consoleId, job.contentId)?.zrif
                        else psn.byTitleId(job.titleId).firstOrNull { it.contentId == job.contentId }?.zrif
                        if (zrif == null) {
                            note(job, NO_LICENCE)
                            return job
                        }
                        val path = VitaDocIds.absolutePath(device.storageRoot, VitaDocIds.inboxPkg(job.contentId))
                        device.start(Vita3k.installIntent(vita3k, path, zrif))
                        Log.i(TAG, "Vita3K started to install ${job.contentId}")
                        ebootSizes.remove(job.contentId)
                        note(job, INSTALLING)
                        return job.copy(stage = HANDED, handedAt = clock())
                    }
                }
                job
            }
            HANDED -> handed(job)
            else -> null
        }
    }

    /** A job Vita3K was started for: finished, failed, or still under way. */
    private suspend fun handed(job: VitaJob): VitaJob? {
        val tid = job.titleId
        val eboot = installedSize(job) ?: -1L
        val stable = eboot > 0 && ebootSizes[job.contentId] == eboot
        ebootSizes[job.contentId] = eboot
        val front = device.inFront.value
        if (stable && front) {
            ebootSizes.remove(job.contentId)
            storage.delete(VitaDocIds.inboxPkg(job.contentId))
            if (job.dlc != null) {
                Log.i(TAG, "Vita3K installed DLC ${job.contentId}")
                note(job, installed(VitaDocIds.dlc(tid, job.dlc)))
                return null
            }
            val where = lock.withLock { placeStub(job.consoleId, job.fileName, tid) }
            Log.i(TAG, "Vita3K installed $tid")
            note(job, installed(where))
            return null
        }
        // The game is there, its eboot.bin not yet seen the same twice (the app was away meanwhile): never failed
        // for the time that passed, the next look confirms it.
        if (eboot > 0) return job
        val since = clock() - job.handedAt
        val nothing = storage.stat(if (job.dlc != null) VitaDocIds.dlc(tid, job.dlc) else VitaDocIds.app(tid)) == null
        if (front && ((nothing && since > NOTHING_AFTER_MS) || since > GIVE_UP_AFTER_MS)) {
            note(job, HANDOFF_FAILED)
            return job.copy(stage = INBOX, failures = job.failures + 1)
        }
        return job
    }

    /**
     * The size of [titleId]'s `eboot.bin` when Vita3K has the title: its `param.sfo` names it and the `eboot.bin` has
     * bytes (a folder a removal cut short may keep the one without the other); null when it hasn't.
     */
    private fun ebootOf(titleId: String): Long? {
        val sfo = storage.read(VitaDocIds.paramSfo(titleId), ParamSfo.MAX_BYTES)?.let(ParamSfo::parse)
        if (sfo?.titleId != titleId) return null
        return storage.stat(VitaDocIds.eboot(titleId))?.takeIf { !it.directory && it.size > 0 }?.size
    }

    private fun installedIn(titleId: String) = ebootOf(titleId) != null

    /**
     * Whether Vita3K has [titleId]'s DLC [folder]: the folder is there, and no `<folder>_dec` beside it (Vita3K
     * decrypts the extracted DLC into that, then puts it in the folder's place).
     */
    private fun dlcIn(titleId: String, folder: String): Boolean {
        if (folder.endsWith(DEC) || !runCatching { VitaDocIds.dlc(titleId, folder) }.isSuccess) return false
        return storage.stat(VitaDocIds.dlc(titleId, folder))?.directory == true &&
            storage.stat(VitaDocIds.addcont(titleId) + "/" + folder + DEC) == null
    }

    /** What a job's install looks like in Vita3K: a game's eboot.bin size, 1 for a DLC that is there; null for nothing. */
    private fun installedSize(job: VitaJob): Long? =
        if (job.dlc != null) 1L.takeIf { dlcIn(job.titleId, job.dlc) } else ebootOf(job.titleId)

    /**
     * Once per process, holding [processMutex]: the PKGs no job has go, from the app's files (a job dropped while its
     * step ran, an older version's) and from Vita3K's inbox. Nothing when the jobs file can't be read.
     */
    private suspend fun sweep() {
        if (sweptFiles && sweptInbox) return
        val ids = jobsMutex.withLock {
            val jobs = loadOrNull() ?: return
            val ids = jobs.mapTo(HashSet()) { it.contentId }
            if (!sweptFiles) {
                val kept = ids.mapTo(HashSet()) { stagedFile(it).name } + synchronized(staging) { staging.toSet() }
                dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".pkg") && it.name !in kept }.forEach {
                    Log.i(TAG, "No job has ${it.name}: deleted")
                    it.delete()
                }
                sweptFiles = true
            }
            ids
        }
        if (sweptInbox || !storage.granted()) return
        val kept = ids.mapTo(HashSet()) { VitaDocIds.inboxPkg(it) }
        storage.list(VitaDocIds.INBOX)?.filter { !it.directory && it.path.endsWith(".pkg") && it.path !in kept }?.forEach {
            Log.i(TAG, "No job has ${it.path} in Vita3K's storage: deleted")
            storage.delete(it.path)
        }
        sweptInbox = true
    }

    /**
     * The game's stub in the console's library folder, recorded as [fileName]'s install, unless the folder has a stub
     * of [titleId] already. Returns where it is ("psvita/Gravity Rush (USA).dpt"). Called holding [LibraryLock].
     */
    private suspend fun placeStub(consoleId: String, fileName: String, titleId: String): String {
        val root = locator.root()
        val platform = locator.platformFor(consoleId) ?: throw IOException("No library folder for $consoleId")
        val folder = File(root, platform.id)
        val existing = stubsIn(folder)[titleId]
        if (existing != null) {
            scanner.scanConsole(consoleId)
            return "${platform.id}/${existing.name}"
        }
        var target = File(folder, DptStub.fileNameFor(fileName))
        if (target.exists()) target = File(folder, DptStub.fileNameWithId(fileName, titleId))
        if (target.exists()) throw IOException("${target.name} is in the way")
        writeAtomically(target, DptStub.bytesOf(titleId))
        val path = target.absolutePath
        libraryDao.recordInstall(
            InstallEntity(consoleId, fileName, path, clock(), root = root.absolutePath),
            listOf(InstallFileEntity(consoleId, fileName, path, InstallFileEntity.keyOf(path), target.length(), FileKind.ROM.name)),
        )
        scanner.scanConsole(consoleId)
        notifier.libraryChanged(root, listOf(platform.id), listOf(target))
        return "${platform.id}/${target.name}"
    }

    /** Writes [target] whole or not at all: a hidden file beside it, then a rename that replaces it. */
    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.milou-tmp")
        try {
            tmp.writeBytes(bytes)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete()
        }
    }

    private fun note(job: VitaJob, message: String) {
        onMessage?.invoke(job.consoleId, job.fileName, message)
    }

    private fun stagedFile(contentId: String) = File(dir, VitaDocIds.inboxPkg(contentId).substringAfterLast('/'))

    // The jobs file: read and written holding [jobsMutex].

    private fun load(): List<VitaJob> = loadOrNull().orEmpty()

    /** The jobs; null when the file is there but can't be read. */
    private fun loadOrNull(): List<VitaJob>? = try {
        if (!jobsFile.isFile) emptyList() else JSONArray(jobsFile.readText()).let { array ->
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                VitaJob(
                    o.getString("consoleId"), o.getString("fileName"), o.getString("titleId"), o.getString("contentId"),
                    o.getString("stage"), o.optLong("handedAt"), o.optInt("failures"),
                    o.optString("dlc").takeIf { it.isNotEmpty() },
                )
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "The PS Vita jobs file is unreadable: ${e.message}")
        null
    }

    private fun save(jobs: List<VitaJob>) {
        dir.mkdirs()
        val array = JSONArray()
        jobs.forEach { j ->
            array.put(
                JSONObject().put("consoleId", j.consoleId).put("fileName", j.fileName).put("titleId", j.titleId)
                    .put("contentId", j.contentId).put("stage", j.stage).put("handedAt", j.handedAt).put("failures", j.failures)
                    .apply { j.dlc?.let { put("dlc", it) } },
            )
        }
        writeAtomically(jobsFile, array.toString().toByteArray())
    }

    companion object {
        private const val TAG = "VitaInstaller"

        const val STAGED = "STAGED"
        const val INBOX = "INBOX"
        const val HANDED = "HANDED"

        const val POLL_MS = 2_000L
        /** A hand-off after which Vita3K's storage has no folder of the title this long later installed nothing. */
        const val NOTHING_AFTER_MS = 2 * 60_000L
        const val GIVE_UP_AFTER_MS = 20 * 60_000L
        private const val SPACE_MARGIN = 256L shl 20
        private const val DEC = "_dec"

        // What a game's finished download says of its install ([onMessage]), by how far it has got.
        // Under way: the app or Vita3K goes on by itself.
        const val READY = "Ready for Vita3K: it installs the game while this app is open"
        const val COPYING = "Copying into Vita3K's storage"
        const val WAITS_FOR_ANOTHER = "Waits for Vita3K to finish another game"
        const val INSTALLING = "Installing in Vita3K"
        private val UNDER_WAY = setOf(READY, COPYING, WAITS_FOR_ANOTHER, INSTALLING)

        // Stuck until the owner does something: allows the storage, installs Vita3K ZX, frees space, gets it again.
        const val NEEDS_GRANT = "Downloaded. To install it, allow Vita3K's storage in Settings (Start) > Access"
        const val HANDOFF_FAILED = "Vita3K didn't install it. Close Vita3K if a game runs there, then Get it again"
        const val NO_ZX = "Vita3K ZX isn't installed: it installs PS Vita games"
        const val GONE = "The download is gone: get the game again"
        const val NO_LICENCE = "No licence for it in the catalog: refresh PS Vita's catalog in Settings (Start) > Catalog"
        const val NO_GAME = "Vita3K doesn't have its game: get the game, then the DLC again"
        private const val NO_SPACE = "Not enough space for Vita3K's copy: needs "
        private const val COULD_NOT = "Couldn't install it into Vita3K: "
        fun noSpace(needed: Long) = NO_SPACE + FileSizeFormat.format(needed)
        fun couldNot(why: String) = COULD_NOT + why
        private val STUCK = setOf(NEEDS_GRANT, HANDOFF_FAILED, NO_ZX, GONE, NO_LICENCE, NO_GAME)

        // Done: Vita3K has the game, and its stub is in the library.
        fun installed(where: String) = "Installed in Vita3K: $where"
        fun already(where: String) = "Already in Vita3K: $where"

        /**
         * How far the install of a PS Vita game has got, by what its finished download says ([onMessage]): null when
         * it is done, or when [message] isn't one of the installer's.
         */
        fun lineOf(message: String?): VitaLine? = when {
            message == null -> null
            message in UNDER_WAY -> VitaLine.UNDER_WAY
            message in STUCK || message.startsWith(NO_SPACE) || message.startsWith(COULD_NOT) -> VitaLine.STUCK
            else -> null
        }

        /** The title ids of the stubs directly in [folder]. */
        fun stubsIn(folder: File): Map<String, File> = folder.listFiles().orEmpty()
            .filter { it.isFile && DptStub.isStub(it.name) && it.length() <= DptStub.MAX_BYTES }
            .mapNotNull { f -> runCatching { DptStub.titleIdOf(f.readText()) }.getOrNull()?.let { it to f } }
            .toMap()
    }
}

/** What a PS Vita game's page can do with its DLC ([VitaInstaller.dlcState]). */
data class VitaDlcState(
    /** Why no DLC can go into Vita3K now; null when it can. */
    val block: Block?,
    /** The DLC folders Vita3K has in `ux0/addcont/<title id>/`. */
    val installed: Set<String>,
) {
    enum class Block { NO_GRANT, NO_ZX, NO_GAME }
}

/** How far a PS Vita game's install has got after its download ([VitaInstaller.lineOf]), until Vita3K has it. */
enum class VitaLine {
    /** The app or Vita3K goes on with it by itself. */
    UNDER_WAY,

    /** It waits for the owner: the grant, Vita3K ZX, space, or a Get of the game. */
    STUCK,
}
