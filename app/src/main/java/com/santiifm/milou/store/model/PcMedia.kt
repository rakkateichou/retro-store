package com.santiifm.milou.store.model

import com.santiifm.milou.store.catalog.SearchRank
/** Physical-format labels take priority in the years when PC games shipped on both media. */
object PcMedia {
    const val LAST_FLOPPY_YEAR = 1994
    private val magnetic = Regex("""\b(flopp(?:y|ies)|diskette)s?\b""", RegexOption.IGNORE_CASE)
    private val optical = Regex("""\b(cd(?:[ -]?rom)?|dvd(?:[ -]?rom)?|iso(?: image)?)\b""", RegexOption.IGNORE_CASE)
    private val earlyCd = setOf("myst", "the 7th guest", "the seventh guest", "star wars rebel assault")

    fun label(text: String): Boolean? {
        val floppy = magnetic.containsMatchIn(text)
        val disc = optical.containsMatchIn(text)
        return if (floppy == disc) null else floppy
    }

    fun floppy(title: String, facts: GameMeta): Boolean = facts.floppy ?: label(title) ?:
        (facts.year?.take(4)?.toIntOrNull() in 1..LAST_FLOPPY_YEAR &&
            SearchRank.normalize(title) !in earlyCd)
}
