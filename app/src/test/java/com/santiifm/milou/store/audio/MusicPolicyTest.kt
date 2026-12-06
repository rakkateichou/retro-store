package com.santiifm.milou.store.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPolicyTest {
    private fun started(otherAppPlaying: Boolean = false) = MusicPolicy().apply { onStart(otherAppPlaying) }

    @Test
    fun `plays exactly when enabled, audible, started, screen on, no trailer and not yielded`() {
        for (bits in 0 until 64) {
            val enabled = bits and 1 != 0
            val volume = if (bits and 2 != 0) 7 else 0
            val start = bits and 4 != 0
            val screenOn = bits and 8 != 0
            val trailer = bits and 16 != 0
            val yielded = bits and 32 != 0

            val p = MusicPolicy()
            p.enabled = enabled
            p.volume = volume
            p.screenOn = screenOn
            if (start) p.onStart(otherAppPlaying = yielded)
            if (trailer) p.trailerStarted()
            if (!start && yielded) { // yielding needs a start: start, give way, then leave the front
                p.onStart(otherAppPlaying = true)
                p.onStop(changingConfigurations = false)
            }

            val expected = enabled && volume > 0 && start && screenOn && !trailer && !yielded
            assertEquals("enabled=$enabled volume=$volume started=$start screenOn=$screenOn trailer=$trailer yielded=$yielded",
                expected, p.shouldPlay)
        }
    }

    @Test
    fun `on unless switched off, at 7 of 10, and not before the store is in front`() {
        val p = MusicPolicy()
        assertTrue(p.enabled)
        assertEquals(7, p.volume)
        assertFalse(p.shouldPlay)
        p.onStart(otherAppPlaying = false)
        assertTrue(p.shouldPlay)
    }

    @Test
    fun `another app playing at start keeps it silent until the next start`() {
        val p = started(otherAppPlaying = true)
        assertFalse(p.shouldPlay)
        assertTrue(p.yielded)

        p.onStop(changingConfigurations = false)
        p.onStart(otherAppPlaying = false)
        assertTrue("the next start asks again", p.shouldPlay)
    }

    @Test
    fun `the other app's music going quiet lets it play, but only while the store is in front`() {
        val p = started(otherAppPlaying = true)
        p.otherAppStopped()
        assertTrue(p.shouldPlay)

        val q = started(otherAppPlaying = true)
        q.onStop(changingConfigurations = false)
        q.otherAppStopped()
        assertFalse(q.shouldPlay)
    }

    @Test
    fun `a configuration change keeps it playing, and the music then playing is its own`() {
        val p = started()
        p.onStop(changingConfigurations = true)
        assertTrue("no stop for a recreation", p.shouldPlay)

        p.onStart(otherAppPlaying = true) // the new activity hears the store's own music
        assertTrue(p.shouldPlay)
        assertFalse(p.yielded)

        p.onStop(changingConfigurations = false)
        p.onStart(otherAppPlaying = true)
        assertFalse("a real start after it asks again", p.shouldPlay)
    }

    @Test
    fun `two nested trailers resume it only after both end`() {
        val p = started()
        p.trailerStarted()
        p.trailerStarted()
        assertFalse(p.shouldPlay)
        p.trailerEnded()
        assertFalse("one trailer still plays", p.shouldPlay)
        p.trailerEnded()
        assertTrue(p.shouldPlay)

        p.trailerEnded()
        assertEquals("an extra end doesn't count ahead", 0, p.trailers)
        p.trailerStarted()
        assertFalse(p.shouldPlay)
    }

    @Test
    fun `the player giving way yields until the next start`() {
        val p = started()
        p.onPlayerGaveWay()
        assertFalse(p.shouldPlay)
        p.onStart(otherAppPlaying = false)
        assertTrue(p.shouldPlay)
    }

    @Test
    fun `a trailer taking the sound from the music isn't another app`() {
        val p = started()
        p.trailerStarted()
        p.onPlayerGaveWay()
        p.trailerEnded()
        assertTrue(p.shouldPlay)
    }

    @Test
    fun `giving way after the store left doesn't carry over`() {
        val p = started()
        p.onStop(changingConfigurations = false)
        p.onPlayerGaveWay()
        assertFalse(p.yielded)
    }

    @Test
    fun `screen off silences it while started, screen on brings it back`() {
        val p = started()
        p.screenOn = false
        assertFalse(p.shouldPlay)
        p.screenOn = true
        assertTrue(p.shouldPlay)
    }
}
