package com.santiifm.milou.store.steam

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamFiltersTest {
    private val index = SteamListings(File("src/main/assets/steam/listings.bin").readBytes())

    @Test fun `the published minimums and multiplayer categories select the intended games`() {
        val demanding = SteamFilter.HIGH_REQUIREMENTS.flag
        val multiplayer = SteamFilter.MULTIPLAYER_ONLY.flag
        assertEquals(demanding, index[1091500]?.flags) // Cyberpunk 2077
        assertEquals(demanding, index[1771300]?.flags) // Kingdom Come: Deliverance II
        assertEquals(demanding, index[2909400]?.flags) // Final Fantasy VII Rebirth repeats its GPU floor in parentheses.
        assertEquals(demanding, index[1903340]?.flags) // Expedition 33 specifies 6 GB for every GPU alternative.
        assertEquals(0, index[1551360]?.flags ?: 0) // Forza Horizon 5 also lists a lower-end GPU.
        assertEquals(multiplayer, index[730]?.flags) // Counter-Strike 2
        assertEquals(multiplayer, index[1422450]?.flags) // Deadlock
        assertEquals(multiplayer or demanding, index[2767030]?.flags) // Marvel Rivals
        assertEquals(0, index[620]?.flags ?: 0) // Portal 2 has both a campaign and co-op.
        assertEquals(0, index[239030]?.flags ?: 0) // Papers, Please
    }

    @Test fun `released games have a year and upcoming games have no guessed year`() {
        assertEquals(2013, index[239030]?.year)
        assertEquals(2011, index[620]?.year)
        assertEquals(null, index[1422450]?.year)
    }

    @Test fun `switches operate independently and installed and unclassified games stay available`() {
        val filters = SteamFilters()
        val game = SteamGame(730, "Counter-Strike 2", false)
        val demanding = SteamFilter.HIGH_REQUIREMENTS.flag
        val multi = SteamFilter.MULTIPLAYER_ONLY.flag
        val allowMulti = filters.with(SteamFilter.MULTIPLAYER_ONLY, false)
        assertEquals(false, filters.show(game, multi))
        assertEquals(true, allowMulti.show(game, multi))
        assertEquals(false, allowMulti.show(game, multi or demanding))
        assertEquals(true, filters.show(game.copy(installed = true), multi or demanding))
        assertEquals(true, filters.show(game, 0))
    }
}
