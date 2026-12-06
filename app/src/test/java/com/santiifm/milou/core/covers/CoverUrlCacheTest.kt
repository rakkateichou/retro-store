package com.santiifm.milou.core.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoverUrlCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private fun cache(file: File) = CoverUrlCache(file, maxAgeMs = 14 * day) { now }

    @Test
    fun `a cover worked out once is known at the next start without its console's list`() {
        val file = File(tmp.root, CoverUrlCache.FILE)
        cache(file).put("snes/Chrono Trigger (USA)", "https://x/Chrono%20Trigger%20(USA).png")
        val next = cache(file)
        assertFalse(next.loaded)
        next.load()
        assertTrue(next.loaded)
        assertEquals("https://x/Chrono%20Trigger%20(USA).png", next["snes/Chrono Trigger (USA)"])
        assertNull(next["snes/Super Metroid (USA)"])
    }

    @Test
    fun `an answer older than the lists is worked out again, and the file is cleaned`() {
        val file = File(tmp.root, CoverUrlCache.FILE)
        cache(file).put("a", "https://old")
        now += 10 * day
        cache(file).put("b", "https://newer")
        now += 5 * day
        val c = cache(file)
        assertNull(c["a"])
        assertEquals("https://newer", c["b"])
        assertEquals(listOf("b"), file.readLines().map { it.substringBefore('\t') })
    }

    @Test
    fun `a line cut short by a kill is dropped and the next one starts on a line of its own`() {
        val file = File(tmp.root, CoverUrlCache.FILE)
        file.writeText(CoverUrlCache.line("a", "https://a", now) + "b\thttps://b")
        val c = cache(file)
        assertEquals("https://a", c["a"])
        assertNull(c["b"])
        c.put("c", "https://c")
        assertEquals(mapOf("a" to "https://a", "c" to "https://c"), file.readLines().associate { CoverUrlCache.parse(it)!!.let { (k, u) -> k to u } })
    }

    @Test
    fun `a missing file is no cover known, and a key with a tab isn't kept`() {
        val file = File(tmp.root, "none/" + CoverUrlCache.FILE)
        val c = cache(file)
        assertNull(c["a"])
        c.put("a\tb", "https://a")
        c.put("a", "")
        assertFalse(file.exists())
    }
}
