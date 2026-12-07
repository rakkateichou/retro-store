package com.santiifm.milou.store.audio

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.santiifm.milou.store.StorePrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.plus

/**
 * Retro Store: plays the store's music while its activity is in front, and never otherwise (the download service
 * never touches it). Glue between the activity's lifecycle, the screen and [StoreMusic]:
 *
 * - Start: the music fades in, unless another app is playing already (it stays silent until the next start). Music
 *   that goes quiet within [START_GRACE_MS] of the start doesn't count: Cocoon pauses its menu music just before the
 *   store starts, and Android goes on reporting it as playing for a moment.
 * - Stop (Home, Cocoon, another app, sleep): it stops and gives the focus back at once. A recreation
 *   (moving between the screens, a configuration change) doesn't stop it: the music lives in a ViewModel.
 * - Screen off while still started: silent at once, back when the screen comes on (once unlocked, if the lock
 *   screen shows).
 * - The volume buttons set the media volume while the store is in front, even when the music is silent.
 *
 * One call in the store activity's onCreate: `StoreMusicHost.attach(this)`.
 */
class StoreMusicHost internal constructor(
    private val activity: ComponentActivity,
    internal val music: StoreMusic,
    private val otherAppPlaying: () -> Boolean,
    private val screenInteractive: () -> Boolean,
    private val keyguardLocked: () -> Boolean,
) : DefaultLifecycleObserver {

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> music.onScreen(false)
                // Not over the lock screen: then it waits for the unlock.
                Intent.ACTION_SCREEN_ON -> if (!keyguardLocked()) music.onScreen(true)
                Intent.ACTION_USER_PRESENT -> music.onScreen(true)
            }
        }
    }
    private var receiving = false
    private val handler = Handler(Looper.getMainLooper())
    private var graceEnds = 0L
    private var leftBeforeStop = false

    /** While the start's grace lasts: is the other app still playing? Once it isn't, the store's music plays. */
    private val recheck = object : Runnable {
        override fun run() {
            if (!music.yielded) return
            if (!otherAppPlaying()) { music.onOtherAppStopped(); return }
            if (SystemClock.uptimeMillis() + RECHECK_MS <= graceEnds) handler.postDelayed(this, RECHECK_MS)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(activity, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiving = true
        startMusic()
    }

    private fun startMusic() {
        leftBeforeStop = false
        music.onStart(otherAppPlaying = !music.playerActive && otherAppPlaying(), screenOn = screenInteractive())
        handler.removeCallbacks(recheck)
        if (music.yielded) {
            graceEnds = SystemClock.uptimeMillis() + START_GRACE_MS
            handler.postDelayed(recheck, RECHECK_MS)
        }
    }

    /** Home and Back can leave the activity visible until Android's window transition finishes. */
    fun leaving() {
        leftBeforeStop = true
        handler.removeCallbacks(recheck)
        music.onStop(changingConfigurations = false)
    }

    override fun onResume(owner: LifecycleOwner) {
        if (leftBeforeStop && !activity.isFinishing) startMusic()
    }

    override fun onStop(owner: LifecycleOwner) {
        if (receiving) activity.unregisterReceiver(screenReceiver)
        receiving = false
        handler.removeCallbacks(recheck)
        music.onStop(activity.isChangingConfigurations)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        activity.lifecycle.removeObserver(this)
    }

    /** See [StoreMusic.trailerSound]. */
    fun trailerSound(): TrailerHold = music.trailerSound()

    companion object {
        /** How long after a start music that stops still counts as the launcher's, not another app's. */
        const val START_GRACE_MS = 3_000L
        const val RECHECK_MS = 250L

        /** Plays the store's music for [activity]'s lifetime. Call in onCreate. */
        fun attach(activity: ComponentActivity): StoreMusicHost =
            attach(activity, SystemClock::uptimeMillis) { context, gaveWay -> ExoMusicPlayer(context, gaveWay) }

        internal fun attach(
            activity: ComponentActivity,
            now: () -> Long,
            newPlayer: (Context, gaveWay: () -> Unit) -> MusicPlayer,
        ): StoreMusicHost {
            activity.volumeControlStream = AudioManager.STREAM_MUSIC
            val app = activity.applicationContext
            val keeper = ViewModelProvider(activity, viewModelFactory {
                initializer {
                    MusicKeeper { scope ->
                        val prefs = StorePrefs(app)
                        StoreMusic(prefs.musicOn, prefs.musicVolume, scope, now) { gaveWay -> newPlayer(app, gaveWay) }
                    }
                }
            })[MusicKeeper::class.java]
            val audio = app.getSystemService(AudioManager::class.java)
            val power = app.getSystemService(PowerManager::class.java)
            val keyguard = app.getSystemService(KeyguardManager::class.java)
            return StoreMusicHost(
                activity,
                keeper.music,
                otherAppPlaying = { audio.isMusicActive },
                screenInteractive = { power.isInteractive },
                keyguardLocked = { keyguard.isKeyguardLocked },
            ).also { activity.lifecycle.addObserver(it) }
        }
    }
}

/** Keeps the music across the store activity's recreations; it goes when the activity finishes. */
internal class MusicKeeper(make: (CoroutineScope) -> StoreMusic) : ViewModel() {
    private val scope = MainScope() + Dispatchers.Main.immediate

    val music: StoreMusic = make(scope)

    override fun onCleared() {
        music.release()
        scope.cancel()
    }
}
