package com.santiifm.milou.store.audio

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import com.santiifm.milou.store.StorePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.Duration

/** The music against a real activity lifecycle, the screen broadcasts and the settings file, with a fake player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoreMusicHostTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val players = mutableListOf<StoreMusicTest.FakePlayer>()
    private val player get() = players.last()
    private lateinit var controller: ActivityController<ComponentActivity>
    private lateinit var host: StoreMusicHost

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun attach(activity: ComponentActivity) =
        StoreMusicHost.attach(activity, SystemClock::uptimeMillis) { _, gaveWay ->
            StoreMusicTest.FakePlayer(gaveWay).also { players += it }
        }

    /** As the store activity does: attach in onCreate. */
    private fun open() {
        controller.create()
        host = attach(controller.get())
        controller.start().resume()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(ComponentActivity::class.java)
    }

    @Test
    fun `the volume buttons set the media volume while the store is in front`() {
        open()
        assertEquals(AudioManager.STREAM_MUSIC, controller.get().volumeControlStream)
    }

    @Test
    fun `it fades in when the store opens and stops when the store leaves`() {
        open()
        assertTrue(player.playing)
        idleFor(StoreMusic.FADE_IN_MS)
        assertEquals(FadeCurve.userGain(StorePrefs.MUSIC_VOLUME_DEFAULT), player.volume, 1e-6f)

        controller.pause().stop()
        assertTrue("fading out", player.playing)
        idleFor(StoreMusic.LEAVE_FADE_MS)
        assertFalse(player.playing)
        assertEquals(0f, player.volume, 0f)

        controller.restart().resume()
        assertTrue(player.playing)
    }

    @Test
    fun `silent when another app is already playing, until the store next opens`() {
        shadowOf(app.getSystemService(AudioManager::class.java)).setIsMusicActive(true)
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        assertTrue(players.isEmpty())

        controller.pause().stop()
        shadowOf(app.getSystemService(AudioManager::class.java)).setIsMusicActive(false)
        controller.restart().resume()
        assertTrue(player.playing)
    }

    @Test
    fun `music that goes quiet right after the start was the launcher's, and the store's music plays`() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setIsMusicActive(true) // Cocoon's menu music, paused a moment ago but still reported
        open()
        idleFor(StoreMusicHost.RECHECK_MS * 2)
        assertTrue(players.isEmpty())

        audio.setIsMusicActive(false)
        idleFor(StoreMusicHost.RECHECK_MS)
        assertTrue(player.playing)
        idleFor(StoreMusic.FADE_IN_MS)
        assertEquals(FadeCurve.userGain(StorePrefs.MUSIC_VOLUME_DEFAULT), player.volume, 1e-6f)
    }

    @Test
    fun `music that keeps playing past the start's grace keeps the store silent until it next opens`() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setIsMusicActive(true)
        open()
        idleFor(StoreMusicHost.START_GRACE_MS + StoreMusicHost.RECHECK_MS)
        audio.setIsMusicActive(false)
        idleFor(StoreMusicHost.START_GRACE_MS)
        assertTrue(players.isEmpty())
    }

    @Test
    fun `back to the store before its fade-out ends, the music still playing is its own`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        controller.pause().stop()
        idleFor(StoreMusic.LEAVE_FADE_MS / 2)
        shadowOf(app.getSystemService(AudioManager::class.java)).setIsMusicActive(true) // ours, still fading
        controller.restart().resume()
        idleFor(StoreMusic.FADE_IN_MS)
        assertTrue(player.playing)
        assertEquals(FadeCurve.userGain(StorePrefs.MUSIC_VOLUME_DEFAULT), player.volume, 1e-6f)
    }

    @Test
    fun `a recreation keeps the same music playing without a fade`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        val before = host.music

        val config = Configuration(controller.get().resources.configuration)
        config.orientation =
            if (config.orientation == Configuration.ORIENTATION_PORTRAIT) Configuration.ORIENTATION_LANDSCAPE
            else Configuration.ORIENTATION_PORTRAIT
        val old = controller.get()
        controller.configurationChange(config) // a new activity, as the store's would be
        assertNotSame(old, controller.get())
        shadowOf(app.getSystemService(AudioManager::class.java)).setIsMusicActive(true) // the store's own music
        host = attach(controller.get())
        idleFor(1_000)

        assertSame("kept in the ViewModel", before, host.music)
        assertEquals(1, players.size)
        assertEquals(1, player.starts)
        assertTrue(player.playing)
        assertEquals(FadeCurve.userGain(StorePrefs.MUSIC_VOLUME_DEFAULT), player.volume, 1e-6f)
    }

    @Test
    fun `leaving for good fades the music out, then lets the player go`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        controller.get().finish()
        controller.pause().stop().destroy()
        assertFalse("not cut at once", player.released)
        assertTrue(player.volume > 0f)
        idleFor(StoreMusic.LEAVE_FADE_MS)
        assertEquals(0f, player.volume, 0f)
        assertTrue(player.released)
    }

    @Test
    fun `screen off silences it at once, screen on brings it back`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playing)

        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player.playing)
    }

    @Test
    fun `when the screen comes on with the lock screen, it waits for the unlock`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("not over the lock screen", player.playing)

        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player.playing)
    }

    @Test
    fun `no screen broadcasts are heard while the store is away`() {
        open()
        controller.pause().stop()
        idleFor(StoreMusic.LEAVE_FADE_MS)
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playing)
    }

    @Test
    fun `opened with the screen off, it waits for the screen`() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        open()
        assertTrue(players.isEmpty())
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player.playing)
    }

    @Test
    fun `the settings switch turns it off and on while the store is open`() {
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        val settings = StorePrefs(app)
        settings.setMusicOn(false)
        idleFor(StoreMusic.LEAVE_FADE_MS)
        assertTrue(player.released)

        settings.setMusicOn(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, players.size)
        assertTrue(player.playing)
    }

    @Test
    fun `switched off in the settings, the store opens silent`() {
        StorePrefs(app).setMusicOn(false)
        open()
        idleFor(StoreMusic.FADE_IN_MS)
        assertTrue(players.isEmpty())
    }
}
