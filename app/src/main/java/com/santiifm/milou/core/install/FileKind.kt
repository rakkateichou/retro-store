package com.santiifm.milou.core.install

import java.util.Locale

/**
 * Milou r: what a file an install wrote is, as `install_files.kind` keeps it (pure Kotlin). Removal reads it: a BIOS
 * file only goes with its own BIOS entry, never with a game, and a rom pack only from its download folder.
 */
enum class FileKind {
    /** A game file: a ROM, a disc image, the .cue or .gdi of a disc. */
    ROM,
    /** A track a .cue or .gdi names (`(Track 2).bin`), in the game's folder. */
    TRACK,
    /** A .m3u of a multi-disc game. */
    PLAYLIST,
    /** In the library's `bios/` folder. */
    BIOS,
    /** A file of a console without a library folder (a rom pack), in `Download/Milou/<console>/`. */
    PACK,
    /** A readme, .nfo or checksum file that came with a dump. */
    JUNK;

    companion object {
        private val TRACKS = setOf("bin", "img", "raw", "sub", "wav", "ecm")
        private val JUNK_EXTENSIONS = setOf("txt", "nfo", "diz", "url", "htm", "html", "jpg", "jpeg", "png", "pdf", "sfv", "md5", "sha1", "db")

        /**
         * The kind of [path] (absolute, '/'), written under the library [root] (null when not known: from before the
         * database recorded it). Outside a known root it is a rom pack; without one, a `bios` folder, or a
         * `Download/Milou` one, still says what it is.
         */
        fun of(path: String, root: String?): FileKind {
            val name = path.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val rootSlash = root?.trimEnd('/')?.plus('/')
            val relative = when {
                rootSlash == null -> null
                path.startsWith(rootSlash, ignoreCase = true) -> path.substring(rootSlash.length)
                else -> return PACK
            }
            val folders = (relative ?: path).split('/').dropLast(1).map { it.lowercase(Locale.ROOT) }
            return when {
                relative != null && folders.firstOrNull() == InstallPlanner.BIOS_FOLDER -> BIOS
                relative == null && folders.lastOrNull() == InstallPlanner.BIOS_FOLDER -> BIOS
                relative == null && path.contains("/Download/Milou/", ignoreCase = true) -> PACK
                ext == "m3u" -> PLAYLIST
                ext in JUNK_EXTENSIONS -> JUNK
                // A track in a game's own folder; a lone .bin in the platform folder is a game (GBA, N64...).
                ext in TRACKS && (relative?.count { it == '/' } ?: 0) >= 2 -> TRACK
                else -> ROM
            }
        }
    }
}
