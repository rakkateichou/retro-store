package com.santiifm.milou.store.stage3d.stage

import android.content.Context
import android.provider.Settings
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.santiifm.milou.store.input.HandUp
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.FlatStage
import com.santiifm.milou.store.stage.Stage
import com.santiifm.milou.store.stage.PullGesture
import com.santiifm.milou.store.stage.StageScene
import com.santiifm.milou.store.stage3d.CoverTones
import com.santiifm.milou.store.stage3d.ScreenRenderer
import com.santiifm.milou.store.stage3d.Store3dCore
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.theme.CoverSource
import com.santiifm.milou.store.ui.theme.LocalCoverSource
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The 3D stage (three-d §5): the room in Filament on a SurfaceView under the Compose chrome, from the kit's
 * [Store3dCore], [ScreenRenderer] and objects. Falls back to [FlatStage] when Filament can't start (the JVM tests, a
 * device without the GL it needs). Idle, it draws no frames: the core's one frame clock ([Store3dCore.clock], the
 * bottom screen's turntable's too) draws only while something moves, and nothing while the settings page or a
 * game's media viewer covers it ([StageScene.covered]: the viewer's WebView has the GPU to itself) or the activity is
 * stopped ([StageHold]). A scene equal to the last one ([SceneGate]) changes and draws nothing.
 *
 * [screenshots]: every change shows at its final state at once ([MotionMode.STILL]).
 */
class FilamentStage(
    private val screenshots: Boolean = false,
    private val shots: ShotSource = ShotSource { emptyList() },
    private val posters: PosterSource = PosterSource { null },
    private val facts: (StoreItem) -> GameMeta = { GameMeta.NONE },
    private val openingCovers: OpeningCovers? = null,
) : Stage {
    private val flat = FlatStage()
    private var failed by mutableStateOf(false)
    private var running by mutableStateOf(false)
    private var reducedFlag by mutableStateOf(false)


    override val drawsPage: Boolean get() = running && !failed

    /** Who hears of a game pulled down ([Stage.pulls]). */
    private var onPull: (TapTarget) -> Unit = {}

    override fun pulls(onPull: (TapTarget) -> Unit) {
        this.onPull = onPull
    }

    override fun setReducedMotion(on: Boolean) {
        reducedFlag = on
        flat.setReducedMotion(on)
    }

    override fun release() = flat.release()

    @Composable
    override fun Content(scene: StageScene, onTap: (TapTarget) -> Unit, modifier: Modifier) {
        if (failed) {
            flat.Content(scene, onTap, modifier)
            return
        }
        val context = LocalContext.current
        val covers = LocalCoverSource.current
        val host = remember { Host.start(context, covers, shots, posters, facts, openingCovers) }
        if (host == null) {
            flat.Content(scene, onTap, modifier)
            LaunchedEffect(Unit) { failed = true }
            return
        }
        val tap by rememberUpdatedState(onTap)
        val reduced = reducedFlag || LocalReducedMotion.current || remember { systemReduced(context) }
        val mode = MotionMode.of(reduced, screenshots)
        Box(modifier) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).also { sv ->
                        if (host.attach(sv, { t -> tap(t) }) { t -> onPull(t) }) running = true else failed = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().drawBehind { vignette() })
        }
        SideEffect { host.show(scene, mode) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(host, lifecycle) {
            val started = LifecycleEventObserver { _, _ -> host.started(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
            lifecycle.addObserver(started)
            onDispose { lifecycle.removeObserver(started) }
        }
        DisposableEffect(host) {
            onDispose {
                running = false
                host.destroy()
            }
        }
    }

    /** dir-d.css `.d-vig`: radial-gradient(125% 105% at 50% 36%, transparent 60%, rgba(0, 0, 0, .5) 100%). */
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.vignette() {
        val rx = size.width * 1.25f
        val ry = size.height * 1.05f
        val c = Offset(size.width / 2, size.height * 0.36f)
        withTransform({ scale(1f, ry / rx, c) }) {
            drawRect(
                Brush.radialGradient(0.6f to Color.Transparent, 1f to Color(0x80000000), center = c, radius = rx),
                topLeft = Offset(c.x - rx, c.y - rx),
                size = androidx.compose.ui.geometry.Size(2 * rx, 2 * rx),
            )
        }
    }

    /** The 3D stage's engine side, from the first composition to the last. */
    private class Host(
        private val context: Context,
        private val core: Store3dCore,
        private val covers: CoverSource,
        private val shots: ShotSource,
        private val posters: PosterSource,
        private val facts: (StoreItem) -> GameMeta,
        private val openingCovers: OpeningCovers?,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var screen: ScreenRenderer? = null
        private var room: Room3d? = null
        private var page: PageStage3d? = null
        private var last: Pair<StageScene, MotionMode>? = null
        private val gate = SceneGate()
        private val hold = StageHold()
        private var released = false

        fun attach(sv: SurfaceView, onTap: (TapTarget) -> Unit, onPull: (TapTarget) -> Unit): Boolean = try {
            // The core's clock: one Choreographer callback draws both screens' frames (the turntable's is on it too).
            val s = ScreenRenderer(core, core.clock, sv)
            screen = s
            val loader = PrintLoader(context, core, covers, CoverTones.of(context), scope, facts, openingCovers)
            val density = context.resources.displayMetrics.density
            val r = Room3d(s, loader, scope, density.coerceAtMost(3f), context.resources, posters)
            room = r
            val dm = context.resources.displayMetrics
            page = PageStage3d(s, r, loader, shots, scope, density.coerceAtMost(3f), HandUp.mmPerDp(dm.xdpi, dm.density))
            val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                /** This touch has pulled a game down already. */
                private var pulled = false

                override fun onDown(e: MotionEvent): Boolean {
                    pulled = false
                    return true
                }

                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    val t = r.pick(e.x / density, e.y / density) ?: return false
                    onTap(t)
                    return true
                }

                // Milou r: a game pulled down sends its medium to the bottom screen (the game where the finger went down).
                override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                    val s = e1 ?: return false
                    if (!pulled && PullGesture.pulls((e2.x - s.x) / density, (e2.y - s.y) / density)) pull(s)
                    return true
                }

                override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                    val s = e1 ?: return false
                    if (!pulled && PullGesture.flings((e2.x - s.x) / density, (e2.y - s.y) / density, velocityX / density, velocityY / density)) pull(s)
                    return true
                }

                private fun pull(down: MotionEvent) {
                    pulled = true
                    r.pick(down.x / density, down.y / density)?.let(onPull)
                }
            })
            sv.setOnTouchListener { v, e -> taps.onTouchEvent(e).also { if (e.action == MotionEvent.ACTION_UP) v.performClick() } }
            hold.attach(s::hold)
            gate.reset()
            last?.let { (sc, m) -> show(sc, m) }
            true
        } catch (t: Throwable) {
            Log.w(TAG, "The 3D stage can't start: the flat one stands in", t)
            destroy()
            false
        }

        fun show(scene: StageScene, mode: MotionMode) {
            last = scene to mode
            val r = room ?: return
            if (!gate.admits(scene, mode)) return
            val now = System.nanoTime()
            r.mode = mode
            page?.mode = mode
            r.show(scene, now)
            page?.update(scene.page, scene.pageDepth, scene.pageTrail, now)
            hold.covered = scene.covered
        }

        /** The activity is started ([on]) or stopped: stopped, the screen is held ([StageHold]). */
        fun started(on: Boolean) {
            hold.started = on
        }

        fun destroy() {
            if (released) return
            released = true
            scope.cancel()
            page?.destroy()
            room?.destroy()
            // Off the shared clock (the turntable stays on it); the clock stops with the core.
            screen?.destroy()
            page = null; room = null; screen = null
            Store3dCore.release()
        }

        companion object {
            /** A host on the shared engine; null when Filament can't load (the JVM tests). */
            fun start(context: Context, covers: CoverSource, shots: ShotSource, posters: PosterSource, facts: (StoreItem) -> GameMeta, openingCovers: OpeningCovers?): Host? = try {
                Host(context, Store3dCore.acquire(), covers, shots, posters, facts, openingCovers)
            } catch (t: Throwable) {
                Log.w(TAG, "No Filament: the flat stage stands in", t)
                null
            }
        }
    }

    companion object {
        private const val TAG = "Store3d"

        /** The system's reduced motion: animations off in the developer options or the accessibility settings. */
        fun systemReduced(context: Context): Boolean =
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
