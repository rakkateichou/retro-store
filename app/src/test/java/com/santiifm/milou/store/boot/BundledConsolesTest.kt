package com.santiifm.milou.store.boot

import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.model.ContentType
import com.santiifm.milou.data.model.UrlEntry
import com.santiifm.milou.data.service.NpsTsvScrapingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BundledConsolesTest {
    private val upstream = BundledConsoles.parse(
        """{"sony": {
            "playstation": {"urls": [{"url": "magnet:?xt=urn:btih:ps1"}]},
            "playstation_vita": {"urls": [{"url": "magnet:?xt=urn:btih:upstream-vita"}]},
            "playstation_2": {"urls": [{"url": "magnet:?xt=urn:btih:ps2"}]}
        }}"""
    )

    @Test
    fun `the fork's list adds its consoles and manufacturers after upstream's`() {
        val fork = BundledConsoles.parse("""{"nec": {"pc_engine": {"urls": []}}, "sony": {"psp_go": {"urls": []}}}""")

        val merged = BundledConsoles.merge(upstream, fork)

        assertEquals(
            listOf("sony_playstation", "sony_playstation_vita", "sony_playstation_2", "nec_pc_engine", "sony_psp_go"),
            merged.consoles.map { it.id },
        )
        assertEquals(listOf(ManufacturerEntity("sony", "Sony"), ManufacturerEntity("nec", "NEC")), merged.manufacturers)
    }

    @Test
    fun `a console in both lists is the fork's, in upstream's place`() {
        val fork = BundledConsoles.parse(
            """{"sony": {"playstation_vita": {"urls": [{"url": "https://example.invalid/PSV_GAMES.tsv"}]}}}"""
        )

        val merged = BundledConsoles.merge(upstream, fork)

        assertEquals(listOf("sony_playstation", "sony_playstation_vita", "sony_playstation_2"), merged.consoles.map { it.id })
        assertEquals(
            listOf(UrlEntry("https://example.invalid/PSV_GAMES.tsv", ContentType.GAME)),
            BundledConsoles.urlEntries(merged.consoles[1].urls),
        )
    }

    @Test
    fun `the app's own list has the PS Vita, from NoPayStation's list`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        val vita = BundledConsoles.read(context.assets).consoles.single { it.id == "sony_playstation_vita" }

        assertEquals("sony", vita.manufacturerId)
        val urls = BundledConsoles.urlEntries(vita.urls)
        assertEquals(listOf(UrlEntry("https://nopaystation.com/tsv/PSV_GAMES.tsv", ContentType.GAME)), urls)
        assertTrue("the scrape reads it as a NoPayStation list", NpsTsvScrapingService.handles(urls.single().url))
    }

    @Test
    fun `the app's own list has the later consoles, each a torrent of games in its own library folder`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val consoles = BundledConsoles.read(context.assets).consoles.associateBy { it.id }

        val later = mapOf(
            "nintendo_wii" to ("Wii" to "wii"),
            "sega_saturn" to ("Saturn" to "saturn"),
            "sega_game_gear" to ("Game Gear" to "gamegear"),
            "nec_pc_engine" to ("PC Engine" to "pcengine"),
            "nec_pc_engine_cd" to ("PC Engine CD" to "pcenginecd"),
            "nintendo_switch" to ("Switch" to "switch"),
        )
        val hashes = HashSet<String>()
        for ((id, nameFolder) in later) {
            val console = consoles.getValue(id)
            assertEquals(nameFolder.first, console.name)
            assertEquals(nameFolder.second, com.santiifm.milou.store.model.ObjectFormat.folder(id))
            val url = BundledConsoles.urlEntries(console.urls).single()
            assertEquals(ContentType.GAME, url.contentType)
            assertTrue(id, url.url.matches(Regex("""magnet:\?xt=urn:btih:[0-9a-f]{40}&.*tr=.+""")))
            hashes += url.url.substringAfter("btih:").take(40)
        }
        assertEquals("a torrent of its own each", later.size, hashes.size)
        assertEquals("upstream's consoles are all still there", 17, consoles.keys.count { !it.startsWith("nec_") && it !in later && it != "sony_playstation_vita" })
    }
}
