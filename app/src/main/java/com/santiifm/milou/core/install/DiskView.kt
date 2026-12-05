package com.santiifm.milou.core.install

import java.io.File

/**
 * Milou r: what a removal's plan reads of the disk ([RemovalPlanner]), so it stays plain Kotlin and tests can give it
 * a case-insensitive disk like the Thor's. The library's `FileOps` is one.
 */
interface DiskView {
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

    /** A small text file's content (a .cue or .m3u), or null when it isn't there or is larger than [max] bytes. */
    fun readText(file: File, max: Long = 64 * 1024): String?
}
