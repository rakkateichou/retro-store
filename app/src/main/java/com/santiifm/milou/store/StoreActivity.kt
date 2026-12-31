package com.santiifm.milou.store

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import com.santiifm.milou.store.steam.SteamLibrary
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.data.library.CoverRepository
import com.santiifm.milou.data.library.LibraryScanner
import com.santiifm.milou.store.audio.StoreMusicHost
import com.santiifm.milou.store.boot.FrontScan
import com.santiifm.milou.store.boot.StartupWork
import com.santiifm.milou.store.input.ControllerMapper
import com.santiifm.milou.store.input.RightStick
import android.view.InputDevice
import com.santiifm.milou.store.input.TouchModeExit
import com.santiifm.milou.store.media.MusicDuck
import com.santiifm.milou.store.screen2.CompanionPrefs
import com.santiifm.milou.store.stage.Stage
import com.santiifm.milou.store.meta.MediaRepository
import com.santiifm.milou.store.meta.LaunchBoxMedia
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.stage3d.stage.FilamentStage
import com.santiifm.milou.store.stage3d.stage.PosterSource
import com.santiifm.milou.store.stage3d.stage.ShotSource
import com.santiifm.milou.store.state.Button
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.ui.theme.CoverSource
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import com.santiifm.milou.store.ui.top.StoreTopScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Retro Store: the store on the top screen. The app's launcher activity, [com.santiifm.milou.MainActivity], is this
 * activity: the launcher component (and Cocoon's entry for it) stays `.MainActivity`.
 *
 * Every controller key is taken here, before the views see it ([ControllerMapper]): the cursor is the store's state,
 * not Compose's focus, so touching either screen never changes what the controller drives.
 */
@AndroidEntryPoint
abstract class StoreActivity : ComponentActivity() {
    private val vm: StoreViewModel by viewModels()
    private val mapper = ControllerMapper()
    /** The 3D stage (the flat one where Filament can't start); [EXTRA_SCREENSHOTS] shows every change at once. */
    private val stage: Stage by lazy {
        FilamentStage(
            openingCovers = vm.openingCovers,
            facts = { item -> vm.state.value.data.metaOf(item.gameKey) },
            screenshots = intent?.getBooleanExtra(EXTRA_SCREENSHOTS, false) == true,
            // A game page's backdrop: its screenshots from the media index.
            shots = ShotSource { item -> (item as? StoreItem.OfGame)?.let { media.get().meta(it.game.key)?.shots }.orEmpty() },
            // The walls' posters: a game's poster or flyer, once its console's media index is in.
            posters = PosterSource { item ->
                (item as? StoreItem.OfGame)?.game?.key?.let { key -> media.get().run { ensure(key.consoleId); meta(key)?.poster } }
            },
        )
    }

    @Inject
    lateinit var media: dagger.Lazy<MediaRepository>

    @Inject
    lateinit var shelfMedia: dagger.Lazy<LaunchBoxMedia>

    @Inject
    lateinit var covers: CoverRepository

    @Inject
    lateinit var screenPrefs: CompanionPrefs

    /** The app's start-up work: the store can be the process's first screen (adb, or brought back after it died). */
    @Inject
    lateinit var startupWork: StartupWork

    @Inject
    lateinit var scanner: LibraryScanner

    @Inject lateinit var classicPc: AbandonwareCatalog
    @Inject lateinit var steam: SteamLibrary

    /** The library is looked at again whenever the store comes back to the front. */
    private val front by lazy { FrontScan(startupWork) }

    /** The store's music, while this activity is in front. Trailers take holds on it. */
    internal lateinit var music: StoreMusicHost

    /** A game's video with sound: the music waits for it. */
    internal lateinit var duck: MusicDuck
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        music = StoreMusicHost.attach(this)
        duck = MusicDuck.attach(this, vm.state) { music.trailerSound() }
        StoreBars.attach(this)
        // The gesture Back (no key event) is B too.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = vm.dispatch(StoreInput.Press(Button.B, atMs = android.os.SystemClock.uptimeMillis()))
        })
        val coverSource = object : CoverSource {
            override suspend fun url(consoleId: String, name: String): String? {
                covers.coverUrl(consoleId, name)?.let { return it }
                val platform = PlatformCatalog.forConsole(consoleId) ?: return null
                // Search can reach a game before its platform's media index has imported.
                if (platform.id !in PlatformCatalog.LAUNCHBOX) return null
                if (!media.get().ensure(consoleId)) return null
                return covers.coverUrl(consoleId, name)
            }
            override fun known(consoleId: String, name: String) = covers.knownUrl(consoleId, name)
        }
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            RetroStoreTheme(coverSource) {
                StoreTopScreen(state, stage, vm::dispatch)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) { vm.leave.collect {
                music.leaving()
                finish()
            } }
        }
        StoreBottom.attach(this, screenPrefs.enabled, vm.state, coverSource, { game ->
            shelfMedia.get().pictures(game.game.key, game.coverName)
        }, vm::dispatch)
        SettingsAsks.attach(this, vm.settingsAsks, vm::dispatch) // Start's settings: the folder picker, all files access
        // Not again when Android restores the store.
        if (savedInstanceState == null) lookUp(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lookUp(intent)
    }

    /** Another app, such as a launcher, can open the store with something to find: [EXTRA_SEARCH]. */
    private fun lookUp(intent: Intent?) {
        intent?.getStringExtra(EXTRA_SEARCH)?.takeIf { it.isNotBlank() }?.let { vm.dispatch(StoreInput.LookUp(it)) }
    }

    override fun onStart() {
        super.onStart()
        // The start-up work, once per process; later calls do nothing.
        front.started()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { steam.refresh() }
        lifecycleScope.launch { classicPc.ensure() }
        if (front.resumed()) lifecycleScope.launch { scanner.scanAll() }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean = super.dispatchTouchEvent(ev).also { TouchModeExit.after(ev, this) }

    /** Share the right stick with the active view. Forward the event so the left stick still makes D-pad keys. */
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_JOYSTICK) && ev.action == MotionEvent.ACTION_MOVE) {
            RightStick.set(ev.getAxisValue(MotionEvent.AXIS_Z), ev.getAxisValue(MotionEvent.AXIS_RZ))
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onPause() {
        RightStick.set(0f, 0f)
        super.onPause()
    }

    override fun onUserLeaveHint() {
        music.leaving()
        super.onUserLeaveHint()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val mapped = mapper.onKey(
            action = event.action,
            keyCode = event.keyCode,
            source = event.source,
            repeatCount = event.repeatCount,
            unicodeChar = event.getUnicodeChar(event.metaState),
            acceptsTyping = vm.state.value.acceptsTyping,
        )
        return when (mapped) {
            is ControllerMapper.Mapped.Press -> {
                vm.dispatch(StoreInput.Press(mapped.button, mapped.repeat, event.eventTime))
                true
            }
            is ControllerMapper.Mapped.Type -> {
                vm.dispatch(StoreInput.Typed(mapped.ch))
                true
            }
            ControllerMapper.Mapped.Consumed -> true
            ControllerMapper.Mapped.Pass -> super.dispatchKeyEvent(event)
        }
    }

    override fun onDestroy() {
        if (isFinishing) stage.release()
        super.onDestroy()
    }

    companion object {
        /** A string extra: a game's name. The store opens at Search with it. */
        const val EXTRA_SEARCH = "search"

        /** A boolean extra: screenshot mode, every change of the stage at its final state at once (no motion, no fades). */
        const val EXTRA_SCREENSHOTS = "com.santiifm.milou.store.SCREENSHOTS"
    }
}
