package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.GameKey
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class FeaturedListTest {
    @Test
    fun `the bundled list is the mockup's sixteen, in order, keyed like the catalog`() {
        val keys = FeaturedList.parse(File("src/main/assets/featured.json").readText())
        assertEquals(16, keys.size)
        assertEquals(GameKey("sony_playstation_portable", "wipeout pure"), keys.first())
        assertEquals(GameKey("nintendo_nintendo_ds", "chrono trigger"), keys.last())
        assertEquals(GameKey("sony_playstation", "final fantasy vii"), keys[13])
    }

    @Test
    fun `entries without a console or a title are skipped, and repeats count once`() {
        val keys = FeaturedList.parse(
            """{"featured": [{"consoleId": "a", "title": "One"}, {"title": "No console"}, {"consoleId": "b"},
               "junk", {"consoleId": "a", "title": "One"}, {"consoleId": "c", "title": "Two"}]}""",
        )
        assertEquals(listOf(GameKey("a", "one"), GameKey("c", "two")), keys)
    }
}
