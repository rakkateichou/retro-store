package com.santiifm.milou.tools.mediaindex

import com.google.gson.JsonParser
import com.santiifm.milou.core.media.MediaKey
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.abs

/** Preserve letters in every script. A Russian or Japanese sequel can never become just "2". */
internal class ClassicNames(games: List<LaunchBoxData.Game>, aliases: Map<Long, List<String>>) {
    private val names = mutableMapOf<String, MutableSet<LaunchBoxData.Game>>()

    init {
        for (game in games) for (name in listOf(game.name) + aliases[game.id].orEmpty()) {
            for (key in keys(name)) names.getOrPut(key) { mutableSetOf() }.add(game)
        }
    }

    fun find(title: String, year: Int?): Long? {
        for (key in keys(title)) {
            val candidates = names[key] ?: continue
            val plausible = candidates.filter { year == null || it.year == null || abs(year - it.year!!) <= 4 }
            return (plausible.singleOrNull() ?: plausible.singleOrNull { year != null && it.year == year })?.id
        }
        return null
    }

    private fun keys(name: String): List<String> {
        val words = Normalizer.normalize(MediaKey.display(name), Normalizer.Form.NFKD).lowercase(Locale.ROOT)
            .replace(MARKS, "").replace("&", " and ").replace("+", " plus ").replace("'", "")
        val exact = SEPARATORS.replace(words, " ").trim().removePrefix("the ")
        if (exact.isBlank()) return emptyList()
        // The console catalog's loose matcher is ASCII-based. Use it only if no title letters would be lost.
        val loose = if (words.any { it.isLetter() && it.code > 127 }) "" else MediaKey.loose(name)
        return buildList {
            add("exact/$exact")
            if (loose.any(Char::isLetter)) add("loose/$loose")
        }
    }

    private companion object {
        val MARKS = Regex("""\p{M}+""")
        val SEPARATORS = Regex("""[^\p{L}\p{N}]+""")
    }
}

/** Match each My Abandonware edition against its own platform before packaging its media for offline use. */
internal fun classicPcMedia(source: File, listings: File) {
    val platforms = mapOf("dos" to listOf("MS-DOS"), "windows" to listOf("Windows"))
    val data = LaunchBoxData.read(source, platforms.values.flatten().toSet())
    for (index in BuildMediaIndex.build(data, platforms = platforms)) {
        val titles = GZIPInputStream(File(listings, "${index.platform}.idx").inputStream()).bufferedReader().use {
            JsonParser.parseReader(it).asJsonArray
        }
        val names = ClassicNames(data.games.filter { it.platform in platforms.getValue(index.platform) && !it.isRomHack }, data.alternateNames)
        val matched = titles.mapNotNull { entry ->
            val row = entry.asJsonArray
            val year = row[2].asString.toIntOrNull()
            val id = names.find(row[1].asString, year) ?: return@mapNotNull null
            row[0].asString to id
        }.toMap()
        require(matched.isNotEmpty()) { "No matches for ${index.platform}" }
        val ids = matched.values.toSet()
        val records = index.games.filterKeys { it in ids }.mapValues { (id, record) ->
            if (record.box != null) record else {
                val images = data.images[id].orEmpty()
                val box = listOf("Fanart - Box - Front", "Box - 3D").firstNotNullOfOrNull { type ->
                    images.firstOrNull { it.type == type }?.fileName
                }
                record.copy(box = box)
            }
        }
        val result = index.copy(keys = matched, games = records)
        File(listings, "${index.platform}-media.idx").outputStream().use { result.writeGz(it) }
        println("${index.platform}: ${matched.size} of ${titles.size()} titles matched")
    }
}
