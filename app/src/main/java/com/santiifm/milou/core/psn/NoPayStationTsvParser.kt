package com.santiifm.milou.core.psn

import java.io.BufferedReader
import java.io.Reader
import java.io.StringReader
import java.util.Locale

/**
 * One title of a NoPayStation list (`PSV_GAMES.tsv`): the PKG on Sony's CDN and what installing it needs.
 *
 * [zrif] is the title's licence (a base64 zRIF). It is never logged and never put in a URL: [toString] leaves it out,
 * so a log line or an error message made from a title can't carry it.
 */
data class NpsTitle(
    /** "PCSA00011": four letters and five digits, checked (it becomes part of paths and the `.dpt` stub). */
    val titleId: String,
    /** The No-Intro region name the store ranks by ("USA", "Europe", "Japan", "Asia", "World"). */
    val region: String,
    /** The list's name, made fit for a No-Intro style file name ([NoPayStationTsvParser.normalizeName]). */
    val name: String,
    /** The PKG's link (plain http on Sony's CDN). */
    val pkgUrl: String,
    val zrif: String,
    /** "UP9000-PCSA00011_00-PDUSAP1648614961" (letters, digits, '-' and '_' only, checked). */
    val contentId: String,
    /** Bytes; 0 when the list has none. */
    val fileSize: Long,
    /** Lower-case hex, or null when the list has none. */
    val sha256: String?,
    val requiredFw: String?,
    val appVersion: String?,
    /** The catalog's file name: "<name> (<region>).pkg", with the title id when two titles would share it. */
    val fileName: String,
) {
    override fun toString(): String =
        "NpsTitle(titleId=$titleId, region=$region, name=$name, contentId=$contentId, fileSize=$fileSize, " +
            "fileName=$fileName, zrif=<hidden>)"
}

/** A row of the list that isn't a title the store can offer, and why. It holds nothing of the row but its title id. */
data class NpsSkip(val line: Int, val titleId: String, val reason: Reason) {
    enum class Reason {
        /** No PKG link: `MISSING`, `CART ONLY` (sold on a card only) or empty. */
        NO_PKG,
        /** No licence: `MISSING`, `NOT REQUIRED` or empty. Vita3K's headless install needs one. */
        NO_ZRIF,
        /** A title id that isn't four letters and five digits. */
        BAD_TITLE_ID,
        /** A content id with characters other than letters, digits, '-' and '_'. */
        BAD_CONTENT_ID,
        /** The same file name, title id and region as an earlier row. */
        DUPLICATE,
    }
}

data class NpsList(val titles: List<NpsTitle>, val skipped: List<NpsSkip>)

/**
 * One DLC of NoPayStation's DLC list (`PSV_DLCS.tsv`): its PKG on Sony's CDN and its licence. [titleId] is its game's;
 * Vita3K installs it into `ux0/addcont/<titleId>/<folder>`.
 *
 * [zrif] is never logged and never put in a URL: [toString] leaves it out, as [NpsTitle]'s does.
 */
data class NpsDlc(
    val titleId: String,
    val region: String,
    /** The list's name, as [NoPayStationTsvParser.normalizeName] makes it. */
    val name: String,
    val pkgUrl: String,
    val zrif: String,
    /** "UP9000-PCSA00001_00-MNRV0ADDCONTSE00": the game's title id in it, and the folder after it (checked). */
    val contentId: String,
    /** Bytes; 0 when the list has none. */
    val fileSize: Long,
    /** Lower-case hex, or null when the list has none. */
    val sha256: String?,
) {
    /** Its folder in `ux0/addcont/<titleId>/`: what Vita3K names it, the content id after its first 20 characters. */
    val folder: String get() = NoPayStationTsvParser.dlcFolderOf(contentId)!!

    override fun toString(): String =
        "NpsDlc(titleId=$titleId, region=$region, name=$name, contentId=$contentId, fileSize=$fileSize, zrif=<hidden>)"
}

data class NpsDlcList(val dlcs: List<NpsDlc>, val skipped: List<NpsSkip>)

/** The list doesn't look like a NoPayStation TSV. The message names columns only, never a row's values. */
class NpsFormatException(message: String) : Exception(message)

/**
 * Milou r: reads NoPayStation's PS Vita list (`https://nopaystation.com/tsv/PSV_GAMES.tsv`, research/vita.md §4.1).
 * Pure Kotlin, so it is tested on the JVM.
 *
 * - Columns are found by their header name, so a reordered or wider list still reads. A UTF-8 byte order mark and CRLF
 *   line ends are fine.
 * - A row becomes a title only with a PKG link (http or https) and a real zRIF; the placeholders (`MISSING`,
 *   `CART ONLY`, `NOT REQUIRED`) and empty cells are [NpsSkip]s.
 * - Regions: US → USA, EU → Europe, JP → Japan, ASIA → Asia, INT → World; anything else → Unknown.
 * - Names lose ™, ® and ©, and ": " becomes " - " (No-Intro's way), so the file name parses like the other consoles'.
 */
object NoPayStationTsvParser {
    const val TITLE_ID = "Title ID"
    const val REGION = "Region"
    const val NAME = "Name"
    const val PKG_LINK = "PKG direct link"
    const val ZRIF = "zRIF"
    const val CONTENT_ID = "Content ID"
    const val FILE_SIZE = "File Size"
    const val SHA256 = "SHA256"
    const val REQUIRED_FW = "Required FW"
    const val APP_VERSION = "App Version"

    private val REQUIRED = listOf(TITLE_ID, REGION, NAME, PKG_LINK, ZRIF, CONTENT_ID)
    private val OPTIONAL = listOf(FILE_SIZE, SHA256, REQUIRED_FW, APP_VERSION)

    /** The list's region codes and the No-Intro names the store's region ranking knows. */
    val REGIONS = mapOf("US" to "USA", "EU" to "Europe", "JP" to "Japan", "ASIA" to "Asia", "INT" to "World")
    const val UNKNOWN_REGION = "Unknown"

    /** What NoPayStation writes where it has no link or no licence. */
    private val PLACEHOLDERS = setOf("MISSING", "CART ONLY", "NOT REQUIRED", "UNKNOWN", "N/A")

    private val TITLE_ID_SHAPE = Regex("""^[A-Z]{4}[0-9]{5}$""")
    private val CONTENT_ID_SHAPE = Regex("""^[A-Za-z0-9_-]{1,64}$""")
    private val ZRIF_SHAPE = Regex("""^[A-Za-z0-9+/=]+$""")
    private val SHA256_SHAPE = Regex("""^[0-9a-f]{64}$""")
    private val LINK_SHAPE = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)

    fun parse(text: String): NpsList = parse(StringReader(text))

    /** Reads the whole list. Throws [NpsFormatException] when a needed column is missing. */
    fun parse(reader: Reader): NpsList {
        val rows = ArrayList<Pair<Int, NpsTitle>>()
        val skipped = ArrayList<NpsSkip>()
        read(reader) { columns, cells, lineNo -> row(columns, cells, lineNo) { skipped += it }?.let { rows += lineNo to it } }
        return named(rows, skipped)
    }

    fun parseDlc(text: String): NpsDlcList = parseDlc(StringReader(text))

    /**
     * Milou r: reads NoPayStation's PS Vita DLC list (`PSV_DLCS.tsv`, the same columns as the games' list but the
     * firmware and version) the way [parse] reads the games': a DLC needs a PKG link and a real zRIF, and a content id
     * that names its row's title id and has a folder after it ([dlcFolderOf]). A second row of a content id is a
     * [NpsSkip.Reason.DUPLICATE]. Throws [NpsFormatException] when a needed column is missing.
     */
    fun parseDlc(reader: Reader): NpsDlcList {
        val dlcs = ArrayList<NpsDlc>()
        val skipped = ArrayList<NpsSkip>()
        val seen = HashSet<String>()
        read(reader) { columns, cells, lineNo ->
            val title = row(columns, cells, lineNo) { skipped += it } ?: return@read
            if (dlcFolderOf(title.contentId) == null || title.contentId.substring(7, 16) != title.titleId) {
                skipped += NpsSkip(lineNo, title.titleId, NpsSkip.Reason.BAD_CONTENT_ID)
            } else if (!seen.add(title.contentId)) {
                skipped += NpsSkip(lineNo, title.titleId, NpsSkip.Reason.DUPLICATE)
            } else {
                dlcs += NpsDlc(title.titleId, title.region, title.name, title.pkgUrl, title.zrif, title.contentId, title.fileSize, title.sha256)
            }
        }
        return NpsDlcList(dlcs, skipped)
    }

    private val DLC_CONTENT_ID = Regex("""^[A-Z]{2}\d{4}-[A-Z]{4}\d{5}_\d{2}-([A-Za-z0-9_]{1,16})$""")

    /**
     * The folder a DLC of [contentId] installs to in `ux0/addcont/<title id>/`: Vita3K's pkg installer names it by the
     * content id without its first 20 characters ("UP9000-PCSA00001_00-"). Null when [contentId] isn't one.
     */
    fun dlcFolderOf(contentId: String): String? = DLC_CONTENT_ID.matchEntire(contentId)?.groupValues?.get(1)

    /** The rows of a list after its header, each with the header's columns; a list without a header is an error. */
    private inline fun read(reader: Reader, each: (columns: Map<String, Int>, cells: List<String>, lineNo: Int) -> Unit) {
        val lines = (reader as? BufferedReader ?: BufferedReader(reader))
        var lineNo = 0
        var header: Map<String, Int>? = null
        while (true) {
            val raw = lines.readLine() ?: break
            lineNo++
            val line = (if (lineNo == 1) raw.removePrefix("\uFEFF") else raw).trimEnd('\r', '\n')
            if (line.isBlank()) continue
            val cells = line.split('\t')
            val columns = header
            if (columns == null) {
                header = columnsOf(cells)
                continue
            }
            each(columns, cells, lineNo)
        }
        if (header == null) throw NpsFormatException("Not a NoPayStation list: it is empty")
    }

    private fun columnsOf(cells: List<String>): Map<String, Int> {
        val byName = HashMap<String, Int>()
        cells.forEachIndexed { i, cell -> byName.putIfAbsent(cell.trim().lowercase(Locale.ROOT), i) }
        val missing = REQUIRED.filter { it.lowercase(Locale.ROOT) !in byName }
        if (missing.isNotEmpty()) {
            throw NpsFormatException("Not a NoPayStation list: no ${missing.joinToString { "\"$it\"" }} column")
        }
        return (REQUIRED + OPTIONAL).mapNotNull { name -> byName[name.lowercase(Locale.ROOT)]?.let { name to it } }.toMap()
    }

    /** The row's title, its file name still without the duplicate rule ([named]); null after telling [skip] why not. */
    private fun row(columns: Map<String, Int>, cells: List<String>, lineNo: Int, skip: (NpsSkip) -> Unit): NpsTitle? {
        fun cell(name: String): String = columns[name]?.let { cells.getOrNull(it) }?.trim().orEmpty()
        fun skipped(titleId: String, reason: NpsSkip.Reason): NpsTitle? = null.also { skip(NpsSkip(lineNo, titleId, reason)) }

        val titleId = cell(TITLE_ID).uppercase(Locale.ROOT)
        // Not even the cell is kept: a row whose cells moved could have anything there.
        if (!TITLE_ID_SHAPE.matches(titleId)) return skipped("", NpsSkip.Reason.BAD_TITLE_ID)
        val link = cell(PKG_LINK)
        if (!LINK_SHAPE.matches(link)) return skipped(titleId, NpsSkip.Reason.NO_PKG)
        val zrif = cell(ZRIF)
        if (zrif.uppercase(Locale.ROOT) in PLACEHOLDERS || !ZRIF_SHAPE.matches(zrif)) return skipped(titleId, NpsSkip.Reason.NO_ZRIF)
        val contentId = cell(CONTENT_ID)
        if (!CONTENT_ID_SHAPE.matches(contentId)) return skipped(titleId, NpsSkip.Reason.BAD_CONTENT_ID)

        val region = REGIONS[cell(REGION).uppercase(Locale.ROOT)] ?: UNKNOWN_REGION
        val name = normalizeName(cell(NAME)).ifEmpty { titleId }
        return NpsTitle(
            titleId = titleId,
            region = region,
            name = name,
            pkgUrl = link,
            zrif = zrif,
            contentId = contentId,
            fileSize = cell(FILE_SIZE).toLongOrNull()?.coerceAtLeast(0) ?: 0L,
            sha256 = cell(SHA256).lowercase(Locale.ROOT).takeIf { SHA256_SHAPE.matches(it) },
            requiredFw = cell(REQUIRED_FW).takeIf { it.isNotEmpty() && it.uppercase(Locale.ROOT) !in PLACEHOLDERS },
            appVersion = cell(APP_VERSION).takeIf { it.isNotEmpty() && it.uppercase(Locale.ROOT) !in PLACEHOLDERS },
            fileName = "$name ($region).pkg",
        )
    }

    /**
     * Gives titles that would share a file name (two title ids of one game in one region) their title id too:
     * downloads and the library tell files apart by name. A row with the same title id, region and name as an earlier
     * one is a [NpsSkip.Reason.DUPLICATE], and doesn't change the earlier one's name.
     */
    private fun named(rows: List<Pair<Int, NpsTitle>>, skipped: MutableList<NpsSkip>): NpsList {
        val titleIds = rows.groupBy({ it.second.fileName.lowercase(Locale.ROOT) }, { it.second.titleId })
            .mapValues { (_, ids) -> ids.distinct().size }
        val taken = HashSet<String>()
        val titles = ArrayList<NpsTitle>(rows.size)
        for ((lineNo, title) in rows) {
            val fileName = if (titleIds.getValue(title.fileName.lowercase(Locale.ROOT)) > 1) {
                "${title.name} (${title.region}) (${title.titleId}).pkg"
            } else title.fileName
            if (!taken.add(fileName.lowercase(Locale.ROOT))) {
                skipped += NpsSkip(lineNo, title.titleId, NpsSkip.Reason.DUPLICATE)
                continue
            }
            titles += title.copy(fileName = fileName)
        }
        skipped.sortBy { it.line }
        return NpsList(titles, skipped)
    }

    private val MARKS = Regex("""[\u2122\u00AE\u00A9]""")
    private val COLON = Regex("""\s*:\s+""")
    private val SLASHES = Regex("""[/\\|]""")
    private val DROPPED = Regex("""[*?<>\u0000-\u001f]""")
    private val SPACES = Regex("""\s+""")

    /**
     * A NoPayStation name as a No-Intro style title: ™, ® and © go, ": " becomes " - ", and the characters a file name
     * can't have are replaced (`/`, `\`, `|` and a ':' within a word by '-', '"' by "'") or dropped (`*?<>`).
     */
    fun normalizeName(raw: String): String =
        raw.replace(MARKS, "")
            .replace(COLON, " - ")
            .replace(':', '-')
            .replace(SLASHES, "-")
            .replace('"', '\'')
            .replace(DROPPED, "")
            .replace(SPACES, " ")
            .trim()
            .trimEnd('.')
            .trim()
}
