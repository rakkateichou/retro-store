package com.santiifm.milou.data.library

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/**
 * Milou r: the file operations the library's installs and removals decide with, so tests can fake them: the Thor's
 * shared storage is case-insensitive (`bios/scph1001.bin` is the owner's `bios/SCPH1001.BIN`), which a test machine's
 * disk may not be, and a removal has to be shown failing halfway.
 *
 * Over `java.nio.file.Files` (minSdk 29 has it), which says why something failed where `File.delete()` only returns
 * false. The installer still writes its files with plain streams.
 */
interface FileOps {
    /** Whether [file] exists; on the Thor, under any case. Never follows a symbolic link at the end. */
    fun exists(file: File): Boolean

    fun isDirectory(file: File): Boolean

    fun isSymbolicLink(file: File): Boolean

    /** The size of a file, 0 when it isn't there. */
    fun size(file: File): Long

    /** What a folder holds, or null when it isn't a folder. */
    fun list(dir: File): List<File>?

    /** [file] with every symbolic link resolved (`/sdcard` is `/storage/emulated/0`), or null when it can't be. */
    fun canonical(file: File): File?

    /** Renames [from] to [to] (in the same folder: atomic and instant). Throws with the reason when it can't. */
    @Throws(IOException::class)
    fun move(from: File, to: File)

    /** Deletes a file, or an empty folder; true when it was there. Throws with the reason when it can't. */
    @Throws(IOException::class)
    fun delete(file: File): Boolean
}

/** The real disk. */
object DiskFileOps : FileOps {
    override fun exists(file: File) = Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    override fun isDirectory(file: File) = Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)
    override fun isSymbolicLink(file: File) = Files.isSymbolicLink(file.toPath())
    override fun size(file: File) = if (file.isFile) file.length() else 0L
    override fun list(dir: File): List<File>? = dir.listFiles()?.toList()
    override fun canonical(file: File): File? = try { file.canonicalFile } catch (_: IOException) { null }

    override fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
    }

    override fun delete(file: File): Boolean = Files.deleteIfExists(file.toPath())
}
