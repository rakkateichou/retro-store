package com.santiifm.milou.store.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextClipTest {
    @Test
    fun `a text that fits is left as it is`() {
        assertEquals("Short and sweet.", TextClip.words("Short and sweet.", 40))
    }

    @Test
    fun `a long text is cut at the word before the limit, with an ellipsis`() {
        val text = "WipEout Pure is the first adaptation for the PSP of the long-running Wipeout series. ".repeat(40)
        val clip = TextClip.words(text, 120)
        assertTrue(clip.length <= 121)
        assertTrue(clip.endsWith("…"))
        assertTrue("whole words", text.startsWith(clip.dropLast(1)) && text[clip.length - 1] == ' ')
    }

    @Test
    fun `one word longer than the limit is cut at it`() {
        assertEquals("a".repeat(10) + "…", TextClip.words("a".repeat(50), 10))
    }
}
