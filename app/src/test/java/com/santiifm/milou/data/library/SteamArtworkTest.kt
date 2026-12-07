package com.santiifm.milou.data.library

import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamArtworkTest {
    @Test fun `use the portrait path advertised by Steam including the asset hash and revision`() {
        val assets = JsonObject().apply {
            addProperty("asset_url_format", "steam/apps/3527290/${'$'}{FILENAME}?t=1792684718")
            addProperty("library_capsule", "480bd879ac737921bfa2529a6fea15961267ad21/library_600x900.jpg")
            addProperty("header", "31bac6b2eccf09b368f5e95ce510bae2baf3cfcd/header.jpg")
        }
        assertEquals("https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/3527290/" +
            "480bd879ac737921bfa2529a6fea15961267ad21/library_600x900.jpg?t=1792684718", SteamArtwork.coverUrl(assets))
    }

    @Test fun `a beta with no art borrows only from its named base game`() {
        val names = mapOf(1 to "Magicka", 2 to "Magicka 2", 3 to "Magicka 2: Spell Balance Beta",
            4 to "Magicka Origins", 5 to "Magicka Origins Demo", 6 to "Magicka Stories Demo")
        assertEquals(2, SteamArtwork.parentOf(3, names))
        assertEquals(4, SteamArtwork.parentOf(5, names))
        assertEquals(null, SteamArtwork.parentOf(6, names))
        assertEquals(null, SteamArtwork.parentOf(4, names))
    }

    @Test fun `prefer high resolution portrait art and use the published header if the listing has no portrait`() {
        val assets = JsonObject().apply {
            addProperty("asset_url_format", "steam/apps/333600/${'$'}{FILENAME}")
            addProperty("header", "assets/header_alt_assets_2.jpg")
        }
        val root = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/333600/"
        assertEquals(root + "assets/header_alt_assets_2.jpg", SteamArtwork.coverUrl(assets))
        assets.addProperty("library_capsule_2x", "library_600x900_2x.jpg")
        assertEquals(root + "library_600x900_2x.jpg", SteamArtwork.coverUrl(assets))
    }
}
