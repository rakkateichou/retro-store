package com.santiifm.milou.store.steam

import com.google.gson.JsonObject
import com.santiifm.milou.data.library.SteamArtwork
import com.santiifm.milou.data.local.entity.joinBars
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.state.MediaStrip

internal object SteamPage {
    const val TRAILERS = "https://video.fastly.steamstatic.com/store_trailers/"
    private const val IMAGES = "https://shared.fastly.steamstatic.com/store_item_assets/"
    val fields = mapOf("include_basic_info" to true, "include_screenshots" to true,
        "include_trailers" to true, "include_assets" to true, "include_tag_count" to 20)

    // Steam's tags mix genres with themes and features. Only genres belong in the console genre filter.
    private val genres = mapOf(9 to "Strategy", 19 to "Action", 21 to "Adventure", 122 to "RPG",
        599 to "Simulation", 699 to "Racing", 701 to "Sports", 1625 to "Platformer", 1628 to "Metroidvania",
        1662 to "Survival", 1664 to "Puzzle", 1666 to "Card Game", 1667 to "Horror", 1698 to "Point & Click",
        1716 to "Roguelike", 1741 to "Turn-Based Strategy", 1743 to "Fighting", 1752 to "Rhythm",
        1774 to "Shooter", 3799 to "Visual Novel", 3810 to "Sandbox", 3959 to "Roguelite",
        4231 to "Action RPG", 4434 to "JRPG", 7178 to "Party Game", 21725 to "Tactical RPG")

    fun read(game: SteamGame, item: JsonObject): GameMetaEntity? {
        if (item.get("success")?.asInt != 1 || item.get("id")?.asInt != game.appId) return null
        val info = item.getAsJsonObject("basic_info")
        fun makers(field: String) = info?.getAsJsonArray(field)?.mapNotNull {
            it.asJsonObject.get("name")?.asString?.trim()?.takeIf(String::isNotEmpty)
        }?.distinct()?.joinToString(", ")?.ifBlank { null }
        val assets = item.getAsJsonObject("assets")
        val gallery = item.getAsJsonObject("screenshots")
        val shots = (gallery?.getAsJsonArray("all_ages_screenshots").orEmpty() +
            gallery?.getAsJsonArray("mature_content_screenshots").orEmpty())
            .mapNotNull { it.asJsonObject.get("filename")?.asString }
            .filter { it.startsWith("steam/apps/") }.distinct().take(MediaStrip.MAX_SHOTS).map { IMAGES + it }
        val trailers = item.getAsJsonObject("trailers")
        val video = listOf("highlights", "other_trailers").asSequence()
            .flatMap { trailers?.getAsJsonArray(it).orEmpty().asSequence() }
            .map { it.asJsonObject }.mapNotNull { trailer ->
                val path = trailer.getAsJsonArray("adaptive_trailers").orEmpty().map { it.asJsonObject }
                    .firstOrNull { it.get("encoding")?.asString == "hls_h264" }?.get("cdn_path")?.asString
                    ?.takeIf { it.endsWith(".m3u8") } ?: return@mapNotNull null
                val template = trailer.get("trailer_url_format")?.asString
                val frame = trailer.get("screenshot_medium")?.asString
                val preview = if (frame != null && template?.startsWith("steam/") == true)
                    IMAGES + template.replace("\${FILENAME}", frame) else null
                (TRAILERS + path) to preview
            }.firstOrNull()
        val tags = item.getAsJsonArray("tagids").orEmpty().mapNotNull { genres[it.asInt] }.distinct()
        val cover = assets?.let(SteamArtwork::coverUrl)
        return GameMetaEntity(consoleId = SteamLibrary.PLATFORM, titleKey = game.appId.toString(), lbId = 0,
            genres = joinBars(tags), year = game.year, developer = makers("developers"), publisher = makers("publishers"),
            players = null, overview = info?.get("short_description")?.asString?.trim()?.takeIf(String::isNotEmpty),
            videoId = video?.first, shots = joinBars(shots), titleShot = null, box = cover, poster = cover,
            trailerThumbnail = video?.second)
    }

    /** Some early Steam releases publish their copy and trailer only in the older storefront response. */
    fun supplement(page: GameMetaEntity, data: JsonObject): GameMetaEntity {
        val movies = data.getAsJsonArray("movies").orEmpty().map { it.asJsonObject }
            .sortedByDescending { it.get("highlight")?.asBoolean == true }
        val movie = movies.firstOrNull { it.get("hls_h264")?.asString?.contains(".steamstatic.com/store_trailers/") == true }
        val trailer = movie?.get("hls_h264")?.asString?.let { TRAILERS + it.substringAfter("/store_trailers/") }
        val shots = data.getAsJsonArray("screenshots").orEmpty().mapNotNull { it.asJsonObject.get("path_full")?.asString }
            .filter { it.startsWith("https://") }.distinct().take(MediaStrip.MAX_SHOTS)
        fun names(key: String) = data.getAsJsonArray(key).orEmpty().map { it.asString }.filter(String::isNotBlank)
            .distinct().joinToString(", ").ifBlank { null }
        return page.copy(
            overview = page.overview ?: data.get("short_description")?.asString?.trim()?.takeIf(String::isNotEmpty),
            genres = page.genres.ifBlank { joinBars(data.getAsJsonArray("genres").orEmpty().mapNotNull { it.asJsonObject.get("description")?.asString }) },
            developer = page.developer ?: names("developers"), publisher = page.publisher ?: names("publishers"),
            videoId = page.videoId ?: trailer,
            trailerThumbnail = if (page.videoId == null) movie?.get("thumbnail")?.asString else page.trailerThumbnail,
            shots = page.shots.ifBlank { joinBars(shots) },
        )
    }

    private fun com.google.gson.JsonArray?.orEmpty(): Iterable<com.google.gson.JsonElement> = this ?: emptyList()
}
