package com.santiifm.milou.tools.mediaindex

import com.google.gson.JsonParser
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.abs

/** Match each My Abandonware edition against its own platform before packaging its media for offline use. */
internal fun classicPcMedia(source: File, listings: File) {
    val platforms = mapOf("dos" to listOf("MS-DOS"), "windows" to listOf("Windows"))
    val data = LaunchBoxData.read(source, platforms.values.flatten().toSet())
    for (index in BuildMediaIndex.build(data, platforms = platforms)) {
        val titles = GZIPInputStream(File(listings, "${index.platform}.json.gz").inputStream()).bufferedReader().use {
            JsonParser.parseReader(it).asJsonArray
        }
        val matched = titles.mapNotNull { entry ->
            val row = entry.asJsonArray
            val game = index.find(row[1].asString) ?: return@mapNotNull null
            val year = row[2].asString.toIntOrNull()
            if (year != null && game.year != null && abs(year - game.year) > 4) return@mapNotNull null
            row[0].asString to game.id
        }.toMap()
        require(matched.isNotEmpty()) { "No matches for ${index.platform}" }
        val ids = matched.values.toSet()
        val result = index.copy(keys = matched, games = index.games.filterKeys { it in ids })
        File(listings, "${index.platform}-media.json.gz").outputStream().use { result.writeGz(it) }
        println("${index.platform}: ${matched.size} of ${titles.size()} titles matched")
    }
}
