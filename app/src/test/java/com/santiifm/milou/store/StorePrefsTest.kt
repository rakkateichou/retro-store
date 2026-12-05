package com.santiifm.milou.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StorePrefsTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `music is on at 7 of 10 unless changed`() {
        val prefs = StorePrefs(context)
        assertTrue(prefs.musicOn.value)
        assertEquals(7, prefs.musicVolume.value)
    }

    @Test
    fun `changes take effect at once and are kept`() {
        val prefs = StorePrefs(context)
        prefs.setMusicOn(false)
        prefs.setMusicVolume(4)
        assertFalse(prefs.musicOn.value)
        assertEquals(4, prefs.musicVolume.value)

        val next = StorePrefs(context)
        assertFalse("read back by the next start", next.musicOn.value)
        assertEquals(4, next.musicVolume.value)
    }

    @Test
    fun `the volume stays within 0 to 10`() {
        val prefs = StorePrefs(context)
        prefs.setMusicVolume(14)
        assertEquals(10, prefs.musicVolume.value)
        prefs.setMusicVolume(-3)
        assertEquals(0, prefs.musicVolume.value)
        assertEquals(0, StorePrefs(context).musicVolume.value)
    }

    @Test
    fun `every instance follows another's changes`() {
        val music = StorePrefs(context) // the music makes its own, without Hilt
        val settings = StorePrefs(context)
        settings.setMusicOn(false)
        settings.setMusicVolume(2)
        assertFalse(music.musicOn.value)
        assertEquals(2, music.musicVolume.value)
        settings.setMusicOn(true)
        assertTrue(music.musicOn.value)
    }
}
