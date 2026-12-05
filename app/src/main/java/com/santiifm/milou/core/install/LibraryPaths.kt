package com.santiifm.milou.core.install

/** Paths of the ROM library that the settings let the user change. */
object LibraryPaths {
    /**
     * A console folder override as a single folder name under the library root: letters, digits, `-`, `_`, `.` and
     * spaces only, so it can't reach outside the library ("../x", "a/b"). Returns "" (the built-in folder) when
     * nothing usable is left.
     */
    fun sanitizeFolder(folder: String): String {
        val f = folder.trim().filter { it.isLetterOrDigit() || it in "-_ ." }.trim()
        return if (f.isEmpty() || f.all { it == '.' }) "" else f
    }

    /** The storage provider's document id of a path in primary shared storage ("primary:ROMs"), or null. */
    fun primaryDocId(path: String): String? {
        val p = path.trim().trimEnd('/')
        for (prefix in listOf("/storage/emulated/0", "/sdcard")) {
            if (p.startsWith("$prefix/")) return "primary:" + p.removePrefix("$prefix/")
        }
        return null
    }

    /**
     * The path of a storage provider document id, as the folder picker gives it: "primary:ROMs" is
     * `/storage/emulated/0/ROMs`, "1234-ABCD:ROMs" an SD card's `/storage/1234-ABCD/ROMs`. Null for anything else
     * (another provider's ids, like the Downloads provider's "msf:12", or a path that climbs out).
     */
    fun pathOfDocId(docId: String): String? {
        val volume = docId.substringBefore(':', "")
        if (volume != "primary" && !SD_CARD.matches(volume)) return null
        val rest = docId.substringAfter(':').trim('/')
        if (rest.split('/').any { it == ".." || it == "." }) return null
        val base = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return if (rest.isEmpty()) base else "$base/$rest"
    }

    /**
     * The folder [docId] names directly under the library's [rootDocId] ("primary:ROMs/lynx" under "primary:ROMs" is
     * "lynx"), as a console folder override; null when it isn't one level under the library.
     */
    fun folderUnder(rootDocId: String?, docId: String): String? {
        rootDocId ?: return null
        val name = docId.removePrefix("$rootDocId/").takeIf { it != docId && it.isNotEmpty() && '/' !in it } ?: return null
        return sanitizeFolder(name).takeIf { it == name }
    }

    /** A removable volume's id, as the storage provider names it (its FAT serial number). */
    private val SD_CARD = Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")
}
