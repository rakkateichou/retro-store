package com.santiifm.milou.store.steam

import com.google.gson.JsonParser
import com.santiifm.milou.store.meta.GameMetaRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SteamPageTest {
    private val game = SteamGame(42, "Game", false, 2015)

    @Test fun `store pages preserve ordered screenshots and a playable HLS trailer`() {
        val item = JsonParser.parseString("""
            {"id":42,"success":1,"basic_info":{"short_description":"A story.","developers":[{"name":"Studio"}],
             "publishers":[{"name":"Publisher"}]},"tagids":[4182,122,21],
             "screenshots":{"all_ages_screenshots":[{"filename":"steam/apps/42/first.jpg"},{"filename":"steam/apps/42/first.jpg"},
             {"filename":"steam/apps/42/new/second.jpg"}]},"trailers":{"highlights":[{"all_ages":true,
             "trailer_url_format":"steam/apps/${'$'}{FILENAME}?t=12","screenshot_medium":"789/movie.jpg","adaptive_trailers":[
             {"encoding":"dash_av1","cdn_path":"42/av1.mpd"},{"encoding":"hls_h264","cdn_path":"42/video.m3u8"}]}]}}
        """).asJsonObject
        val meta = GameMetaRow(SteamPage.read(game, item)!!, "").toMeta()
        assertEquals(listOf("RPG", "Adventure"), meta.genres)
        assertEquals("Studio", meta.developer)
        assertEquals("Publisher", meta.publisher)
        assertEquals("A story.", meta.overview)
        assertEquals(2015, meta.year)
        assertEquals(SteamPage.TRAILERS + "42/video.m3u8", meta.videoId)
        assertEquals("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/789/movie.jpg?t=12", meta.trailerThumbnail)
        assertEquals(listOf("first.jpg", "new/second.jpg"), meta.shots.map { it.substringAfter("/42/") })
    }

    @Test fun `legacy details supply a synopsis, full screenshots and the matching trailer still`() {
        val page = SteamPage.read(game, JsonParser.parseString("""{"id":42,"success":1}""").asJsonObject)!!
        val data = JsonParser.parseString("""
            {"short_description":"The original synopsis.","genres":[{"description":"Adventure"}],"developers":["Studio"],
             "screenshots":[{"path_full":"https://shared.akamai.steamstatic.com/shot.jpg"}],
             "movies":[{"highlight":true,"hls_h264":"https://video.akamai.steamstatic.com/store_trailers/42/film.m3u8?t=7",
             "thumbnail":"https://shared.akamai.steamstatic.com/still.jpg"}]}
        """).asJsonObject
        val result = GameMetaRow(SteamPage.supplement(page, data), "").toMeta()
        assertEquals("The original synopsis.", result.overview)
        assertEquals(listOf("Adventure"), result.genres)
        assertEquals(listOf("https://shared.akamai.steamstatic.com/shot.jpg"), result.shots)
        assertEquals(SteamPage.TRAILERS + "42/film.m3u8?t=7", result.videoId)
        assertEquals("https://shared.akamai.steamstatic.com/still.jpg", result.trailerThumbnail)
    }

    @Test fun `a delisted entry cannot erase saved metadata or borrow another game's media`() {
        assertNull(SteamPage.read(game, JsonParser.parseString("""{"id":42,"success":2}""").asJsonObject))
        assertNull(SteamPage.read(game, JsonParser.parseString("""{"id":7,"success":1}""").asJsonObject))
        val empty = SteamPage.read(game, JsonParser.parseString("""{"id":42,"success":1}""").asJsonObject)!!
        assertNull(empty.videoId)
        assertEquals("", empty.shots)
    }
}
