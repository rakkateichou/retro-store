package com.santiifm.milou.store.media

import org.junit.Assert.assertEquals
import org.junit.Test

/** A trailer's black bars, read off its thumbnail, so its picture fills the preview tiles. */
class TrailerFrameTest {
    private val black = 0xFF080808.toInt()
    private val grey = 0xFF8A7F70.toInt()

    /** A [w] x [h] picture: black, with grey inside [l] until [r] across and [t] until [b] down. */
    private fun picture(w: Int, h: Int, l: Int = 0, t: Int = 0, r: Int = w, b: Int = h) =
        IntArray(w * h) { i -> if (i % w in l until r && i / w in t until b) grey else black }

    @Test
    fun `a 16_9 thumbnail of a 4_3 picture between bars is cut to its picture and stretched across to fill`() {
        val px = picture(320, 180, l = 40, r = 280)
        val box = TrailerFrame.content(px, 320, 180)
        assertEquals(TrailerFrame.Box(40, 0, 280, 180), box)
        assertEquals(4f / 3f, TrailerFrame.stretch(box, 320), 1e-4f)
    }

    @Test
    fun `a narrow picture is stretched no more than the most, and one with bars only over and under is cut but not stretched`() {
        val square = TrailerFrame.content(picture(320, 180, l = 70, r = 250), 320, 180)
        assertEquals(TrailerFrame.Box(70, 0, 250, 180), square)
        assertEquals(TrailerFrame.MAX_STRETCH, TrailerFrame.stretch(square, 320), 0f)
        val wide = TrailerFrame.content(picture(320, 180, t = 24, b = 156), 320, 180)
        assertEquals(TrailerFrame.Box(0, 24, 320, 156), wide)
        assertEquals(1f, TrailerFrame.stretch(wide, 320), 0f)
    }

    @Test
    fun `a dark scene, or a thin dark edge, has no bars`() {
        // A mask on black: the dark fades into its sides, no sharp edge where a bar would end.
        val w = 320
        val h = 180
        val mask = IntArray(w * h) { i ->
            val dx = i % w - w / 2
            val dy = i / w - h / 2
            if (dx * dx + dy * dy <= 70 * 70) grey else black
        }
        assertEquals(TrailerFrame.Box(0, 0, w, h), TrailerFrame.content(mask, w, h))
        assertEquals(TrailerFrame.Box(0, 0, w, h), TrailerFrame.content(picture(w, h, l = 3, r = w - 2), w, h))
        assertEquals("bars of different widths are the picture's", TrailerFrame.Box(0, 0, w, h), TrailerFrame.content(picture(w, h, l = 12, r = w - 60), w, h))
    }
}
