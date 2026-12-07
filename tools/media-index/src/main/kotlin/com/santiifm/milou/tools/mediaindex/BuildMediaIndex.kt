package com.santiifm.milou.tools.mediaindex

import com.google.gson.JsonParser
import com.google.gson.stream.JsonWriter
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.core.media.MediaKey
import com.santiifm.milou.core.media.MediaRecord
import com.santiifm.milou.core.platform.PlatformCatalog
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipFile
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import kotlin.system.exitProcess

/**
 * Milou r: builds the store's media index from the LaunchBox Games Database's `Metadata.zip` (or the
 * `Metadata.xml` in it): one `<platform id>.json.gz` ([MediaIndexFile]) per platform of
 * [PlatformCatalog.LAUNCHBOX], with every LaunchBox game of its LaunchBox platforms except ROM hacks, and a
 * `manifest.json` that lists them. `.github/workflows/media-index.yml` runs it weekly and publishes the files on the
 * `media-data` branch; the app fetches a console's file when the store first needs it.
 *
 *   ./gradlew -p tools/media-index run --args="<Metadata.zip or Metadata.xml> <out dir> <overrides.json>"
 *
 * `overrides.json` is kept by hand, for the titles the keys get wrong: `{"<platform id>": {"<catalog title>": <id>}}`,
 * the title as the catalog has it without its groups ("Legend of Zelda, The - Majora's Mask 3D"), the id LaunchBox's
 * DatabaseID, or 0 for "this title has no LaunchBox game". A retail edition can use {"id": ..., "year": ...}
 * to share the game's media while keeping its own release year. An id outside that platform fails the build.
 *
 * A platform with no games fails the build too: LaunchBox renamed it, and publishing an empty index would take the
 * facts away from every device; the last index stays published instead.
 */
fun main(args: Array<String>) {
    if (args.size == 3 && args[0] == "--abandonware") {
        classicPcMedia(File(args[1]), File(args[2]))
        return
    }
    if (args.size != 3) {
        System.err.println("usage: BuildMediaIndex <Metadata.zip or Metadata.xml> <out dir> <overrides.json>")
        exitProcess(2)
    }
    val (source, out, overridesFile) = args.map(::File)
    try {
        val overrides = BuildMediaIndex.readOverrides(overridesFile.readText())
        val data = LaunchBoxData.read(source, PlatformCatalog.LAUNCHBOX.values.flatten().toSet())
        val files = BuildMediaIndex.build(data, overrides)
        val empty = PlatformCatalog.LAUNCHBOX.keys - files.filter { it.games.isNotEmpty() }.map { it.platform }.toSet()
        require(empty.isEmpty()) { "no LaunchBox games for $empty: was a platform renamed? (PlatformCatalog.LAUNCHBOX)" }
        val built = LocalDate.now(ZoneOffset.UTC).toString()
        BuildMediaIndex.write(files, out, built)
        println("platform".padEnd(14) + "games".padStart(7) + "video".padStart(7) + "shots".padStart(7) + "keys".padStart(8) + "  file")
        for (f in files) {
            val file = File(out, BuildMediaIndex.fileName(f.platform))
            println(
                f.platform.padEnd(14) + "${f.games.size}".padStart(7) +
                    "${f.games.values.count { it.videoId != null }}".padStart(7) +
                    "${f.games.values.count { it.shots.isNotEmpty() }}".padStart(7) + "${f.keys.size}".padStart(8) +
                    "  ${file.name} ${file.length() / 1024} KB",
            )
        }
    } catch (e: IllegalArgumentException) {
        System.err.println("media index: ${e.message}")
        exitProcess(1)
    }
}

object BuildMediaIndex {
    /** Gameplay screenshots per game: the media strip shows a video, these, then the title screen. */
    const val SHOTS = 6

    /** An overview is cut at a word near this many characters (the median is 542; the page shows a few lines). */
    const val OVERVIEW = 700

    const val MANIFEST = "manifest.json"

    const val SOURCE = "https://gamesdb.launchbox-app.com/Metadata.zip"

    private val YOUTUBE_ID = Regex("""(?:v=|youtu\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})""")
    private val YOUTUBE_HOST = Regex("""^https?://(?:[a-z0-9-]+\.)?(?:youtube\.com|youtube-nocookie\.com|youtu\.be)/""", RegexOption.IGNORE_CASE)
    /** Image regions shown first: the store defaults to USA versions. No region at all is fine too. */
    private val PREFERRED_REGIONS = setOf("", "World", "North America", "United States")

    fun fileName(platform: String) = "$platform.json.gz"

    /**
     * The index of every platform in [platforms] (platform id to its LaunchBox platforms) that has games in [data].
     * [overrides]: platform id to (catalog title to LaunchBox id), [MediaKey.NO_MATCH] for none.
     */
    fun build(
        data: LaunchBoxData,
        overrides: Map<String, Map<String, TitleOverride>> = emptyMap(),
        platforms: Map<String, List<String>> = PlatformCatalog.LAUNCHBOX,
    ): List<MediaIndexFile> {
        val unknown = overrides.keys - platforms.keys
        require(unknown.isEmpty()) { "overrides for platforms without an index: $unknown" }
        return platforms.toSortedMap().map { (platform, launchBox) ->
            val games = data.games.filter { it.platform in launchBox && !it.isRomHack }
            val records = games.associate { it.id to record(it, data.images[it.id].orEmpty()) }
            val keys = MediaKey.index(games.map { g ->
                MediaKey.Candidate(g.id, listOf(g.name) + data.alternateNames[g.id].orEmpty(), g.isReleased, data.images[g.id]?.size ?: 0)
            })
            val own = overrides[platform].orEmpty().mapKeys { MediaKey.overrideKey(it.key) }
            val ids = own.mapValues { it.value.id }
            val missing = ids.filterValues { it != MediaKey.NO_MATCH && it !in records }
            require(missing.isEmpty()) { "overrides for $platform name games it doesn't have: $missing" }
            val years = own.mapNotNull { (title, entry) -> entry.year?.let { title to it } }.toMap()
            MediaIndexFile(platform, launchBox, MediaIndexFile.IMAGE_BASE, keys, ids, records, years)
        }
    }

    /** A LaunchBox game as the index keeps it. */
    fun record(game: LaunchBoxData.Game, images: List<LaunchBoxData.Image>): MediaRecord {
        // Stable: within the preferred regions, and within the rest, LaunchBox's own order.
        val ordered = images.sortedBy { if (it.region in PREFERRED_REGIONS) 0 else 1 }
        fun first(type: String) = ordered.firstOrNull { it.type == type }?.fileName
        return MediaRecord(
            id = game.id,
            name = game.name,
            year = game.year,
            genres = game.field("Genres")?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            developer = game.field("Developer"),
            publisher = game.field("Publisher"),
            players = game.field("MaxPlayers")?.toIntOrNull()?.takeIf { it > 0 },
            videoId = game.field("VideoURL")?.let(::youTubeId),
            titleShot = first("Screenshot - Game Title"),
            shots = ordered.filter { it.type == "Screenshot - Gameplay" }.map { it.fileName }.distinct().take(SHOTS),
            box = first("Box - Front") ?: first("Box - Front - Reconstructed"),
            poster = first("Poster") ?: first("Advertisement Flyer - Front"),
            overview = game.field("Overview")?.let(::cutOverview),
            ratings = game.field("CommunityRatingCount")?.toIntOrNull()?.takeIf { it > 0 },
        )
    }

    /** The YouTube id of a VideoURL, or null for any other site (Dailymotion, Bilibili...). */
    fun youTubeId(url: String): String? =
        url.trim().takeIf { YOUTUBE_HOST.containsMatchIn(it) }?.let { YOUTUBE_ID.find(it)?.groupValues?.get(1) }

    fun cutOverview(text: String): String? {
        val t = text.trim().replace("\r\n", "\n")
        if (t.isEmpty()) return null
        if (t.length <= OVERVIEW) return t
        return t.take(OVERVIEW).substringBeforeLast(' ').trimEnd() + "…"
    }

    data class TitleOverride(val id: Long, val year: Int? = null)

    fun readOverrides(json: String): Map<String, Map<String, TitleOverride>> {
        val root = JsonParser.parseString(json)
        require(root.isJsonObject) { "overrides.json isn't a JSON object" }
        return root.asJsonObject.entrySet().associate { (platform, titles) ->
            require(titles.isJsonObject) { "overrides.json: $platform isn't an object of titles" }
            platform to titles.asJsonObject.entrySet().associate { (title, value) ->
                val entry = if (value.isJsonObject) value.asJsonObject.let {
                    TitleOverride(it.get("id").asLong, it.get("year")?.asInt)
                } else TitleOverride(value.asLong)
                title to entry
            }
        }
    }

    /** Writes each index and the manifest into [out] (created if missing), and returns the manifest's text. */
    fun write(files: List<MediaIndexFile>, out: File, built: String): String {
        out.mkdirs()
        val entries = files.map { index ->
            val file = File(out, fileName(index.platform))
            file.outputStream().buffered().use { index.writeGz(it) }
            ManifestEntry(index.platform, file.name, index.games.size, file.length(), sha256(file))
        }
        val text = java.io.StringWriter().also { sw ->
            JsonWriter(sw).apply {
                setIndent("  ")
                beginObject()
                name("v").value(MediaIndexFile.VERSION.toLong())
                name("built").value(built)
                name("source").value(SOURCE)
                name("files").beginObject()
                for (e in entries) {
                    name(e.platform).beginObject()
                    name("file").value(e.file)
                    name("games").value(e.games.toLong())
                    name("bytes").value(e.bytes)
                    name("sha256").value(e.sha256)
                    endObject()
                }
                endObject()
                endObject()
                flush()
            }
        }.toString() + "\n"
        File(out, MANIFEST).writeText(text)
        return text
    }

    private class ManifestEntry(val platform: String, val file: String, val games: Int, val bytes: Long, val sha256: String)

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** The parts of LaunchBox's Metadata.xml the index needs: the games of some platforms, their other names and images. */
class LaunchBoxData(
    val games: List<Game>,
    /** DatabaseID to `<GameAlternateName>`s. */
    val alternateNames: Map<Long, List<String>>,
    /** DatabaseID to `<GameImage>`s, in the file's order. */
    val images: Map<Long, List<Image>>,
) {
    /** A `<Game>`: its child elements by name (Name, Platform, ReleaseDate, Genres...). */
    class Game(val id: Long, private val fields: Map<String, String>) {
        fun field(name: String): String? = fields[name]?.trim()?.takeIf { it.isNotEmpty() }
        val name: String get() = field("Name").orEmpty()
        val platform: String? get() = field("Platform")
        private val releaseType: String? get() = field("ReleaseType")
        /** "Released", or no type given. Unreleased, homebrew, unlicensed... lose a shared key to a released game. */
        val isReleased: Boolean get() = releaseType == null || releaseType == "Released"
        val isRomHack: Boolean get() = releaseType == "ROM Hack"
        val year: Int?
            get() = sequenceOf(field("ReleaseDate"), field("ReleaseYear"))
                .mapNotNull { it?.let { d -> YEAR.find(d)?.value?.toInt() } }.firstOrNull()

        private companion object {
            val YEAR = Regex("""^\d{4}""")
        }
    }

    /** A `<GameImage>`: Type ("Screenshot - Gameplay", "Box - Front"...), Region ("" when it has none), FileName. */
    class Image(val type: String, val region: String, val fileName: String)

    companion object {
        /**
         * Reads the games of the LaunchBox [platforms] from [source] (Metadata.zip, or the Metadata.xml in it), with
         * their alternate names and images. Two passes over the file: the images may come before the games.
         */
        fun read(source: File, platforms: Set<String>): LaunchBoxData {
            val games = ArrayList<Game>()
            open(source) { input ->
                records(input, setOf("Game")) { _, fields ->
                    val id = fields["DatabaseID"]?.trim()?.toLongOrNull() ?: return@records
                    if (fields["Platform"]?.trim() in platforms) games += Game(id, fields)
                }
            }
            val ids = games.mapTo(HashSet()) { it.id }
            val names = HashMap<Long, MutableList<String>>()
            val images = HashMap<Long, MutableList<Image>>()
            open(source) { input ->
                records(input, setOf("GameAlternateName", "GameImage")) { tag, fields ->
                    val id = fields["DatabaseID"]?.trim()?.toLongOrNull()?.takeIf { it in ids } ?: return@records
                    if (tag == "GameAlternateName") {
                        fields["AlternateName"]?.trim()?.takeIf { it.isNotEmpty() }?.let { names.getOrPut(id) { ArrayList() } += it }
                    } else {
                        val file = fields["FileName"]?.trim()?.takeIf { it.isNotEmpty() } ?: return@records
                        images.getOrPut(id) { ArrayList() } +=
                            Image(fields["Type"]?.trim().orEmpty(), fields["Region"]?.trim().orEmpty(), file)
                    }
                }
            }
            return LaunchBoxData(games, names, images)
        }

        private fun open(source: File, use: (InputStream) -> Unit) {
            if (source.extension.equals("zip", ignoreCase = true)) {
                ZipFile(source).use { zip ->
                    val entry = zip.getEntry("Metadata.xml") ?: throw IllegalArgumentException("no Metadata.xml in $source")
                    zip.getInputStream(entry).use { use(BufferedInputStream(it, 1 shl 16)) }
                }
            } else {
                FileInputStream(source).use { use(BufferedInputStream(it, 1 shl 16)) }
            }
        }

        /**
         * Streams the records directly under the root element whose tag is in [tags], each as its text children by
         * name (LaunchBox's records are flat).
         */
        private fun records(input: InputStream, tags: Set<String>, each: (tag: String, fields: Map<String, String>) -> Unit) {
            // No DTDs and so no entities of its own: the JDK's limits on entity expansion only get in the way of a
            // 530 MB file full of &amp;.
            System.setProperty("jdk.xml.totalEntitySizeLimit", "0")
            System.setProperty("jdk.xml.entityExpansionLimit", "0")
            val factory = XMLInputFactory.newInstance().apply {
                setProperty(XMLInputFactory.SUPPORT_DTD, false)
                setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
                setProperty(XMLInputFactory.IS_COALESCING, true)
            }
            val r = factory.createXMLStreamReader(input)
            try {
                var depth = 0
                while (r.hasNext()) {
                    when (r.next()) {
                        XMLStreamConstants.START_ELEMENT -> {
                            depth++
                            if (depth == 2 && r.localName in tags) {
                                val tag = r.localName
                                val fields = HashMap<String, String>()
                                while (true) {
                                    val event = r.next()
                                    if (event == XMLStreamConstants.START_ELEMENT) fields[r.localName] = r.elementText
                                    else if (event == XMLStreamConstants.END_ELEMENT) break
                                }
                                depth--
                                each(tag, fields)
                            }
                        }
                        XMLStreamConstants.END_ELEMENT -> depth--
                    }
                }
            } finally {
                r.close()
            }
        }
    }
}
