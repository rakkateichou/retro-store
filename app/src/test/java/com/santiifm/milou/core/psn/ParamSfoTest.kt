package com.santiifm.milou.core.psn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The installed app's `param.sfo`, from which the installer knows Vita3K has installed the title it was given. */
class ParamSfoTest {
    private val sfo = ParamSfo.build(
        mapOf(
            "APP_VER" to "01.02", "CATEGORY" to "gd", "CONTENT_ID" to "UP9000-PCSA00011_00-PDUSAP1648614961",
            "PARENTAL_LEVEL" to 5, "TITLE" to "Gravity Rush™", "TITLE_ID" to "PCSA00011",
        )
    )

    @Test
    fun `its strings and numbers are read`() {
        val parsed = ParamSfo.parse(sfo)!!

        assertEquals("PCSA00011", parsed.titleId)
        assertEquals("Gravity Rush™", parsed.title)
        assertEquals("gd", parsed.category)
        assertEquals("UP9000-PCSA00011_00-PDUSAP1648614961", parsed.contentId)
        assertEquals("01.02", parsed.appVersion)
        assertEquals(5, parsed.int("PARENTAL_LEVEL"))
    }

    @Test
    fun `anything else is no param sfo`() {
        assertNull(ParamSfo.parse(ByteArray(0)))
        assertNull(ParamSfo.parse("[vita_game_id] PCSA00011".toByteArray()))
        assertNull("cut short", ParamSfo.parse(sfo.copyOf(sfo.size - 12)))
        assertNull("its header only", ParamSfo.parse(sfo.copyOf(24)))
        assertNull("not the magic", ParamSfo.parse(sfo.copyOf().also { it[1] = 'X'.code.toByte() }))
    }
}
