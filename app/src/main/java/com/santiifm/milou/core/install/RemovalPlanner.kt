package com.santiifm.milou.core.install

import com.santiifm.milou.core.library.RomExtensions
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.platform.Platform
import com.santiifm.milou.core.psn.VitaDocIds
import java.io.File
import java.util.Locale

/** Milou r: what a removal takes from the library. */
sealed interface RemovalScope {
    val consoleId: String

    /** A catalog title: every installed version and disc of it, and the copies of it put in by hand. */
    data class Title(override val consoleId: String, val title: String) : RemovalScope

    /** One install (a disc, from Downloads' "delete file"): the game's playlist is rewritten for the discs left. */
    data class Install(override val consoleId: String, val fileName: String) : RemovalScope

    /** A game the catalog doesn't have ([path]: its file or its folder in the platform folder): its ROM files only. */
    data class Local(override val consoleId: String, val path: String) : RemovalScope
}

/** How a platform's games can be removed. */
enum class RemovalCapability {
    /** The game is its files in the library. */
    FILES,

    /**
     * The library has a stub; the game itself lives in Vita3K's own storage, which a removal reaches through the
     * owner's grant: the app, its patch and its add-ons go ([VitaFolder]), never `ux0/user` (the saves).
     */
    VITA;

    companion object {
        private val VITA_PLATFORMS = setOf("psvita")

        fun of(platformId: String?): RemovalCapability =
            if (platformId != null && platformId.lowercase(Locale.ROOT) in VITA_PLATFORMS) VITA else FILES
    }
}

/**
 * A folder of a PS Vita title in Vita3K's storage that a removal deletes: `ux0/app/<TID>`, `ux0/patch/<TID>` or
 * `ux0/addcont/<TID>` ([com.santiifm.milou.core.psn.VitaDocIds]), with [size] its files' total.
 */
data class VitaFolder(val path: String, val size: Long)

/** A file a removal deletes. [owner]: the install that recorded it, null for a copy put in by hand. */
data class PlannedFile(val path: String, val size: Long, val kind: FileKind, val owner: String?, val present: Boolean = true)

enum class KeepReason {
    /** A save, save state, memory card, cheat or patch. */
    SAVE_OR_STATE,

    /** Another install (another console filed under the same folder, another title) claims it. */
    SHARED,

    /** It was there before Milou r installed over it: someone else's. */
    PREEXISTING,

    /** Not a game file of the platform (in a game's folder, or a copy put in by hand). */
    NOT_A_ROM,

    /** Outside the library's platform folders (or a folder, or a symbolic link): never removed. */
    OUTSIDE_LIBRARY,

    /** In `bios/`: only removed with its own BIOS item. */
    BIOS,

    /** A playlist that lists files that stay. */
    LISTS_KEPT_FILES,
}

data class KeptFile(val path: String, val why: KeepReason)

/** A playlist no file row of the removal owns, changed after the removal: rewritten for the discs left, or deleted. */
sealed interface PlaylistChange {
    val path: String

    data class Delete(override val path: String) : PlaylistChange

    data class Rewrite(override val path: String, val lines: List<String>) : PlaylistChange
}

/** A download of the title in the list: queued or running ones are cancelled, every one leaves the list. */
data class QueuedDownload(val consoleId: String, val fileName: String, val source: String)

enum class Blocked {
    /** No "All files access": nothing can be deleted. */
    NO_ACCESS,

    /** A download of the title is being installed. */
    INSTALLING,
}

/** An install in a removal's scope, as `installs` and `install_files` recorded it. */
data class RecordedInstall(val fileName: String, val root: String, val folder: String?, val files: List<RecordedFile>)

data class RecordedFile(val path: String, val size: Long, val kind: FileKind, val preexisting: Boolean)

/** What [RemovalPlanner] plans from: the database's side, gathered by the remover. */
data class RemovalInput(
    val scope: RemovalScope,
    /** What the owner sees: "Dante's Inferno". */
    val title: String,
    /** The library root now. */
    val root: File,
    /** The console's library folder now; null when it has none. */
    val platform: Platform?,
    /** `Download/Milou`: where consoles without a library folder put their files (rom packs). */
    val packBase: File?,
    /** The BIOS item itself is being removed: only then do files in `bios/` go. */
    val bios: Boolean = false,
    /** The game can be downloaded again. */
    val inStore: Boolean = true,
    val installs: List<RecordedInstall> = emptyList(),
    /** Path keys ([keyOf]) that installs outside the scope claim. */
    val claimedElsewhere: Set<String> = emptySet(),
    /** Playlists installs recorded (path key to whether one recorded it as there before): the ones a removal may change. */
    val recordedPlaylists: Map<String, Boolean> = emptyMap(),
    /** Library entries of the title that no install of it records: copies put in by hand (files or folders). */
    val handCopied: List<String> = emptyList(),
    val downloads: List<QueuedDownload> = emptyList(),
    /** Of [downloads], the queued or running ones. */
    val cancels: List<QueuedDownload> = emptyList(),
    val installing: Boolean = false,
    val access: Boolean = true,
    /**
     * The kinds of file (extensions, lower case) the scope's game comes as: its catalog files', or a game put in by
     * hand's own. In a platform folder without an extension list ([RomExtensions.of]) a copy put in by hand counts as
     * the game only in one of these kinds (or as what its .cue, .gdi or .m3u names): any other file there may be an
     * emulator's save of a kind nobody listed.
     */
    val titleExtensions: Set<String> = emptySet(),
    /**
     * A PS Vita title's folders in Vita3K's storage that are there; null when the owner gave no grant on that storage
     * (nothing of it can be seen or deleted).
     */
    val vitaFolders: List<VitaFolder>? = null,
)

/**
 * The plan of a removal, shown to the owner before anything happens: what goes ([delete], with sizes as on disk),
 * what stays and why ([keep]), the playlists that change, the folders removed once empty, the downloads cancelled.
 */
data class RemovalPlan(
    val scope: RemovalScope,
    val title: String,
    /** The installs removed (catalog file names). */
    val versions: List<String>,
    val delete: List<PlannedFile>,
    val keep: List<KeptFile>,
    val playlists: List<PlaylistChange>,
    /** Removed only if empty, deepest first. */
    val folders: List<String>,
    /** Queued or running downloads of the title, cancelled first. */
    val cancels: List<QueuedDownload>,
    /** Every download of the title in the list: they leave it. */
    val downloads: List<QueuedDownload>,
    val blocked: Blocked? = null,
    val inStore: Boolean = true,
    /** A Vita game without the grant on Vita3K's storage: only the library's stub goes, the game stays in Vita3K. */
    val appDataStays: Boolean = false,
    /** A Vita game's folders in Vita3K's storage that go, after the stub. */
    val vitaFolders: List<VitaFolder> = emptyList(),
) {
    val bytes: Long get() = delete.sumOf { it.size } + vitaFolders.sumOf { it.size }

    /** Files that are there to delete. */
    val present: List<PlannedFile> get() = delete.filter { it.present }

    /** Nothing to delete or change. */
    val isEmpty: Boolean get() = present.isEmpty() && playlists.isEmpty() && versions.isEmpty() && vitaFolders.isEmpty()

    /** Whether [other] (planned again, under the lock) does what the owner confirmed. */
    fun sameAs(other: RemovalPlan): Boolean =
        signature(delete.map { "${keyOf(it.path)}:${it.size}:${it.present}" }) == signature(other.delete.map { "${keyOf(it.path)}:${it.size}:${it.present}" }) &&
            signature(playlists.map { it.toString().lowercase(Locale.ROOT) }) == signature(other.playlists.map { it.toString().lowercase(Locale.ROOT) }) &&
            signature(versions) == signature(other.versions) &&
            signature(vitaFolders.map { it.path }) == signature(other.vitaFolders.map { it.path })

    private fun signature(items: List<String>) = items.sorted()

    companion object {
        fun keyOf(path: String): String = path.lowercase(Locale.ROOT)
    }
}

/**
 * Milou r: plans a removal (pure Kotlin over [DiskView]). The rules (research `removal`, sections 3 and 7):
 * - An install's recorded files go, unless another install claims one, it was there before the install, it is a save
 *   (one an archive brought along holds the owner's progress by now), or a guard refuses it: it must be a file (not a
 *   folder, not a symbolic link) inside a platform folder of the library root (now or at install time; never the
 *   storage's own folders like `Download/` or `Android/`), `bios/` only for the BIOS item itself, a rom pack only in
 *   `Download/Milou/<console>/`.
 * - Copies put in by hand: ROM files of the platform only (its ES-DE extensions; saves and states never), directly in
 *   the platform folder or in one game folder; in a game folder named like the game, also the files its .cue/.gdi/.m3u
 *   name and dump junk (readme, .nfo, checksums). A game the catalog doesn't have: its ROM files only. A playlist only
 *   when everything it lists goes.
 * - Folders go only once empty: the one an install made, a game's folder (`<root>/<platform>/<game>/`), a pack's.
 * - A playlist goes or is rewritten only if an install recorded it (never the owner's own), for the discs left.
 * - Saves next to a removed game, and what else stays in its folder, are listed as kept.
 */
object RemovalPlanner {
    /** Dump junk that goes with a game's folder put in by hand. */
    private val JUNK = setOf("txt", "nfo", "diz", "html", "htm", "url", "sfv", "md5", "sha1")

    /** What names a game's files: what it names goes with it. */
    private val DESCRIPTORS = setOf("cue", "gdi", "m3u")

    /**
     * The shared storage's own folders (lower case): with the library root at the storage's root they are under it,
     * and nothing in them is a game of the library's, whatever a row says.
     */
    private val STORAGE_FOLDERS = setOf(
        "android", "alarms", "audiobooks", "dcim", "documents", "download", "movies", "music", "notifications",
        "pictures", "podcasts", "recordings", "ringtones", "screenshots",
    )

    /** Where a multi-disc game's playlist is: `<platform>/<Game>.m3u`. */
    fun playlistOf(root: File, platform: Platform, discFileName: String): File =
        File(root, "${platform.id}/${InstallPlanner.safeName(RomName.multiDiscBaseName(RomName.parse(discFileName).baseName))}.m3u")

    fun plan(input: RemovalInput, disk: DiskView): RemovalPlan = Planning(input, disk).run()

    private class Planning(val input: RemovalInput, val disk: DiskView) {
        val delete = LinkedHashMap<String, PlannedFile>()
        val keep = LinkedHashMap<String, KeptFile>()
        val folders = LinkedHashSet<String>()
        val playlists = ArrayList<PlaylistChange>()
        val guard = Guard(input, disk)
        val platformId = input.platform?.id

        fun run(): RemovalPlan {
            val ownPlaylists = LinkedHashMap<String, Pair<String, RecordedInstall>>()
            for (install in input.installs) {
                install.folder?.let { if (guard.folderOk(File(it))) folders += it }
                for (f in install.files) {
                    val key = RemovalPlan.keyOf(f.path)
                    if (f.kind == FileKind.PLAYLIST) {
                        if (f.preexisting) keep(f.path, KeepReason.PREEXISTING) else ownPlaylists.putIfAbsent(key, f.path to install)
                        continue
                    }
                    when {
                        f.preexisting -> keep(f.path, KeepReason.PREEXISTING)
                        RomExtensions.isSaveOrState(File(f.path).name) -> keep(f.path, KeepReason.SAVE_OR_STATE)
                        key in input.claimedElsewhere -> keep(f.path, KeepReason.SHARED)
                        else -> {
                            val refused = guard.refuse(File(f.path), f.kind, install.root)
                            if (refused != null) keep(f.path, refused) else take(File(f.path), f.kind, install.fileName)
                        }
                    }
                }
            }
            val handPlaylists = ArrayList<File>()
            for (path in input.handCopied) handCopied(File(path), handPlaylists)
            for (m3u in handPlaylists) {
                val listed = linesOf(m3u)?.map { RemovalPlan.keyOf(File(m3u.parentFile, it.replace('\\', '/')).path) }
                if (listed != null && listed.isNotEmpty() && listed.all { it in delete }) take(m3u, FileKind.PLAYLIST, null)
                else keep(m3u.path, KeepReason.LISTS_KEPT_FILES)
            }
            playlists(ownPlaylists)
            gameFolders()
            keptNextToGames()

            val vita = RemovalCapability.of(platformId) == RemovalCapability.VITA
            return RemovalPlan(
                scope = input.scope,
                title = input.title,
                versions = input.installs.map { it.fileName },
                delete = delete.values.toList(),
                keep = keep.values.filter { RemovalPlan.keyOf(it.path) !in delete }.toList(),
                playlists = playlists,
                folders = folders.sortedByDescending { it.count { c -> c == '/' || c == '\\' } },
                cancels = input.cancels,
                downloads = input.downloads,
                blocked = when {
                    !input.access -> Blocked.NO_ACCESS
                    input.installing -> Blocked.INSTALLING
                    else -> null
                },
                inStore = input.inStore,
                appDataStays = vita && input.vitaFolders == null,
                // Only the folders a removal may ever delete, whatever the input says: never the saves in ux0/user.
                vitaFolders = if (vita) input.vitaFolders.orEmpty().filter { VitaDocIds.isRemovable(it.path) }.distinctBy { it.path } else emptyList(),
            )
        }

        fun keep(path: String, why: KeepReason) {
            keep.putIfAbsent(RemovalPlan.keyOf(path), KeptFile(path, why))
        }

        fun take(file: File, kind: FileKind, owner: String?) {
            val present = disk.exists(file)
            delete.putIfAbsent(RemovalPlan.keyOf(file.path), PlannedFile(file.path, if (present) disk.size(file) else 0L, kind, owner, present))
        }

        /** A library entry of the title that no install records: a file or a folder, put in by hand. */
        fun handCopied(file: File, handPlaylists: MutableList<File>) {
            val key = RemovalPlan.keyOf(file.path)
            if (key in delete || key in input.claimedElsewhere) return
            val depth = guard.depthInPlatform(file)
            if (depth == null || disk.isSymbolicLink(file)) { keep(file.path, KeepReason.OUTSIDE_LIBRARY); return }
            val local = input.scope is RemovalScope.Local
            when {
                disk.isDirectory(file) -> if (depth == 1) handFolder(file, matched = !local)
                depth == 1 -> handFile(file, handPlaylists)
                depth == 2 -> {
                    // A file in a game's folder: it and what its .cue names; the folder goes if that empties it.
                    if (handFile(file, handPlaylists)) {
                        namedBy(file).forEach { named -> handFile(File(file.parentFile, named), handPlaylists, track = true) }
                        file.parentFile?.let { if (guard.folderOk(it)) folders += it.path }
                    }
                }
                // Deeper is never taken.
            }
        }

        /** Takes a ROM file of the platform; true when it did. A playlist waits until the rest is planned. */
        fun handFile(file: File, handPlaylists: MutableList<File>, track: Boolean = false): Boolean {
            val name = file.name
            val key = RemovalPlan.keyOf(file.path)
            if (key in input.claimedElsewhere) { keep(file.path, KeepReason.SHARED); return false }
            if (disk.isSymbolicLink(file) || disk.isDirectory(file)) { keep(file.path, KeepReason.OUTSIDE_LIBRARY); return false }
            return when {
                RomExtensions.isSaveOrState(name) -> { keep(file.path, KeepReason.SAVE_OR_STATE); false }
                name.endsWith(".m3u", ignoreCase = true) -> { handPlaylists += file; false }
                track || isRom(name) -> { take(file, if (track) FileKind.TRACK else FileKind.ROM, null); true }
                else -> { keep(file.path, KeepReason.NOT_A_ROM); false }
            }
        }

        /** A game's folder put in by hand: its ROM files, what its .cue/.gdi/.m3u name and, when named like the game, dump junk. */
        fun handFolder(dir: File, matched: Boolean) {
            if (!guard.folderOk(dir)) { keep(dir.path, KeepReason.OUTSIDE_LIBRARY); return }
            val children = disk.list(dir).orEmpty()
            val named = children.filter { !disk.isDirectory(it) }.flatMap { namedBy(it) }.map { it.lowercase(Locale.ROOT) }.toSet()
            for (child in children) {
                val name = child.name
                val key = RemovalPlan.keyOf(child.path)
                when {
                    key in input.claimedElsewhere -> keep(child.path, KeepReason.SHARED)
                    disk.isSymbolicLink(child) -> keep(child.path, KeepReason.OUTSIDE_LIBRARY)
                    disk.isDirectory(child) -> keep(child.path, KeepReason.NOT_A_ROM)
                    RomExtensions.isSaveOrState(name) -> keep(child.path, KeepReason.SAVE_OR_STATE)
                    name.startsWith(".") -> keep(child.path, KeepReason.NOT_A_ROM)
                    isRom(name) || name.lowercase(Locale.ROOT) in named -> take(child, FileKind.ROM, null)
                    matched && child.extension.lowercase(Locale.ROOT) in JUNK -> take(child, FileKind.JUNK, null)
                    else -> keep(child.path, KeepReason.NOT_A_ROM)
                }
            }
            folders += dir.path
        }

        /** A ROM file of the platform: of its ES-DE kinds, or (a folder without a list) of the game's own kinds. */
        fun isRom(name: String): Boolean {
            val id = platformId ?: return false
            if (!RomExtensions.isRom(id, name)) return false
            if (RomExtensions.of(id) != null) return true
            return name.substringAfterLast('.', "").lowercase(Locale.ROOT) in input.titleExtensions + DESCRIPTORS
        }

        /** The file names a .cue, .gdi or .m3u names (same folder). */
        fun namedBy(file: File): List<String> {
            val ext = file.extension.lowercase(Locale.ROOT)
            if (ext !in setOf("cue", "gdi", "m3u")) return emptyList()
            val text = disk.readText(file) ?: return emptyList()
            return when (ext) {
                "cue" -> Regex("""(?im)^\s*FILE\s+(?:"([^"]+)"|(\S+))""").findAll(text).map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }.toList()
                "gdi" -> text.lines().drop(1).mapNotNull { line ->
                    Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))""").find(line)?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }
                }
                else -> InstallPlanner.parseM3u(text)
            }.map { it.replace('\\', '/').substringAfterLast('/') }.filter { it.isNotBlank() }
        }

        fun linesOf(m3u: File): List<String>? =
            disk.readText(m3u)?.lineSequence()?.map { it.trim().trimStart('﻿') }?.filter { it.isNotEmpty() && !it.startsWith("#") }?.toList()

        /**
         * The playlists the removal's installs recorded, and (one install) its game's playlist found by name, if an
         * install recorded that one: rewritten for the discs left, or deleted when fewer than two are.
         */
        fun playlists(own: Map<String, Pair<String, RecordedInstall>>) {
            val candidates = LinkedHashMap<String, Pair<String, RecordedInstall?>>()
            own.forEach { (key, value) -> candidates[key] = value }
            val scope = input.scope
            val platform = input.platform
            if (scope is RemovalScope.Install && platform != null && platform.discBased && RomName.parse(scope.fileName).disc > 0) {
                val m3u = playlistOf(input.root, platform, scope.fileName)
                candidates.putIfAbsent(RemovalPlan.keyOf(m3u.path), m3u.path to null)
            }
            for ((key, candidate) in candidates) {
                val (path, owner) = candidate
                val preexisting = input.recordedPlaylists[key]
                if (owner == null && preexisting == null) continue // the owner's own playlist
                if (preexisting == true) { keep(path, KeepReason.PREEXISTING); continue }
                val file = File(path)
                val refused = guard.refuse(file, FileKind.PLAYLIST, owner?.root.orEmpty())
                if (refused != null) { keep(path, refused); continue }
                if (!disk.exists(file)) {
                    if (owner != null) take(file, FileKind.PLAYLIST, owner.fileName)
                    continue
                }
                val update = platform?.takeIf { it.discBased }?.let { p ->
                    val left = DiscSearch.launchFiles(disk, input.root, p.id, file.nameWithoutExtension)
                        .filter { RemovalPlan.keyOf(File(input.root, it).path) !in delete }
                    InstallPlanner.m3uFor(p, file.nameWithoutExtension, left)
                }
                when {
                    update == null && owner != null && key !in input.claimedElsewhere -> take(file, FileKind.PLAYLIST, owner.fileName)
                    update == null -> playlists += PlaylistChange.Delete(path)
                    update.lines != linesOf(file) -> playlists += PlaylistChange.Rewrite(path, update.lines)
                }
            }
        }

        /** The game folder (`<root>/<platform>/<game>/`) or pack folder of each deleted file: removed once empty. */
        fun gameFolders() {
            for (f in delete.values) {
                val parent = File(f.path).parentFile ?: continue
                if (guard.isGameFolder(parent)) folders += parent.path
            }
        }

        /** What stays next to the removed games: saves named after them, and the rest of their folders. */
        fun keptNextToGames() {
            val listings = HashMap<String, List<File>>()
            fun listing(dir: File) = listings.getOrPut(RemovalPlan.keyOf(dir.path)) { disk.list(dir).orEmpty() }
            for (f in delete.values.filter { it.present && it.kind != FileKind.PLAYLIST }) {
                val file = File(f.path)
                val dir = file.parentFile ?: continue
                val base = file.name.substringBeforeLast('.').lowercase(Locale.ROOT) + "."
                listing(dir).filter { it.name.lowercase(Locale.ROOT).startsWith(base) && RomExtensions.isSaveOrState(it.name) }
                    .forEach { keep(it.path, KeepReason.SAVE_OR_STATE) }
            }
            for (folder in folders) {
                listing(File(folder)).filter { RemovalPlan.keyOf(it.path) !in delete && !it.name.startsWith(".") }.forEach {
                    keep(it.path, if (RomExtensions.isSaveOrState(it.name)) KeepReason.SAVE_OR_STATE else KeepReason.NOT_A_ROM)
                }
            }
        }
    }

    /** Where a removal may delete. Paths are compared canonical and case-folded: the Thor's storage ignores case. */
    private class Guard(val input: RemovalInput, val disk: DiskView) {
        private fun norm(file: File): String =
            ((disk.canonical(file) ?: file.absoluteFile).invariantSeparatorsPath).trimEnd('/').lowercase(Locale.ROOT)

        private val roots: List<String> = (listOf(input.root.path) + input.installs.map { it.root }.filter { it.isNotEmpty() })
            .map { norm(File(it)) }.distinct()
        private val packBase: String? = input.packBase?.let { norm(it) }
        private val platformId: String? = input.platform?.id
        private val platformDir: String? = input.platform?.let { norm(File(input.root, it.id)) }

        /** The folders of [file]'s path under a library root, or null when it is under none. */
        private fun segments(file: File): List<String>? {
            val path = norm(file)
            val root = roots.firstOrNull { path.startsWith("$it/") } ?: return null
            return path.removePrefix("$root/").split('/')
        }

        /** Why a removal must not delete [file] (of [kind], recorded under [installRoot]); null when it may. */
        fun refuse(file: File, kind: FileKind, installRoot: String): KeepReason? {
            if (disk.isSymbolicLink(file) || disk.isDirectory(file)) return KeepReason.OUTSIDE_LIBRARY
            val path = norm(file)
            if (kind == FileKind.PACK) {
                val base = packBase ?: return KeepReason.OUTSIDE_LIBRARY
                return if (path.startsWith("$base/") && path.removePrefix("$base/").contains('/')) null else KeepReason.OUTSIDE_LIBRARY
            }
            // A pack's file with the root at the storage's root: under it, `Download/Milou/<console>/` is the pack's.
            packBase?.let { base -> if (path.startsWith("$base/") && path.removePrefix("$base/").contains('/')) return null }
            val rootsHere = roots + listOfNotNull(installRoot.takeIf { it.isNotEmpty() }?.let { norm(File(it)) })
            val root = rootsHere.firstOrNull { path.startsWith("$it/") } ?: return KeepReason.OUTSIDE_LIBRARY
            val parts = path.removePrefix("$root/").split('/')
            val top = parts.first()
            if (top == InstallPlanner.BIOS_FOLDER) return if (input.bios && kind == FileKind.BIOS) null else KeepReason.BIOS
            if (kind == FileKind.BIOS) return KeepReason.BIOS
            if (parts.size < 2) return KeepReason.OUTSIDE_LIBRARY
            // Any platform folder, the console's now or one it had (a mapping gone since), but no storage folder.
            return if (storageFolder(top)) KeepReason.OUTSIDE_LIBRARY else null
        }

        /** [top] (a first folder under a root, lower case) is the storage's own or a hidden one, not the console's. */
        private fun storageFolder(top: String) =
            top != platformId?.lowercase(Locale.ROOT) && (top.startsWith(".") || top in STORAGE_FOLDERS)

        /** How deep [file] is in the console's platform folder (1: directly in it), or null when it isn't in it. */
        fun depthInPlatform(file: File): Int? {
            val dir = platformDir ?: return null
            val path = norm(file)
            if (!path.startsWith("$dir/")) return null
            return path.removePrefix("$dir/").split('/').size
        }

        /** A folder a removal may delete once empty: in a platform folder (not `bios/`), or a pack's console folder. */
        fun folderOk(dir: File): Boolean {
            if (disk.isSymbolicLink(dir)) return false
            val path = norm(dir)
            packBase?.let { base -> if (path.startsWith("$base/") && !path.removePrefix("$base/").contains('/')) return true }
            val parts = segments(dir) ?: return false
            return parts.size >= 2 && parts.first() != InstallPlanner.BIOS_FOLDER && !storageFolder(parts.first())
        }

        /** `<root>/<platform>/<game>/`, or a pack's console folder. */
        fun isGameFolder(dir: File): Boolean {
            val path = norm(dir)
            packBase?.let { base -> if (path.startsWith("$base/") && !path.removePrefix("$base/").contains('/')) return true }
            val parts = segments(dir) ?: return false
            return parts.size == 2 && parts.first() != InstallPlanner.BIOS_FOLDER && !storageFolder(parts.first())
        }
    }
}
