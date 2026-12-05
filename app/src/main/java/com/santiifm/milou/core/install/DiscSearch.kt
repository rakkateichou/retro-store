package com.santiifm.milou.core.install

import com.santiifm.milou.core.naming.RomName
import java.io.File

/** Milou r: the discs of a multi-disc game in the library, for its `.m3u` (installs write it, removals rewrite it). */
object DiscSearch {
    /** What an .m3u can point at. */
    val LAUNCH_EXTENSIONS = setOf("cue", "chd", "iso", "gdi", "cso", "pbp", "ccd", "mds", "cdi", "rvz", "gcz", "wbfs", "toc")

    /**
     * One launch file per disc of [gameBase] (a disc's name or the game's) under `<root>/<platformId>/`, relative to
     * [root]: in the platform folder, the game's folder (`<Game>/`) and, for the flat layout, each disc's own folder
     * (`<Game> (Disc 1)/`, where a disc of several files goes). A .cue wins over its .bin; hidden files don't count.
     */
    fun launchFiles(disk: DiskView, root: File, platformId: String, gameBase: String): List<String> {
        val platformDir = File(root, platformId)
        val gameFolder = InstallPlanner.safeName(RomName.multiDiscBaseName(gameBase))
        val discFolders = disk.list(platformDir).orEmpty().filter { dir ->
            disk.isDirectory(dir) && InstallPlanner.safeName(RomName.multiDiscBaseName(dir.name)).equals(gameFolder, ignoreCase = true)
        }
        val searchDirs = (listOf(platformDir, File(platformDir, gameFolder)) + discFolders).distinct()
        val candidates = searchDirs.flatMap { dir ->
            disk.list(dir).orEmpty().filter {
                !it.name.startsWith(".") && it.extension.lowercase() in LAUNCH_EXTENSIONS && !disk.isDirectory(it)
            }
        }.map { it.relativeTo(root).invariantSeparatorsPath }.distinctBy { it.lowercase() }
        return candidates.groupBy { RomName.parse(it.substringAfterLast('/')).baseName.lowercase() }
            .mapNotNull { (_, files) -> InstallPlanner.launchFile(files) }
    }
}
