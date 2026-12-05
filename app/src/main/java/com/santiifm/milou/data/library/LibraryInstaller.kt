package com.santiifm.milou.data.library

import android.util.Log
import com.santiifm.milou.core.install.DiscLayout
import com.santiifm.milou.core.install.FileKind
import com.santiifm.milou.core.install.InstallPlan
import com.santiifm.milou.core.install.InstallPlanner
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.platform.ArchivePolicy
import com.santiifm.milou.core.platform.Platform
import com.santiifm.milou.data.local.dao.BrowseDao
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.dao.LibraryDao
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.InstallFileEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.repository.SettingsRepository
import com.santiifm.milou.util.FileSizeFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed interface InstallOutcome {
    /** Files written, and a short line for the downloads list ("psx/Game (USA)/"). */
    data class Installed(val files: List<File>, val summary: String) : InstallOutcome

    /** A downloaded .m3u: these catalog files are its discs and should be downloaded next. */
    data class QueueDiscs(val discs: List<DownloadableFileEntity>, val summary: String) : InstallOutcome

    data class Failed(val reason: String) : InstallOutcome
}

/**
 * Puts a finished download into the ROM library, the way [InstallPlanner] decides: keeps single-ROM zips where the
 * emulators read zips, extracts the rest, keeps bin/cue sets and multi-disc games in a folder with an .m3u, sends
 * BIOS files to `bios/`. Writes with plain file access (needs "All files access"), each file to a temporary name
 * first so a frontend never sees half a ROM.
 *
 * Milou r: it records each file it puts in place ([InstallFileEntity]), with whether something was there before:
 * shared storage is case-insensitive on the Thor, so `bios/scph1001.bin` lands on the owner's `SCPH1001.BIN`, and a
 * removal must never delete that. A BIOS file the library already has at the same size isn't written again. A
 * reinstall in another layout (the keep-zip setting changed) deletes what the earlier install wrote and this one
 * didn't. It holds [LibraryLock] from planning to the record.
 */
@Singleton
class LibraryInstaller internal constructor(
    private val locator: LibraryLocator,
    private val settings: SettingsRepository,
    private val libraryDao: LibraryDao,
    private val browseDao: BrowseDao,
    private val consoleDao: ConsoleDao,
    private val scanner: LibraryScanner,
    private val notifier: FrontendNotifier,
    private val lock: LibraryLock,
    private val fs: FileOps,
    private val archives: Archives,
) {
    @Inject constructor(
        locator: LibraryLocator,
        settings: SettingsRepository,
        libraryDao: LibraryDao,
        browseDao: BrowseDao,
        consoleDao: ConsoleDao,
        scanner: LibraryScanner,
        notifier: FrontendNotifier,
        lock: LibraryLock,
        archives: SevenZipArchives,
    ) : this(locator, settings, libraryDao, browseDao, consoleDao, scanner, notifier, lock, DiskFileOps, archives)

    /**
     * Installs [file], downloaded to [source], holding [LibraryLock]. A Stop (the caller's cancellation) counts until the
     * install starts writing, the wait for the lock included, and is thrown on as it is: the download was stopped, not
     * failed. From there the copy can't be stopped anyway, so the install runs to its end and the caller learns how it
     * ended. A Stop during the copy used to make it fail with "...was cancelled" when it came to record the files, or
     * discard what it returned: either way the game was in the library with no install row, so Remove couldn't take it
     * out again.
     */
    suspend fun install(
        file: DownloadableFileEntity,
        source: File,
        onProgress: (Float) -> Unit = {},
    ): InstallOutcome {
        val caller = currentCoroutineContext()[Job]
        // The wait for the lock is the caller's: a Stop ends it at once. Then NonCancellable on the caller's own
        // dispatcher, and only then IO: coming back to a dispatcher other than the block's is cancellable, and would
        // drop what the install returned once the caller was stopped.
        return lock.withLock {
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) {
                    try {
                        installInternal(file, source, onProgress, beforeWriting = { caller?.ensureActive() })
                    } catch (e: CancellationException) {
                        throw e // stopped before it wrote anything: its download's run is over
                    } catch (e: Throwable) {
                        Log.e(TAG, "Install of ${file.fileName} failed: ${e.message}", e)
                        InstallOutcome.Failed(e.message ?: e.javaClass.simpleName)
                    }
                }
            }
        }
    }

    /** A file this install puts in place: from the download, or an archive's item [index]; [size] as it will be. */
    private class Target(val file: File, val size: Long, val index: Int? = null)

    private suspend fun installInternal(
        file: DownloadableFileEntity,
        source: File,
        onProgress: (Float) -> Unit,
        beforeWriting: () -> Unit,
    ): InstallOutcome {
        val root = locator.root()
        val platform = locator.platformFor(file.consoleId)
        val leaf = file.leafName
        val archive = InstallPlanner.isArchive(leaf)

        val listed = if (archive) archives.list(source) else null
        if (archive && listed == null) return InstallOutcome.Failed("Could not open the archive")
        val entries = listed?.map { it.entry }.orEmpty()

        val keepZip = settings.keepZip.first() && platform?.archivePolicy == ArchivePolicy.KEEP_ZIP
        val layout = runCatching { DiscLayout.valueOf(settings.discLayout.first()) }.getOrDefault(DiscLayout.SUBFOLDER)
        val plan = InstallPlanner.plan(platform, leaf, entries, keepZip, layout)
        Log.i(TAG, "Plan for $leaf on ${platform?.id}: $plan")
        beforeWriting()

        val base: File
        val targets: List<Target>
        when (plan) {
            is InstallPlan.Unmapped -> {
                val consoleName = consoleDao.getConsoleById(file.consoleId)?.name ?: file.consoleId
                base = locator.fallbackDir(consoleName)
                targets = listOf(Target(File(base, InstallPlanner.safeName(leaf)), source.length()))
            }

            is InstallPlan.Playlist -> {
                val wanted = InstallPlanner.parseM3u(source.readText()).map { RomName.parse(it).nameKey }.distinct()
                val discs = if (wanted.isEmpty()) emptyList() else browseDao.byNameKeys(file.consoleId, wanted)
                if (discs.isNotEmpty()) {
                    // The discs come next; their install writes this game's playlist (pointing at where they land).
                    return InstallOutcome.QueueDiscs(discs.sortedBy { it.disc }, "Queued ${discs.size} discs")
                }
                base = root
                targets = listOf(Target(File(root, plan.playlistPath), source.length()))
            }

            is InstallPlan.Copy -> {
                base = root
                targets = listOf(Target(File(root, plan.target), source.length()))
            }

            is InstallPlan.Extract -> {
                if (plan.entries.isEmpty()) return InstallOutcome.Failed("Nothing to install in the archive")
                val byPath = listed.orEmpty().associateBy { it.entry.path }
                base = root
                targets = plan.entries.mapNotNull { (entryPath, targetPath) ->
                    byPath[entryPath]?.let { Target(File(root, targetPath), it.entry.size, it.index) }
                }
            }
        }

        // What each place held before anything is written, and whether this install makes the game's folder.
        val existed = HashMap<String, Boolean>()
        targets.forEach { existed[it.file.absolutePath] = fs.exists(it.file) }
        val gameFolder = gameFolderOf(targets.first().file, root, platform, plan)
        val folderCreated = gameFolder != null && !fs.exists(gameFolder)
        // A BIOS file the library has at that size already stays as it is: it is likely the owner's own dump.
        val bios = File(root, InstallPlanner.BIOS_FOLDER)
        val (skipped, toWrite) = targets.partition {
            it.file.parentFile == bios && existed.getValue(it.file.absolutePath) && fs.size(it.file) == it.size
        }

        val written = ArrayList<File>()
        if (toWrite.isNotEmpty()) {
            ensureSpace(toWrite.first().file.parentFile ?: root, toWrite.sumOf { it.size })
            if (plan is InstallPlan.Extract) {
                written += archives.extract(source, toWrite.associate { it.index!! to it.file }, onProgress)
            } else {
                copyFile(source, toWrite.single().file, onProgress)
                written += toWrite.single().file
            }
        }
        if (skipped.isNotEmpty()) Log.i(TAG, "Already in the library at the same size: ${skipped.map { it.file.name }}")
        val placed = (skipped + toWrite).map { it.file }.toMutableList()

        // Multi-disc games: (re)write the playlist that lists every disc installed so far.
        if (platform != null && platform.discBased) {
            val info = RomName.parse(leaf)
            if (info.disc > 0) {
                val m3u = playlistOf(root, platform, info.baseName)
                val m3uExisted = fs.exists(m3u)
                writePlaylist(root, platform, info.baseName, layout)?.let {
                    existed.putIfAbsent(it.absolutePath, m3uExisted)
                    written += it
                    placed += it
                }
            }
        }

        record(file, root, placed, existedBefore = { existed[it.absolutePath] ?: true }, gameFolder.takeIf { folderCreated })
        scanner.scanConsole(file.consoleId)
        if (platform != null) notifier.libraryChanged(root, listOf(platform.id), written)

        val shown = placed.firstOrNull()?.let { describe(base, it, placed.size) } ?: ""
        return InstallOutcome.Installed(written, shown)
    }

    /**
     * Records [placed] as [file]'s install, replacing an earlier install of it. A file that was there before counts as
     * someone else's ([InstallFileEntity.preexisting]), unless an install recorded it: then it is what that install
     * said (this file's earlier install first). The earlier install's files this one didn't put in place are deleted,
     * unless another install claims them or they were there before it.
     */
    private suspend fun record(
        file: DownloadableFileEntity, root: File, placed: List<File>, existedBefore: (File) -> Boolean, createdFolder: File?,
    ) {
        val previous = libraryDao.install(file.consoleId, file.fileName)
        val previousFiles = libraryDao.installFiles(file.consoleId, file.fileName)
        val keys = placed.map { InstallFileEntity.keyOf(it.absolutePath) }
        val claims = (keys + previousFiles.map { it.pathKey }).distinct().chunked(MAX_ARGS)
            .flatMap { libraryDao.claims(it) }
            .filterNot { it.consoleId == file.consoleId && it.fileName == file.fileName }
            .groupBy { it.pathKey }

        val rows = placed.mapIndexed { i, f ->
            val key = keys[i]
            val preexisting = when {
                !existedBefore(f) -> false
                else -> previousFiles.firstOrNull { it.pathKey == key }?.preexisting
                    ?: claims[key]?.any { it.preexisting }
                    ?: true
            }
            val kind = FileKind.of(f.invariantSeparatorsPath, root.invariantSeparatorsPath)
            InstallFileEntity(file.consoleId, file.fileName, f.absolutePath, key, fs.size(f), kind.name, preexisting)
        }.distinctBy { it.pathKey }

        // A reinstall in another layout: what the earlier install wrote and this one didn't goes.
        val now = rows.mapTo(HashSet()) { it.pathKey }
        for (old in previousFiles) {
            if (old.pathKey in now || old.preexisting || claims.containsKey(old.pathKey)) continue
            val f = File(old.path)
            try {
                if (!fs.isDirectory(f)) fs.delete(f)
            } catch (e: IOException) {
                Log.w(TAG, "Could not delete ${old.path} of the earlier install: ${e.message}")
            }
        }
        val folder = createdFolder?.absolutePath
            ?: previous?.folder?.takeIf { prev -> rows.any { it.path.startsWith("$prev/") } }
        previous?.folder?.takeIf { it != folder }?.let { File(it) }?.let { old ->
            if (fs.list(old)?.isEmpty() == true) try { fs.delete(old) } catch (_: IOException) {}
        }

        libraryDao.recordInstall(
            InstallEntity(
                file.consoleId, file.fileName, rows.joinToString("\n") { it.path }, System.currentTimeMillis(),
                root = root.absolutePath, folder = folder,
            ),
            rows,
        )
    }

    /**
     * The game folder an install's first file goes into (`<root>/<platform>/<game>/`), or a rom pack's console folder
     * (`Download/Milou/<console>/`); null for a file directly in a platform folder or in `bios/`.
     */
    private fun gameFolderOf(first: File, root: File, platform: Platform?, plan: InstallPlan): File? {
        val parent = first.parentFile ?: return null
        if (plan is InstallPlan.Unmapped) return parent
        if (platform == null) return null
        return parent.takeIf { it.parentFile == File(root, platform.id) }
    }

    /** Where the playlist of a multi-disc game goes: `<platform>/<Game>.m3u`. */
    private fun playlistOf(root: File, platform: Platform, discBaseName: String): File =
        File(root, "${platform.id}/${InstallPlanner.safeName(RomName.multiDiscBaseName(discBaseName))}.m3u")

    /**
     * Removes what Milou r installed for [file]: the files it wrote itself that no other install claims (saves next to
     * them stay, and so does anything that was there before it).
     */
    suspend fun uninstall(file: DownloadableFileEntity): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            libraryDao.install(file.consoleId, file.fileName) ?: return@withLock false
            val root = locator.root()
            val platform = locator.platformFor(file.consoleId)
            val files = libraryDao.installFiles(file.consoleId, file.fileName)
            val claimed = files.map { it.pathKey }.chunked(MAX_ARGS).flatMap { libraryDao.claims(it) }
                .filterNot { it.consoleId == file.consoleId && it.fileName == file.fileName }
                .mapTo(HashSet()) { it.pathKey }
            val info = RomName.parse(file.leafName)
            for (row in files) {
                if (row.preexisting || row.pathKey in claimed) continue
                val f = File(row.path)
                if (f.extension.equals("m3u", ignoreCase = true) && info.disc > 0) continue
                f.delete()
                // Remove the game folder (<root>/<platform>/<game>/) once it is empty; never a platform folder or bios/.
                f.parentFile?.takeIf { it.parentFile?.parentFile == root && it.listFiles()?.isEmpty() == true }?.delete()
            }
            if (platform != null && platform.discBased && info.disc > 0) {
                val layout = runCatching { DiscLayout.valueOf(settings.discLayout.first()) }.getOrDefault(DiscLayout.SUBFOLDER)
                writePlaylist(root, platform, info.baseName, layout)
            }
            libraryDao.deleteInstall(file.consoleId, file.fileName)
            libraryDao.deleteInstallFiles(file.consoleId, file.fileName)
            scanner.scanConsole(file.consoleId)
            if (platform != null) notifier.libraryChanged(root, listOf(platform.id), emptyList())
            true
        }
    }

    /**
     * Writes `<platform>/<Game>.m3u` for the discs of [discBaseName] found in the library, or deletes it when < 2 (only
     * when an install recorded it, and it wasn't there before that install: never the owner's own playlist).
     *
     * The discs are looked for in the platform folder, the game's folder (`<Game>/`) and, for the flat layout, each
     * disc's own folder (`<Game> (Disc 1)/`, where a disc of several files goes).
     */
    private suspend fun writePlaylist(root: File, platform: Platform, discBaseName: String, layout: DiscLayout): File? {
        val gameBase = RomName.multiDiscBaseName(discBaseName)
        val platformDir = File(root, platform.id)
        val gameFolder = InstallPlanner.safeName(gameBase)
        val discFolders = platformDir.listFiles().orEmpty().filter { dir ->
            dir.isDirectory && InstallPlanner.safeName(RomName.multiDiscBaseName(dir.name)).equals(gameFolder, ignoreCase = true)
        }
        val searchDirs = (listOf(platformDir, File(platformDir, gameFolder)) + discFolders).distinct()
        val candidates = searchDirs.flatMap { dir ->
            dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in LAUNCH_EXTENSIONS }.orEmpty()
        }.map { it.relativeTo(root).invariantSeparatorsPath }.distinct()
        // One launch file per disc: prefer .cue over .bin-less formats when both exist for a disc.
        val perDisc = candidates.groupBy { RomName.parse(it.substringAfterLast('/')).baseName }
            .mapNotNull { (_, files) -> InstallPlanner.launchFile(files) }
        val update = InstallPlanner.m3uFor(platform, discBaseName, perDisc)
        val m3u = playlistOf(root, platform, discBaseName)
        if (update == null) {
            val claims = libraryDao.claims(listOf(InstallFileEntity.keyOf(m3u.absolutePath)))
            if (claims.isNotEmpty() && claims.none { it.preexisting } && m3u.exists() && m3u.length() < 64 * 1024) m3u.delete()
            return null
        }
        val target = File(root, update.path)
        writeAtomically(target) { it.write(update.lines.joinToString("\n", postfix = "\n").toByteArray()) }
        Log.i(TAG, "Playlist ${update.path}: ${update.lines}")
        return target
    }

    private fun describe(base: File, first: File, count: Int): String {
        val rel = try { first.relativeTo(base).invariantSeparatorsPath } catch (_: Exception) { first.absolutePath }
        return if (count > 1) rel.substringBeforeLast('/', rel) + "/ ($count files)" else rel
    }

    private fun ensureSpace(dir: File, needed: Long) {
        var existing: File? = dir
        while (existing != null && !existing.exists()) existing = existing.parentFile
        val free = existing?.usableSpace ?: return
        if (needed + MARGIN > free) {
            throw IllegalStateException("Not enough space: needs ${FileSizeFormat.format(needed)}, ${FileSizeFormat.format(free)} free")
        }
    }

    private fun copyFile(source: File, target: File, onProgress: (Float) -> Unit) {
        val total = source.length().coerceAtLeast(1)
        writeAtomically(target) { out ->
            FileInputStream(source).use { input ->
                val buffer = ByteArray(BUFFER)
                var done = 0L
                var lastReport = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    if (done - lastReport > REPORT_EVERY) { onProgress(done.toFloat() / total); lastReport = done }
                }
            }
        }
        onProgress(1f)
    }

    private fun writeAtomically(target: File, write: (OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.milou-tmp")
        try {
            BufferedOutputStream(FileOutputStream(tmp), BUFFER).use(write)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) throw IllegalStateException("Could not move ${tmp.name} into place")
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    companion object {
        private const val TAG = "LibraryInstaller"
        private const val BUFFER = 1 shl 20
        private const val REPORT_EVERY = 8L shl 20
        private const val MARGIN = 64L shl 20
        /** SQLite's limit on bound arguments is 999 on older Androids. */
        private const val MAX_ARGS = 900
        private val LAUNCH_EXTENSIONS = setOf("cue", "chd", "iso", "gdi", "cso", "pbp", "ccd", "mds", "cdi", "rvz", "gcz", "wbfs", "toc")
    }
}
