package com.santiifm.milou.store.ui.bottom

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.santiifm.milou.store.input.HandUp
import androidx.compose.ui.unit.dp
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.ObjectKind
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import com.santiifm.milou.store.ui.theme.Retro
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.santiifm.milou.store.ui.theme.CoverSource
import com.santiifm.milou.store.ui.theme.LocalCoverSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Where a waterfall's items go: two columns (or [cols]), each item under the shorter column's last, as tall as its
 * width times its [aspects] (height over width). In units of a column's width; [gap] between items. Pure.
 */
data class FallLayout(val places: List<Place>, val height: Float) {
    /** An item's column, and its top and height. */
    data class Place(val col: Int, val top: Float, val h: Float)

    companion object {
        fun of(aspects: List<Float>, cols: Int = 2, gap: Float = 0.08f): FallLayout {
            val bottoms = FloatArray(cols)
            val places = aspects.map { a ->
                val col = bottoms.indices.minBy { bottoms[it] }
                Place(col, bottoms[col], a).also { bottoms[col] += a + gap }
            }
            return FallLayout(places, bottoms.maxOrNull() ?: 0f)
        }
    }

    /**
     * The tiles (copy, index) on a view [view] px tall, or within [margin] px of it, with the fall [shift] px along and
     * columns [col] px wide. Loop occurrences keep their identity in either drag direction. Composing only these: on a game page's
     * opening, composing all of both copies (two texts and an image each) was a 40 ms frame on the Thor.
     */
    fun visible(shift: Float, col: Float, view: Float, loops: Boolean, margin: Float): Set<Pair<Int, Int>> {
        val total = height * col
        if (total <= 0f) return emptySet()
        val copies = if (loops) floor((shift - margin) / total).toInt()..floor((shift + view + margin) / total).toInt() else 0..0
        val out = LinkedHashSet<Pair<Int, Int>>()
        for (copy in copies) places.forEachIndexed { i, p ->
            val top = p.top * col - shift + copy * total
            if (top + p.h * col > -margin && top < view + margin) out += copy to i
        }
        return out
    }
}

/**
 * Games like the one whose page is open, falling slowly down the bottom screen's left half as boxes and cartridges
 * in their own shapes, round and round; a finger drags them, a tap opens one: it flies off the top of the screen along
 * the line to where its game will stand on the top screen, and on into it ([HandUp]) as its page opens. Still with
 * reduced motion.
 */
@Composable
internal fun SimilarFall(items: List<StoreItem>, formats: List<KitFormat>, modifier: Modifier, onTap: (StoreItem) -> Unit) {
    val still = LocalReducedMotion.current
    val layout = remember(formats) { FallLayout.of(formats.map { it.h / it.w }) }
    val ids = items.map { it.id }
    var offset by remember(ids) { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    // The tile tapped (its copy and index) and how far it has lifted: it rises toward the finger while the rest dim,
    // then its page opens.
    var picked by remember(items) { mutableStateOf<Pair<Int, Int>?>(null) }
    val pick = remember(items) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // Where the waterfall is on the screen, and the screen's size and pixels per inch: where a tile leaves for the top.
    var origin by remember { mutableStateOf(Offset.Zero) }
    // The picked tile's place on the screen (px: left, top, width, height): its copy flies from there, along its line
    // to the top screen's game ([HandUp.aim]: across per up).
    var pickedAt by remember(items) { mutableStateOf<FloatArray?>(null) }
    var slope by remember(items) { mutableFloatStateOf(0f) }
    var rootAt by remember { mutableStateOf(Offset.Zero) }
    val screenView = LocalView.current
    val xdpi = LocalContext.current.resources.displayMetrics.xdpi
    // Milou r: it shows once its first games' box art is in (or after [READY_MS]), fading in: no plain boxes taking
    // their art one by one as a page opens.
    val context = LocalContext.current
    val covers = LocalCoverSource.current
    val appear = remember(ids) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(ids, still) {
        if (still) { appear.snapTo(1f); return@LaunchedEffect }
        withTimeoutOrNull(READY_MS) {
            coroutineScope { items.take(FIRST_COVERS).map { async { warm(context, covers, it) } }.awaitAll() }
        }
        appear.animateTo(1f, tween(APPEAR_MS))
    }
    Box(modifier.onPlaced { rootAt = it.positionInRoot() }.graphicsLayer { alpha = appear.value }) {
    Column(Modifier.fillMaxSize().testTag("bottom:similar")) {
        Text("MORE LIKE THIS", style = Retro.eyebrow, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).onPlaced { origin = it.positionInRoot() }.clipToBounds()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // The ends fade out: the games come in at the top and leave at the bottom.
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.9f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                }
                .draggable(
                    rememberDraggableState { offset -= it },
                    Orientation.Vertical,
                    onDragStarted = { held = true },
                    onDragStopped = { held = false },
                ),
        ) {
            val density = LocalDensity.current
            val gapPx = with(density) { GAP.dp.toPx() }
            val colPx = (constraints.maxWidth - gapPx) / 2f
            val total = layout.height * colPx
            val view = constraints.maxHeight.toFloat()
            val loops = total > view
            if (loops && !still) {
                LaunchedEffect(ids, total) {
                    var last = 0L
                    val speed = with(density) { SPEED_DP_S.dp.toPx() }
                    while (true) {
                        withFrameNanos { now ->
                            // The waterfall flows down: the content moves down as the offset goes back.
                            if (last != 0L && !held && picked == null) offset -= speed * (now - last) / 1e9f
                            last = now
                        }
                    }
                }
            }
            // Every tile stays composed under its own key and only moves as the offset changes (read when placing, not
            // when composing): a finger's drag or the flow never swaps one tile's cover for another's. Only those in
            // view or about to be are composed; which they are changes only as one comes in or goes.
            val shift = { if (loops) offset else 0f }
            val shown by remember(ids, layout, colPx, view, loops) {
                derivedStateOf { layout.visible(shift(), colPx, view, loops, margin = maxOf(colPx, view * .75f)) }
            }
            for ((copy, i) in shown) {
                val item = items[i]
                key(copy, item.id) {
                    val p = layout.places[i]
                    val h = p.h * colPx
                    val x = p.col * (colPx + gapPx)
                    val mine = picked == (copy to i)
                    MediumTile(
                        item, formats[i],
                        Modifier.offset { IntOffset(x.roundToInt(), (p.top * colPx - shift() + copy * total).roundToInt()) }
                            .zIndex(if (mine) 1f else 0f)
                            .graphicsLayer {
                                val t = if (picked == null) 0f else pick.value
                                // The picked one flies as a copy over everything (the waterfall clips its own).
                                alpha = if (mine) 0f else 1f - PICK_DIM * t
                            }
                            .size(with(density) { colPx.toDp() }, with(density) { h.toDp() })
                            .testTag("similar:${item.id}")
                            .clickable(remember { MutableInteractionSource() }, indication = null) {
                                if (picked != null) return@clickable
                                if (still) { onTap(item); return@clickable }
                                picked = copy to i
                                val top = origin.y + p.top * colPx - shift() + copy * total
                                pickedAt = floatArrayOf(origin.x + x, top, colPx, h)
                                val mmPerPx = 25.4f / (if (xdpi >= 100f) xdpi else 160f * density.density)
                                val mid = origin.x + x + colPx / 2f
                                val line = HandUp.aim((mid - screenView.width / 2f) * mmPerPx, (top + h / 2f) * mmPerPx)
                                slope = line.slope
                                scope.launch {
                                    pick.animateTo(1f, tween(PICK_MS, easing = PICK_EASE))
                                    HandUp.handUp(item.id, line.edgeMm, colPx * mmPerPx, SystemClock.uptimeMillis())
                                    onTap(item)
                                }
                            },
                    )
                }
            }
        }
    }
        // The picked game, off the top of the screen along its line to the top screen's game, speeding up as it goes.
        val at = pickedAt
        val chosen = picked
        if (at != null && chosen != null) {
            val density = LocalDensity.current
            MediumTile(
                items[chosen.second], formats[chosen.second],
                Modifier.offset { IntOffset((at[0] - rootAt.x).roundToInt(), (at[1] - rootAt.y).roundToInt()) }
                    .size(with(density) { at[2].toDp() }, with(density) { at[3].toDp() })
                    .graphicsLayer {
                        val t = pick.value
                        scaleX = 1f + PICK_SCALE * t; scaleY = scaleX
                        val rise = (at[1] + at[3] * scaleY + PICK_CLEAR.dp.toPx()) * t
                        translationY = -rise
                        translationX = rise * slope
                    }
                    .testTag("similar:flying"),
            )
        }
    }
}

/** [item]'s box art in the image cache, so its tile shows it at once (nothing when it has none, or it fails). */
private suspend fun warm(context: android.content.Context, covers: CoverSource, item: StoreItem) {
    val url = runCatching { covers.url(item.consoleId, item.coverName) }.getOrNull() ?: return
    runCatching { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).build()) }
}

/** A game as its box or cartridge seen from the front: the shell in its colour, the print where the format has it. */
@Composable
private fun MediumTile(item: StoreItem, format: KitFormat, modifier: Modifier) {
    val shell = Color(format.shell)
    val crop = BiasAlignment(format.cropX * 2f - 1f, format.cropY * 2f - 1f)
    when (format.kind) {
        ObjectKind.CART -> {
            val shape = RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp, bottomStart = 3.dp, bottomEnd = 3.dp)
            Box(modifier.shadow(5.dp, shape).clip(shape).background(Brush.verticalGradient(listOf(shell.lighten(0.14f), shell, shell.lighten(-0.12f))))) {
                // The grip's ridges along the top.
                Column(Modifier.fillMaxWidth().fillMaxHeight(0.16f).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    repeat(3) {
                        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 1.dp).background(shell.lighten(-0.2f), RoundedCornerShape(1.dp)))
                    }
                }
                Box(Modifier.fillMaxSize().padding(start = 9.dp, end = 9.dp, bottom = 7.dp), contentAlignment = Alignment.BottomCenter) {
                    CoverArt(item, Modifier.fillMaxWidth().fillMaxHeight(0.74f), corner = 2.dp, alignment = crop, fadeIn = false)
                }
                Gloss()
            }
        }
        ObjectKind.JEWEL -> {
            val shape = RoundedCornerShape(2.dp)
            Box(modifier.shadow(5.dp, shape).clip(shape).background(Color(0xFF0B0B0D))) {
                CoverArt(item, Modifier.fillMaxSize().padding(start = 9.dp, top = 2.dp, end = 2.dp, bottom = 2.dp), corner = 1.dp, alignment = crop, fadeIn = false)
                // The hinge down the left.
                Box(
                    Modifier.fillMaxHeight().width(8.dp)
                        .background(Brush.horizontalGradient(listOf(Color(0xFF2A2A30), Color(0xFF0B0B0D), Color(0xFF1E1E24)))),
                )
                Gloss()
            }
        }
        ObjectKind.BOX -> Box(modifier.shadow(4.dp).background(shell)) {
            CoverArt(item, Modifier.fillMaxSize(), corner = 0.dp, fadeIn = false)
        }
        ObjectKind.KEEP -> {
            val shape = RoundedCornerShape(4.dp)
            Box(modifier.shadow(5.dp, shape).clip(shape).background(shell).padding(2.5.dp)) {
                CoverArt(item, Modifier.fillMaxSize(), corner = 2.dp, alignment = crop, fadeIn = false)
                Gloss()
            }
        }
    }
}

/** The light on the plastic: a soft diagonal sheen. */
@Composable
private fun Gloss() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(
                0f to Color(0x24FFFFFF), 0.35f to Color(0x08FFFFFF), 0.5f to Color.Transparent, 1f to Color(0x14000000),
            ),
        ),
    )
}

private fun Color.lighten(by: Float): Color {
    fun c(v: Float) = (if (by >= 0) v + (1f - v) * by else v * (1f + by)).coerceIn(0f, 1f)
    return Color(c(red), c(green), c(blue), alpha)
}

/** The gap between the waterfall's items, and how fast it flows. */
private const val GAP = 8f
private const val SPEED_DP_S = 14f

/** A tapped tile's lift before its page opens: how much it grows and rises, how far the rest dim, how long. */
private const val PICK_SCALE = 0.12f
/** How far past the screen's top edge the picked tile goes (dp). */
private const val PICK_CLEAR = 24f
/** It speeds up as it goes, like the top screen's medium dropping toward this one. */
private val PICK_EASE = androidx.compose.animation.core.CubicBezierEasing(0.5f, 0f, 0.85f, 0.4f)
private const val PICK_DIM = 0.65f
private const val PICK_MS = 300

/** How long the waterfall waits for its first games' box art at most, how many, and how it fades in (ms). */
private const val READY_MS = 450L
private const val FIRST_COVERS = 8
private const val APPEAR_MS = 220
