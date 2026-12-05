package com.santiifm.milou.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * A file found in the ROM library (`ROMs/<platform>/...`), filed under every console that installs into that
 * folder. A catalog entry is "in library" when an entry of its console has its [nameKey].
 */
@Entity(
    tableName = "library_entries",
    primaryKeys = ["consoleId", "path"],
    indices = [Index(value = ["consoleId", "nameKey"])]
)
data class LibraryEntryEntity(
    val consoleId: String,
    /** Lower-case file name without extension, as [com.santiifm.milou.core.naming.RomInfo.nameKey]. */
    val nameKey: String,
    /** Absolute path. */
    val path: String,
    val size: Long,
    val modified: Long,
)

/**
 * What Milou r put into the library for a catalog file, so it can be shown and removed again. Since v7 its files are
 * [InstallFileEntity] rows, one per file, with whether each was there before.
 */
@Entity(tableName = "installs", primaryKeys = ["consoleId", "fileName"])
data class InstallEntity(
    val consoleId: String,
    val fileName: String,
    /** Absolute paths of the files written, one per line. Kept as it was; since v7 [InstallFileEntity] is read. */
    val paths: String,
    val installedAt: Long,
    /**
     * [INSTALLED]; or a removal's journal while it deletes the files: [REMOVING], then [HIDDEN] once every file is
     * hidden (from then on a file at its old path is a new one, a copy put back: only the hidden copies are the
     * removal's). Since v7.
     */
    @ColumnInfo(defaultValue = INSTALLED)
    val state: String = INSTALLED,
    /** The library root at install time (absolute); empty for installs from before v7. */
    @ColumnInfo(defaultValue = "")
    val root: String = "",
    /** The game folder (absolute) this install created, if it created one; a removal deletes it once empty. Since v7. */
    @ColumnInfo(defaultValue = "NULL")
    val folder: String? = null,
) {
    companion object {
        const val INSTALLED = "INSTALLED"
        const val REMOVING = "REMOVING"
        const val HIDDEN = "HIDDEN"
    }
}

/**
 * Milou r (v7): one file an install wrote, or found in its place. Removal deletes a file only when no other install
 * claims it ([pathKey]) and it wasn't there before ([preexisting]).
 */
@Entity(
    tableName = "install_files",
    primaryKeys = ["consoleId", "fileName", "pathKey"],
    indices = [Index(value = ["pathKey"])],
)
data class InstallFileEntity(
    /** The install it belongs to ([InstallEntity]'s key). */
    val consoleId: String,
    val fileName: String,
    /** Absolute, as written. */
    val path: String,
    /**
     * [path] in lower case: the Thor's shared storage is case-insensitive, so `bios/scph1001.bin` and the owner's
     * `bios/SCPH1001.BIN` are one file ([keyOf]).
     */
    val pathKey: String,
    /** Its size when it was written (0 for files from before v7). */
    val size: Long,
    /** A [com.santiifm.milou.core.install.FileKind] name. */
    val kind: String,
    /**
     * The file was there before this install wrote it (or skipped writing it): someone else's, never deleted by a
     * removal. An install over a file another install owns takes that install's answer.
     */
    @ColumnInfo(defaultValue = "0")
    val preexisting: Boolean = false,
) {
    companion object {
        fun keyOf(path: String): String = path.lowercase(java.util.Locale.ROOT)
    }
}

/**
 * The download queue, kept across restarts so unfinished downloads resume. Keyed by console, file name and source
 * (see [com.santiifm.milou.data.service.DownloadKey]) rather than by row id, because rescanning a source re-creates
 * its rows.
 */
@Entity(tableName = "download_queue", primaryKeys = ["consoleId", "fileName", "source"])
data class QueueEntity(
    val consoleId: String,
    val fileName: String,
    /** The queue's order: oldest first. */
    val addedAt: Long,
    /** QUEUED, ACTIVE, DONE, FAILED or STOPPED. */
    val state: String,
    val message: String? = null,
    /** The file's contentType (GAME, RETROACHIEVEMENTS, ...): which of its console's sources it comes from. Since v5. */
    val source: String = "GAME",
)
