package com.santiifm.milou.store.steam

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamFiltersTest {
    private val index = SteamListings(File("src/main/assets/steam/listings.bin").readBytes())

    @Test fun `the published minimums and multiplayer categories select the intended games`() {
        val demanding = SteamFilter.HIGH_REQUIREMENTS.flag
        val multiplayer = SteamFilter.MULTIPLAYER_ONLY.flag
        assertEquals(demanding, index[1174180]?.flags) // Red Dead Redemption 2 has no DX12 minimum.
        assertEquals(demanding or multiplayer, index[1404210]?.flags) // Red Dead Online
        assertEquals(demanding, index[1091500]?.flags) // Cyberpunk 2077
        assertEquals(demanding, index[1771300]?.flags) // Kingdom Come: Deliverance II
        assertEquals(demanding, index[2909400]?.flags) // Final Fantasy VII Rebirth repeats its GPU floor in parentheses.
        assertEquals(demanding, index[1903340]?.flags) // Expedition 33 specifies 6 GB for every GPU alternative.
        assertEquals(demanding, index[1245620]?.flags) // Elden Ring specifies a 3 GB and a 4 GB GPU alongside 12 GB RAM.
        assertEquals(demanding, index[1190460]?.flags) // Death Stranding, delisted original
        assertEquals(demanding, index[1850570]?.flags) // Director's Cut
        assertEquals(demanding, index[2246340]?.flags) // Monster Hunter Wilds writes "(VRAM 6GB)" after the model.
        assertEquals(0, index[570940]?.flags) // Dark Souls Remastered
        assertEquals(0, index[3527290]?.flags) // PEAK has a lighter GPU option and no AVX requirement.
        assertEquals(demanding, index[1551360]?.flags) // Forza Horizon 5 requires a discrete GPU, DX12 and 110 GB.
        assertEquals(demanding, index[990080]?.flags) // Hogwarts Legacy
        assertEquals(demanding, index[1716740]?.flags) // Starfield abbreviates its GeForce model.
        assertEquals(demanding, index[1196590]?.flags) // Resident Evil Village uses a full-width slash between GPUs.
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
