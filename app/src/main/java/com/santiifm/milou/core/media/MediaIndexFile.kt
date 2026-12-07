package com.santiifm.milou.core.media

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Milou r: one library platform's media index, `<platform id>.json.gz` on the `media-data` branch: every LaunchBox
 * game of the platform (ROM hacks left out) with its facts and image names, the keys catalog titles find them by
 * ([MediaKey.index]), and the hand-kept overrides. The builder (`tools/media-index`) writes it and the app reads it,
 * both through this class, so the format has one definition.
 *
 * ```
 * {"v":1,"platform":"psp","launchbox":["Sony PSP","Sony PSP Minis"],"img":"https://images.launchbox-app.com/",
 *  "keys":{"locoroco":7094},"overrides":{"punch-out!!":219076},
 *  "games":{"7094":{"name":"LocoRoco","y":2006,"g":["Platform"],"d":"Japan Studio","p":"Sony Computer Entertainment",
 *    "n":1,"v":"pFKpyScxv0k","t":"<title screen>.png","s":["<gameplay>.png"],"b":"<box front>.jpg","o":"The blob-like...",
 *    "r":40,"f":"<poster or flyer>.jpg"}}}
 * ```
 * Images are file names on [imageBase]. Written with sorted keys and games in id order, so the same data gives the
 * same bytes (and the same ETag on raw.githubusercontent.com, so devices get a 304).
 */
data class MediaIndexFile(
    /** The library platform's id ("psp"): the file's name. */
    val platform: String,
    /** The LaunchBox platforms it was built from. */
    val launchBox: List<String>,
    /** Where the images are: "https://images.launchbox-app.com/". */
    val imageBase: String,
    /** Every key of every game, with the game it finds ([MediaKey.index]). */
    val keys: Map<String, Long>,
    /** Title key ([MediaKey.overrideKey]) to LaunchBox id, [MediaKey.NO_MATCH] for "none". */
    val overrides: Map<String, Long>,
    val games: Map<Long, MediaRecord>,
    /** Catalog editions that shipped in a different year from the game whose media they share. */
    val editionYears: Map<String, Int> = emptyMap(),
) {
    /** The game of a catalog title ([MediaKey.find]), or null. */
    fun find(title: String): MediaRecord? {
        val game = games[idOf(title)] ?: return null
        val year = editionYears[MediaKey.overrideKey(title)] ?: return game
        return game.copy(year = year)
    }

    /** The LaunchBox id of a catalog title ([MediaKey.find]), or null: also in an index read without its games. */
    fun idOf(title: String): Long? = MediaKey.find(title, keys, overrides)

    fun write(out: OutputStream) {
        val w = JsonWriter(OutputStreamWriter(out, Charsets.UTF_8))
        w.beginObject()
        w.name("v").value(VERSION.toLong())
        w.name("platform").value(platform)
        w.name("launchbox").beginArray().also { launchBox.forEach { n -> w.value(n) } }.endArray()
        w.name("img").value(imageBase)
        w.name("keys").beginObject().also { keys.toSortedMap().forEach { (k, id) -> w.name(k).value(id) } }.endObject()
        w.name("overrides").beginObject()
            .also { overrides.toSortedMap().forEach { (k, id) -> w.name(k).value(id) } }.endObject()
        if (editionYears.isNotEmpty()) {
            w.name("editionYears").beginObject()
            editionYears.toSortedMap().forEach { (title, year) -> w.name(title).value(year.toLong()) }
            w.endObject()
        }
        w.name("games").beginObject()
        for ((id, g) in games.toSortedMap()) {
            w.name(id.toString()).beginObject()
            w.name("name").value(g.name)
            g.year?.let { w.name("y").value(it.toLong()) }
            if (g.genres.isNotEmpty()) w.name("g").beginArray().also { g.genres.forEach { x -> w.value(x) } }.endArray()
            g.developer?.let { w.name("d").value(it) }
            g.publisher?.let { w.name("p").value(it) }
            g.players?.let { w.name("n").value(it.toLong()) }
            g.videoId?.let { w.name("v").value(it) }
            g.titleShot?.let { w.name("t").value(it) }
            if (g.shots.isNotEmpty()) w.name("s").beginArray().also { g.shots.forEach { x -> w.value(x) } }.endArray()
            g.box?.let { w.name("b").value(it) }
            g.overview?.let { w.name("o").value(it) }
            g.ratings?.let { w.name("r").value(it.toLong()) }
            g.poster?.let { w.name("f").value(it) }
            w.endObject()
        }
        w.endObject()
        w.endObject()
        w.flush()
    }

    fun writeGz(out: OutputStream) {
        // GZIPOutputStream writes no time or name into the header: the same index gives the same bytes.
        GZIPOutputStream(out).use { write(it) }
    }

    companion object {
        /** The format's version: an app reads only the versions it knows ([read] throws on a newer one). */
        const val VERSION = 1

        const val IMAGE_BASE = "https://images.launchbox-app.com/"

        fun readGz(input: InputStream, withGames: Boolean = true): MediaIndexFile =
            GZIPInputStream(input).use { read(it, withGames) }

        /**
         * Reads an index; throws [IOException] when it isn't one, or is of a newer [VERSION]. Without [withGames] its
         * games are skipped (none in [games]): enough to tell which LaunchBox game a title is ([find] gives null).
         */
        fun read(input: InputStream, withGames: Boolean = true): MediaIndexFile {
            val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
            var version = -1
            var platform: String? = null
            var launchBox = emptyList<String>()
            var imageBase = IMAGE_BASE
            var keys = emptyMap<String, Long>()
            var overrides = emptyMap<String, Long>()
            var editionYears = emptyMap<String, Int>()
            var games = emptyMap<Long, MediaRecord>()
            try {
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "v" -> version = r.nextInt().also { if (it > VERSION) throw IOException("media index v$it is newer than v$VERSION") }
                        "platform" -> platform = r.nextString()
                        "launchbox" -> launchBox = r.strings()
                        "img" -> imageBase = r.nextString()
                        "keys" -> keys = r.ids()
                        "overrides" -> overrides = r.ids()
                        "editionYears" -> if (withGames) editionYears = r.ids().mapValues { it.value.toInt() } else r.skipValue()
                        "games" -> if (withGames) games = r.games() else r.skipValue()
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            } catch (e: IllegalStateException) {
                throw IOException("not a media index: ${e.message}", e)
            } catch (e: NumberFormatException) {
                throw IOException("not a media index: ${e.message}", e)
            }
            if (version < 1 || platform == null) throw IOException("not a media index (no version or platform)")
            return MediaIndexFile(platform, launchBox, imageBase, keys, overrides, games, editionYears)
        }

        private fun JsonReader.strings(): List<String> = buildList {
            beginArray()
            while (hasNext()) add(nextString())
            endArray()
        }

        private fun JsonReader.ids(): Map<String, Long> = buildMap {
            beginObject()
            while (hasNext()) put(nextName(), nextLong())
            endObject()
        }

        private fun JsonReader.games(): Map<Long, MediaRecord> = buildMap {
            beginObject()
            while (hasNext()) {
                val id = nextName().toLong()
                put(id, record(id))
            }
            endObject()
        }

        private fun JsonReader.record(id: Long): MediaRecord {
            var name = ""
            var year: Int? = null
            var genres = emptyList<String>()
            var developer: String? = null
            var publisher: String? = null
            var players: Int? = null
            var videoId: String? = null
            var titleShot: String? = null
            var shots = emptyList<String>()
            var box: String? = null
            var overview: String? = null
            var ratings: Int? = null
            var poster: String? = null
            beginObject()
            while (hasNext()) {
                val field = nextName()
                if (peek() == JsonToken.NULL) { nextNull(); continue }
                when (field) {
                    "name" -> name = nextString()
                    "y" -> year = nextInt()
                    "g" -> genres = strings()
                    "d" -> developer = nextString()
                    "p" -> publisher = nextString()
                    "n" -> players = nextInt()
                    "v" -> videoId = nextString()
                    "t" -> titleShot = nextString()
                    "s" -> shots = strings()
                    "b" -> box = nextString()
                    "o" -> overview = nextString()
                    "r" -> ratings = nextInt()
                    "f" -> poster = nextString()
                    else -> skipValue()
                }
            }
            endObject()
            return MediaRecord(id, name, year, genres, developer, publisher, players, videoId, titleShot, shots, box, overview, ratings, poster)
        }
    }
}

/** A LaunchBox game in the media index. Images are file names on [MediaIndexFile.imageBase]. */
data class MediaRecord(
    /** LaunchBox's DatabaseID. */
    val id: Long,
    val name: String,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val developer: String? = null,
    val publisher: String? = null,
    /** MaxPlayers. */
    val players: Int? = null,
    /** The YouTube id of its video (a trailer, gameplay or a longplay: LaunchBox's VideoURL). */
    val videoId: String? = null,
    /** A "Screenshot - Game Title". */
    val titleShot: String? = null,
    /** Up to six "Screenshot - Gameplay", North American and region-free ones first. */
    val shots: List<String> = emptyList(),
    /** A "Box - Front", North American and region-free first. */
    val box: String? = null,
    /** The overview, cut at a word near 700 characters. */
    val overview: String? = null,
    /**
     * How many LaunchBox users rated it (CommunityRatingCount): the store's popularity, which fills its Featured shelf.
     * Never shown (the store has no ratings).
     */
    val ratings: Int? = null,
    /**
     * A "Poster", else an "Advertisement Flyer - Front" (the ads of the time), North American and region-free first:
     * the store's walls hang it. Added after [VERSION] 1: an app that doesn't know it skips it.
     */
    val poster: String? = null,
)
