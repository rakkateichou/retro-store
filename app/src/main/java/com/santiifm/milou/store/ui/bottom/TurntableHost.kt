package com.santiifm.milou.store.ui.bottom

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.viewinterop.AndroidView
import com.santiifm.milou.store.input.RightStick
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.turntable.RestingPlatter
import com.santiifm.milou.store.stage3d.turntable.TurntableDriver
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer.Companion.RES
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.TurnState
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.theme.LocalReducedMotion

/**
 * What draws the details panel's turntable: the 3D one on the device ([com.santiifm.milou.store.StoreBottom] gives
 * [com.santiifm.milou.store.stage3d.turntable.Turntable3d]'s); none in tests and previews, which show the box art.
 */
val LocalTurntable = staticCompositionLocalOf<TurntableRenderer.Factory?> { null }

/** Where the turntable's place is on the bottom screen (the panel's padding): its zoom lands where the mockup's does. */
const val TURNTABLE_X = 16f
const val TURNTABLE_Y = 16f

/** dir-d.css `.d-mo .d-tt`'s transition. */
private val ZOOM_EASE = CubicBezierEasing(0.2f, 0.8f, 0.25f, 1f)

/**
 * The details panel's turntable (dir-d.css `.d-tt`, in its 212 x 234 dp place): [game] standing on the platter,
 * turned [turn]. A drag turns it and a tap inspects the game, its medium out and large for the finger to turn every
 * way ([TurntableDriver]); Select turns it too (the store's state). Resting on a side or the back, or inspected, it
 * comes to the middle of the screen, larger ([TurntableZoom]); the panel dims behind it. Nothing tells how to turn it: no button hint, no turn indicator (the owner's change 2).
 *
 * Without a renderer ([LocalTurntable]: tests and previews, or 3D that didn't start) the box art stands in its place.
 */
@Composable
fun TurntableHost(game: TurntableGame, item: StoreItem, turn: TurnState, dispatch: (StoreInput) -> Unit) {
    val factory = LocalTurntable.current
    val context = LocalContext.current
    val host = remember(factory, context) { factory?.let { HostedTurntable.start(it, context) } }
    if (host == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            CoverArt(item, Modifier.size(170.dp, 220.dp), corner = 4.dp)
        }
        return
    }
    val reduced = LocalReducedMotion.current || remember(context) { systemReducedMotion(context) }
    val driver = host.driver
    SideEffect { driver.update(game, turn, reduced) }

    val zoom = TurntableZoom.of(turn, TURNTABLE_X, TURNTABLE_Y)
    val spec: AnimationSpec<Float> = if (reduced) snap() else tween(TurntableZoom.MS, easing = ZOOM_EASE)
    val scale = animateFloatAsState(zoom.scale, spec, label = "turntable scale")
    val tx = animateFloatAsState(zoom.tx, spec, label = "turntable x")
    val ty = animateFloatAsState(zoom.ty, spec, label = "turntable y")
    // The platter stays where it is while the game comes forward: the 3D one would go with the view, so it hides,
    // and the resting one shows in its place, dimming with the panel.
    LaunchedEffect(host) {
        snapshotFlow { scale.value > 1f + ZOOMED }.distinctUntilChanged().collect { host.renderer.platter(!it) }
    }
    PlatterInPlace { ((scale.value - 1f) / (TurntableZoom.SIDE - 1f)).coerceIn(0f, 1f) }
    // One view per renderer: AndroidView makes its view once.
    key(host) { TurntableView(host, scale, tx, ty, dispatch) }
}

/** How far over 1 the view's scale is before the 3D platter hides and [PlatterInPlace] shows. */
private const val ZOOMED = 0.001f

/** The resting platter's faces (dir-d.css `.d-tt-plat`, as the 3D one's lit plastic shows at rest). */
private val PLATTER_TOP = Color(0xFF26221F)
private val PLATTER_EDGE = Color(0xFF141210)

/**
 * The platter in its place while the turntable is zoomed ([zoom]: 0 at rest, 1 zoomed in), where the 3D one stood
 * ([RestingPlatter]), dimming as the details do ([TurntableZoom.DIM]). Nothing at rest: the 3D one is there.
 */
@Composable
private fun PlatterInPlace(zoom: () -> Float) {
    val top = remember { platterPath(RestingPlatter.top()) }
    val bottom = remember { platterPath(RestingPlatter.bottom()) }
    Canvas(
        Modifier.size(TurntableZoom.W.dp, TurntableZoom.H.dp).graphicsLayer {
            val z = zoom()
            alpha = if (z <= 0f) 0f else 1f - (1f - TurntableZoom.DIM) * z
        }
    ) {
        scale(density, density, pivot = Offset.Zero) {
            drawPath(bottom, PLATTER_EDGE)
            drawPath(top, PLATTER_TOP)
        }
    }
}

private fun platterPath(points: FloatArray): Path = Path().apply {
    moveTo(points[0], points[1])
    for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
    close()
}

@Composable
private fun TurntableView(host: HostedTurntable, scale: State<Float>, tx: State<Float>, ty: State<Float>, dispatch: (StoreInput) -> Unit) {
    val driver = host.driver
    val send by rememberUpdatedState(dispatch)
    AndroidView(
        factory = { host.renderer.view },
        modifier = Modifier
            // The renderer's view is RES times the turntable's size, scaled down to it (and up by the zoom).
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredSize((TurntableZoom.W * RES).dp, (TurntableZoom.H * RES).dp)
            .graphicsLayer {
                val z = TurntableZoom(scale.value, tx.value, ty.value)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = z.scale / RES
                scaleY = z.scale / RES
                translationX = z.dx.dp.toPx()
                translationY = z.dy.dp.toPx()
            }
            .onPlaced { host.coordinates = it }
            .pointerInput(driver) {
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
