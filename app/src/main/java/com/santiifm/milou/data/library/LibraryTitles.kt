package com.santiifm.milou.data.library

import com.santiifm.milou.core.naming.RomFlags
import com.santiifm.milou.core.naming.RomInfo
import com.santiifm.milou.core.naming.RomName
import java.util.Locale
import kotlin.math.abs

/**
 * Milou r: the catalog file a library game is a copy of when its name isn't a catalog name. Dumps named by hand or by
 * other sets don't follow the catalog's names: the owner's `Metal Gear Solid (Disc 1) (v1.1)` is Redump's
 * `Metal Gear Solid (USA) (Disc 1) (Rev 1)`, `Super Mario Odyssey [NSP]` the Switch set's `Super Mario Odyssey`. Such a
 * game is filed under a catalog file of its title ([titleKeys]): the one closest to it ([best]). Pure.
 */
object LibraryTitles {
    /** A catalog file of a title, as [best] weighs it. */
    data class Candidate(val nameKey: String, val fileName: String, val disc: Int, val regionRank: Int, val flags: Int) {
        internal val info: RomInfo by lazy { RomName.parse(fileName) }
    }

    /**
     * What the name of a library entry says: a file's by its name, a folder's by all of it (a folder has no extension,
     * and `Apotris-v4.1.0GBA` would lose its `.0GBA` as one).
     */
    fun info(name: String, folder: Boolean): RomInfo = RomName.parse(if (folder) "$name.$FOLDER_EXTENSION" else name)

    /**
     * The titles a game of [title] may be filed under in a catalog, as written: its own, and with its article moved
     * (`The Legend of Zelda - Link's Awakening` is No-Intro's `Legend of Zelda, The - Link's Awakening`, and the other
     * way round).
     */
    fun titles(title: String): List<String> {
        val out = LinkedHashSet<String>()
        if (title.isBlank()) return emptyList()
        out += title
        out += RomName.displayTitle(title)
        LEADING_ARTICLE.matchEntire(title)?.destructured?.let { (article, head, rest) -> out += "$head, $article$rest" }
        return out.toList()
    }

    /** [titles] in lower case, as a catalog file's title is compared ([key]). */
    fun titleKeys(title: String): List<String> = titles(title).map(::key).distinct()

    /** A title in lower case. */
    fun key(title: String): String = title.lowercase(Locale.ROOT)

    /**
     * The catalog file of [candidates] (files of [entry]'s title) that [entry] most likely is, by its name key: the
     * same disc first, then no kind it isn't (a hack or a demo for a plain dump), then its region, its revision
     * (`v1.1` is `Rev 1`), the best region, the fewest other tags. Null when there are none.
     */
    fun best(entry: RomInfo, candidates: List<Candidate>): String? {
        if (candidates.isEmpty()) return null
        val regions = entry.regions.toSet()
        val revision = revisionOf(entry.revision)
        return candidates.minWithOrNull(
            compareBy<Candidate> { c -> if (entry.disc > 0) (if (c.disc == entry.disc) 0 else 1) else (if (c.disc <= 1) 0 else 1) }
                .thenBy { c -> if (c.flags and KINDS and entry.flags.inv() != 0) 1 else 0 }
                .thenBy { c -> if (regions.isEmpty() || c.info.regions.any { it in regions }) 0 else 1 }
                .thenBy { c ->
                    when {
                        c.info.revision.equals(entry.revision, ignoreCase = true) -> 0f
                        // A name that gives none says nothing of which: Apotris.gba isn't the v1.1 soundpack build for
                        // v1.1 being nearer none than the plain build's v4.0.2.
                        entry.revision == null -> 1f
                        else -> 1f + abs(revisionOf(c.info.revision) - revision)
                    }
                }
                .thenBy { it.regionRank }
                .thenBy { it.info.tags.size }
                .thenBy { it.nameKey },
        )?.nameKey
    }

    /**
     * A revision as a number to compare: none 0, `Rev 2` 2, `Rev B` 2, `v1.1` 1 (Redump's `v1.1` discs are its
     * `Rev 1`), `v2.0` 10.
     */
    internal fun revisionOf(revision: String?): Float {
        val r = revision?.trim()?.lowercase(Locale.ROOT) ?: return 0f
        REV.matchEntire(r)?.let { m ->
            val x = m.groupValues[1]
            return x.toFloatOrNull() ?: x.singleOrNull()?.takeIf { it in 'a'..'z' }?.let { (it - 'a' + 1).toFloat() } ?: 0f
        }
        VERSION.matchEntire(r)?.let { m ->
            val major = m.groupValues[1].toIntOrNull() ?: return 0f
            val minor = m.groupValues[2].toIntOrNull() ?: 0
            return ((major - 1) * 10 + minor).coerceAtLeast(0).toFloat()
        }
        return 0f
    }

    /** What a folder's name is parsed with, so nothing of it is taken for an extension. */
    private const val FOLDER_EXTENSION = "d"

    /** The kinds of file a plain dump isn't. */
    private const val KINDS = RomFlags.PRERELEASE or RomFlags.HACK or RomFlags.PIRATE or RomFlags.UNLICENSED or
        RomFlags.BIOS or RomFlags.NOT_A_GAME or RomFlags.SUBSET or RomFlags.BAD_DUMP

    private val LEADING_ARTICLE = Regex("""^(The|A|An|Die|Der|Das|Le|La|Les|El|Los|Las|Il|Lo|Gli) (.+?)( - .*|: .*)?$""")
    private val REV = Regex("""^rev\s*([0-9a-z.]+)$""")
    private val VERSION = Regex("""^(?:v|version)\s*(\d+)(?:\.(\d+))?.*$""")
}
