package com.santiifm.milou.store.ui.bottom

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.santiifm.milou.store.input.HandUp
import com.santiifm.milou.store.input.RightStick
import com.santiifm.milou.store.input.SendPath
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.KitObject3d
import com.santiifm.milou.store.stage3d.ObjectKind
import com.santiifm.milou.store.stage3d.turntable.TurntableDriver
import kotlinx.coroutines.delay
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer.Companion.RES
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TurnState
import com.santiifm.milou.store.ui.theme.LocalReducedMotion

/**
 * What draws the details panel's turntable: the 3D one on the device ([com.santiifm.milou.store.StoreBottom] gives
 * [com.santiifm.milou.store.stage3d.turntable.Turntable3d]'s); none in tests and previews, which show the box art.
 */
val LocalTurntable = staticCompositionLocalOf<TurntableRenderer.Factory?> { null }

/** Where the turntable's place is on the bottom screen (the panel's padding): its zoom lands where the mockup's does. */
const val TURNTABLE_X = 16f
const val TURNTABLE_Y = 16f

/** Where the inspected medium's view stands: the inspection's zoom ([TurntableZoom.of]). */
private val INSPECTED = TurntableZoom.of(TurnState(inspect = true), TURNTABLE_X, TURNTABLE_Y)

/**
 * Milou r: the game's medium inspected on the bottom screen. The bottom screen shows the game's media where the
 * turntable stood ([MediaColumn]); a game pulled down on the top screen, or Select, sends its medium down here: it
 * flies in from above along its line from the top screen (the top screen's drops off its bottom edge along it
 * first, [SendFlight], [SendPath]), large, for a finger or the
 * right stick to turn every way ([TurntableDriver]); a tap, B or Select sends it back up. No platter and no case here:
 * the case stays open on the top screen. The panel dims behind it ([TurntableZoom]).
 *
 * Out of sight it draws nothing new: the cursor's moves don't build objects here. Without a renderer
 * ([LocalTurntable]: tests and previews, or 3D that didn't start) there is nothing to inspect.
 */
@Composable
fun TurntableHost(game: TurntableGame, item: StoreItem, turn: TurnState, dispatch: (StoreInput) -> Unit) {
    val factory = LocalTurntable.current
    val context = LocalContext.current
    val host = remember(factory, context) { factory?.let { HostedTurntable.start(it, context) } } ?: return
    val reduced = LocalReducedMotion.current || remember(context) { systemReducedMotion(context) }
    val driver = host.driver
    val inspecting = turn.inspect
    // The game that came down: it goes back up as it was, wherever the cursor has gone.
    val sent = remember(host) { arrayOfNulls<TurntableGame>(1) }
    SideEffect {
        if (inspecting) {
            sent[0] = game
            driver.update(game, turn, reduced)
        }
    }
    // 0: above the bottom screen, out of sight; 1: in its place. It flies along the line from where the medium was on
    // the top screen ([SendPath]): this much across per dp down.
    val fly = remember(host) { Animatable(if (inspecting) 1f else 0f) }
    val slope = remember(host) { mutableFloatStateOf(0f) }
    val metrics = LocalContext.current.resources.displayMetrics
    SideEffect { SendPath.bottom(HandUp.mmPerDp(metrics.xdpi, metrics.density)) }
    LaunchedEffect(host, inspecting) {
        if (inspecting) {
            if (reduced) fly.snapTo(1f)
            else {
                if (fly.value == 0f) {
                    delay(SendFlight.arriveMs(game.format.kind == ObjectKind.CART))
                    // The top screen's medium has set off along its line by now.
                    slope.floatValue = SendPath.slope
                }
                fly.animateTo(1f, tween(SendFlight.IN_MS, easing = SendFlight.IN))
            }
        } else {
            if (reduced) fly.snapTo(0f) else fly.animateTo(0f, tween(SendFlight.OUT_MS, easing = SendFlight.OUT))
            // Back in its case, unturned, for the next time (out of sight).
            sent[0]?.let { driver.update(it, TurnState(), reduced) }
        }
    }
    LaunchedEffect(host) { host.renderer.platter(false) }
    // Milou r: the view as wide as the screen, so a medium turned every way isn't cut off at its sides.
    val margin = INSPECTED.margin(LocalConfiguration.current.screenWidthDp.toFloat(), TURNTABLE_X)
    LaunchedEffect(host, margin) { host.renderer.margin(margin) }
    // One view per renderer: AndroidView makes its view once.
    key(host) { TurntableView(host, fly, { slope.floatValue }, inspecting, margin, dispatch) }
}

/**
 * Milou r: the medium's flight down from the top screen and back up (ms). It arrives once the top screen's has
 * dropped out of sight (a case opens first, [KitObject3d.CASE_AWAY_DELAY_MS]); it waits above the screen by [ABOVE_DP].
 */
object SendFlight {
    fun arriveMs(cart: Boolean): Long =
        (if (cart) KitObject3d.CART_AWAY_DELAY_MS else KitObject3d.CASE_AWAY_DELAY_MS) + KitObject3d.AWAY_MS * 55 / 100

    const val IN_MS = 420
    const val OUT_MS = 280
    val IN = CubicBezierEasing(0.15f, 0.6f, 0.3f, 1f)
    val OUT = CubicBezierEasing(0.5f, 0f, 0.85f, 0.4f)

    /** How far above its place it waits: the zoomed view (445 dp tall, its top 6 dp down) wholly above the screen. */
    const val ABOVE_DP = 560f
}

@Composable
private fun TurntableView(
    host: HostedTurntable,
    fly: Animatable<Float, *>,
    slope: () -> Float,
    inspecting: Boolean,
    margin: Float,
    dispatch: (StoreInput) -> Unit,
) {
    val driver = host.driver
    val send by rememberUpdatedState(dispatch)
    AndroidView(
        factory = { host.renderer.view },
        modifier = Modifier
            // The renderer's view is RES times the turntable's size (and [margin] wider at each side), scaled down to
            // it (and up by the zoom), and above the screen until the medium comes down along its line ([slope]).
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredSize(((TurntableZoom.W + 2 * margin) * RES).dp, (TurntableZoom.H * RES).dp)
            .graphicsLayer {
                val z = INSPECTED
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = z.scale / RES
                scaleY = z.scale / RES
                val above = (1f - fly.value) * SendFlight.ABOVE_DP
                translationX = (z.dx - margin * z.scale - above * slope()).dp.toPx()
                translationY = (z.dy - above).dp.toPx()
            }
            .onPlaced { host.coordinates = it }
            .pointerInput(driver, inspecting) {
                if (!inspecting) return@pointerInput
                // Positions on the screen, in dp: the turntable may zoom while the finger is on it.
                fun onScreen(p: Offset): Offset = (host.coordinates?.localToRoot(p) ?: p) / density
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var done = false
                    try {
                        val p0 = onScreen(down.position)
                        driver.down(p0.x, p0.y, down.uptimeMillis)
                        while (!done) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                done = true
                                (if (change == null) driver.cancel() else driver.up(change.uptimeMillis))?.let(send)
                                change?.consume()
                            } else {
                                val p = onScreen(change.position)
                                driver.move(p.x, p.y, change.uptimeMillis)?.let(send)
                                if (driver.turning) change.consume()
                            }
                        }
                    } finally {
                        // The gesture was cut short (the panel went away): a turn under way still settles.
                        if (!done) driver.cancel()?.let(send)
                    }
                }
            }
            .testTag("bottom:turntable-3d"),
    )
}

/** The renderer while the host shows it, with its driver; given back when the host leaves (or never commits). */
private class HostedTurntable(val renderer: TurntableRenderer) : RememberObserver {
    val driver = TurntableDriver(renderer)

    /** Where the renderer's view is, for the finger's position on the screen. */
    var coordinates: LayoutCoordinates? = null

    /** The right stick turns the inspected medium while the host shows it. */
    private var unlisten: () -> Unit = {}

    override fun onRemembered() {
        unlisten = RightStick.listen { driver.stick(RightStick.x, RightStick.y) }
    }
    override fun onForgotten() { unlisten(); renderer.release() }
    override fun onAbandoned() = renderer.release()

    companion object {
        fun start(factory: TurntableRenderer.Factory, context: Context): HostedTurntable? = try {
            HostedTurntable(factory.create(context))
        } catch (e: Throwable) {
            Log.w("TurntableHost", "No 3D turntable: the box art instead", e)
            null
        }
    }
}

/** The system's animations are off (Developer options): the 3D turntable doesn't move either. */
private fun systemReducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
