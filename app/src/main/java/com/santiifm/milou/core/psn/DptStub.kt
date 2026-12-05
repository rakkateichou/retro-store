package com.santiifm.milou.core.psn

import com.santiifm.milou.core.install.InstallPlanner

/**
 * Milou r: the `.dpt` stub a PS Vita game has in `ROMs/psvita` (pure Kotlin). Cocoon lists the stub as the game and
 * starts Vita3K with `-r <title id>` from its `vita_game_id` tag; the game itself is installed in Vita3K's own storage
 * (research/vita.md 2.3-2.4). The owner's stubs are exactly `[vita_game_id] PCSA00011`: 24 bytes, no newline.
 */
object DptStub {
    const val EXTENSION = "dpt"
    const val TAG = "vita_game_id"

    /** A stub is a line or two: anything longer isn't one. */
    const val MAX_BYTES = 1024

    /** Cocoon's tag pattern (from its dex): `[tag] value`, the value up to the end of the line. */
    private val TAG_LINE = Regex("""\[(\w+)]\s*(.+)""")

    /** A PS Vita title id: four letters and five digits ("PCSA00011"). */
    private val TITLE_ID = Regex("""[A-Z]{4}\d{5}""")

    fun isTitleId(value: String): Boolean = TITLE_ID.matches(value)

    /** The stub's bytes for [titleId]: `[vita_game_id] <title id>`, ASCII, no newline. */
    fun bytesOf(titleId: String): ByteArray {
        require(isTitleId(titleId)) { "not a PS Vita title id: $titleId" }
        return "[$TAG] $titleId".toByteArray(Charsets.US_ASCII)
    }

    /**
     * The title id a stub's [text] names, as Cocoon reads it: the `vita_game_id` tag on any line, with or without a
     * newline or spaces around it; null when there is none, or it isn't a title id.
     */
    fun titleIdOf(text: String): String? = text.removePrefix("﻿").lineSequence()
        .mapNotNull { TAG_LINE.find(it.trim()) }
        .firstOrNull { it.groupValues[1] == TAG }
        ?.groupValues?.get(2)?.trim()
        ?.takeIf(::isTitleId)

    /** The stub's file name for a catalog file ("Gravity Rush (USA).pkg" -> "Gravity Rush (USA).dpt"). */
    fun fileNameFor(catalogFileName: String): String =
        InstallPlanner.safeName(catalogFileName.substringAfterLast('/').substringBeforeLast('.') + ".$EXTENSION")

    /** The name to use when [fileNameFor] is taken by a stub of another game: the title id added. */
    fun fileNameWithId(catalogFileName: String, titleId: String): String =
        InstallPlanner.safeName(catalogFileName.substringAfterLast('/').substringBeforeLast('.') + " [$titleId].$EXTENSION")

    fun isStub(fileName: String): Boolean = fileName.endsWith(".$EXTENSION", ignoreCase = true) && !fileName.startsWith(".")
}
