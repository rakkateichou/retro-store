package com.santiifm.milou.store.ui.bottom

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.santiifm.milou.store.input.RightStick
import com.santiifm.milou.store.media.TrailerThumbs
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ScreenShape
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.theme.MediaIcons
import com.santiifm.milou.store.ui.theme.Retro

/**
 * Milou r: the game under the cursor's media on the bottom screen, where the turntable stood (the owner's change):
 * the trailer (YouTube's thumbnail with a play glyph), then the gameplay shots and the title screen at the console's
 * screen shape, top to bottom, scrolled with a finger or the right stick. A tap opens the game's page with the viewer on that tile. Until
 * the media come ([loaded]) nothing: the shots come straight in, no box art showing first (the owner's ask); the box
 * art only for a game with none. Pulled down from its top far enough ([ColumnPull]), its medium comes down to be
 * looked at ([onPull]), its little picture turning in the gap as the finger pulls.
 */
@Composable
fun MediaColumn(
    item: StoreItem,
    media: List<MediaItem>,
    loaded: Boolean,
    onTile: (Int) -> Unit,
    onFailed: (String) -> Unit,
    modifier: Modifier = Modifier,
    stickEnabled: Boolean = true,
    onPull: () -> Unit = {},
) {
    // A new game's column starts at its top.
    key(item.id) {
        val scroll = rememberScrollState()
        if (stickEnabled) StickScroll(scroll)
        val density = LocalDensity.current
        // How far it is pulled down (dp), and the latest onPull.
        val pull = remember { mutableFloatStateOf(0f) }
        val send by rememberUpdatedState(onPull)
        val connection = remember {
            object : NestedScrollConnection {
                private fun dp(px: Float) = with(density) { px.toDp().value }
                private fun px(dp: Float) = with(density) { dp.dp.toPx() }

                // Pulled down, the finger going back up takes the pull back first.
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (pull.floatValue <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    val before = pull.floatValue
                    val after = ColumnPull.drag(before, dp(available.y))
                    pull.floatValue = after
                    return Offset(0f, px((after - before) / ColumnPull.RESIST))
                }

                // At its top, the rest of a downward drag pulls it.
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    pull.floatValue = ColumnPull.drag(pull.floatValue, dp(available.y))
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val was = pull.floatValue
                    if (was <= 0f) return Velocity.Zero
                    if (ColumnPull.armed(was)) send()
                    animate(was, 0f, animationSpec = tween(SETTLE_MS)) { v, _ -> pull.floatValue = v }
                    return available
                }
            }
        }
        val format = remember(item.consoleId) { ObjectFormat.of(item.consoleId) }
        Box(modifier.fillMaxSize().nestedScroll(connection)) {
        Column(
            // It runs from the screen's top edge to its bottom one: at rest its first tile lines up with the details'
            // title, and its last scrolls up clear of the bottom edge.
            Modifier.fillMaxSize().graphicsLayer { translationY = pull.floatValue.dp.toPx() }.testTag("bottom:media")
                .verticalScroll(scroll).padding(top = TURNTABLE_Y.dp, bottom = END_ROOM.dp),
            verticalArrangement = Arrangement.spacedBy(GAP.dp),
        ) {
            if (loaded && media.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(TurntableZoom.H.dp).testTag("bottom:media:cover"), contentAlignment = Alignment.Center) {
                    CoverArt(item, Modifier.size(170.dp, 220.dp), corner = 4.dp)
                }
            }
            val shape = remember(item.consoleId) { ScreenShape.of(item.consoleId) }
            val pixel = remember(item.consoleId) { ObjectFormat.isPixelArt(item.consoleId) }
            media.forEachIndexed { i, m -> ColumnTile(m, if (m is MediaItem.Video) VIDEO_SHAPE else shape, pixel && m !is MediaItem.Video, { onTile(i) }, onFailed) }
        }
        PullPicture(format, { pull.floatValue }, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** Tilt sets the scroll speed. At either end the column waits for the stick to turn back. */
@Composable
private fun StickScroll(scroll: ScrollState) {
    val y by produceState(initialValue = RightStick.y) {
        value = RightStick.y
        val stop = RightStick.listen { value = RightStick.y }
        awaitDispose(stop)
    }
    val speed = with(LocalDensity.current) { 520.dp.toPx() }
    if ((y > 0f && scroll.canScrollForward) || (y < 0f && scroll.canScrollBackward)) {
        LaunchedEffect(scroll, speed) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val seconds = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                if (!scroll.isScrollInProgress) scroll.scrollBy(y * speed * seconds)
            }
        }
    }
}

/**
 * The pull's picture in the gap it opens over the first tile: the medium in [format] growing as the column is pulled
 * ([pull], dp) and turning with it, ringed in the accent once letting go will send it down. Read as it draws: a pull
 * redraws it, nothing recomposes.
 */
@Composable
private fun PullPicture(format: KitFormat, pull: () -> Float, modifier: Modifier) {
    val shell = remember(format) {
        ColumnPull.outline(format)?.let { points ->
            Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                close()
            }
        }
    }
    val w = format.card?.w ?: format.w
    val h = format.card?.h ?: format.h
    val diagonal = kotlin.math.hypot(w, h)
    val ring = remember(shell, diagonal) {
        shell?.let {
            // The armed icon is always full size. Expand the silhouette in its own coordinates
            // so the air between it and the ring stays even around shoulders and notches.
            val outline = android.graphics.Path()
            android.graphics.Paint().apply {
                style = android.graphics.Paint.Style.STROKE
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = 2f * RING_OFFSET * diagonal / (PULL_BOX - 2f * RING_OFFSET)
            }.getFillPath(it.asAndroidPath(), outline)
            outline.op(it.asAndroidPath(), android.graphics.Path.Op.UNION)
            outline.asComposePath()
        }
    }
    Canvas(modifier.size(PULL_BOX.dp).testTag("bottom:media:pull")) {
        val p = pull()
        if (p <= 0f) return@Canvas
        val k = ColumnPull.fraction(p)
        // In the middle of the gap the column leaves above its first tile.
        val cy = ((TURNTABLE_Y + p) / 2f).dp.toPx()
        val c = Offset(size.width / 2f, cy)
        val r = (PULL_BOX / 2f - RING_OFFSET).dp.toPx() * (0.35f + 0.65f * k)
        val alpha = (k * 1.6f).coerceIn(0f, 1f)
        rotate(ColumnPull.turn(p), c) {
            if (shell == null) {
                if (ColumnPull.armed(p)) drawCircle(Retro.accent.copy(alpha = 0.9f), r + RING_OFFSET.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                drawCircle(Brush.sweepGradient(DISC_SHEEN, c), r, c, alpha = alpha)
                drawCircle(Color(0x33000000), r, c, alpha = alpha, style = Stroke(0.8.dp.toPx()))
                drawCircle(Color(0xFFB8BCC4), r * 0.34f, c, alpha = alpha)
                drawCircle(Retro.bg, r * 0.15f, c, alpha = alpha)
            } else {
                val scale = 2f * r / diagonal
                withTransform({
                    translate(c.x - w * scale / 2, c.y - h * scale / 2)
                    scale(scale, scale, Offset.Zero)
                }) {
                    drawPath(shell, Color(format.card?.top ?: format.shell), alpha = alpha)
                    drawPath(shell, Retro.text2, alpha = alpha, style = Stroke(1.dp.toPx() / scale))
                    if (ring != null && ColumnPull.armed(p)) {
                        drawPath(ring, Retro.accent, alpha = 0.9f, style = Stroke(2.dp.toPx() / scale))
                    }
                    val label = format.cart?.label ?: format.card!!.label
                    drawRoundRect(Retro.accent, Offset(label[0], label[1]), Size(label[2], label[3]),
                        CornerRadius(w * 0.04f), alpha = alpha * 0.7f)
                }
            }
        }
    }
}

@Composable
private fun ColumnTile(m: MediaItem, shape: Float, pixel: Boolean, onTap: () -> Unit, onFailed: (String) -> Unit) {
    val corner = RoundedCornerShape(10.dp)
    val video = m is MediaItem.Video
    Box(
        Modifier.fillMaxWidth().height((TurntableZoom.W / shape).dp).clip(corner).background(Retro.s2)
            .border(1.dp, Color(0x17FFFFFF), corner)
            .testTag(if (video) "bottom:media:video" else "bottom:media:shot")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            // A trailer's without its black bars (TrailerThumbs).
            model = if (video) TrailerThumbs.model(m.image) else shotRequest(m.image, shape), contentDescription = null,
            contentScale = if (video) ContentScale.Crop else ContentScale.FillBounds,
            filterQuality = if (pixel) FilterQuality.None else FilterQuality.Low,
            onError = { onFailed(m.image) },
            modifier = Modifier.fillMaxSize(),
        )
        if (video) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Icon(MediaIcons.play, Color.White, 20.dp)
            }
        }
    }
}

private const val GAP = 10f

/** The pull picture's box (dp): as wide as it grows, as tall as the pull goes. */
private const val PULL_BOX = 48f
private const val RING_OFFSET = 3f

/** How long the column takes to settle back up once let go (ms). */
private const val SETTLE_MS = 220

/** A disc's sheen round it: silver with a little rainbow, so its turn shows. */
private val DISC_SHEEN = listOf(
    Color(0xFFD9DCE2), Color(0xFFB9D8F0), Color(0xFFE8E2F4), Color(0xFFC4C8CF), Color(0xFFF0E2C8), Color(0xFFD9DCE2),
)

/** Room under the last tile, over the screen's bottom edge (dp). */
private const val END_ROOM = 16f
private const val VIDEO_SHAPE = 16f / 9f
