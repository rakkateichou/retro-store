package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.ui.TextClip
import com.santiifm.milou.store.input.PageFinger
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SceneObject
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.stage3d.TurnDrag
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.theme.Retro
import kotlin.math.abs

/** The page column's left edge and top (the mockup's game page), its width, and its bottom (the media strip's). */
private const val COL_X = 410f

/** Room between the back pill at its widest and the text column (dp). */
private const val BACK_ROOM = 24f
private const val COL_TOP = 62f
private const val COL_W = SceneLayout.W - COL_X - SceneLayout.PX
private const val COL_BOTTOM = 432f
private const val MAX_DESCRIPTION_LINES = 12
/** The top of where a finger turns the game: under the B pill. */
private const val TURN_TOP = 80f

/**
 * A finger here turns the open game ([PageFinger]); once it has moved past a tap ([TurnDrag.SLOP]) its moves are
 * taken, so the page's tap (back) doesn't come of it.
 */
private fun Modifier.turnsTheGame(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val p0 = down.position / density
        PageFinger.down(p0.x, p0.y, down.uptimeMillis)
        var turning = false
        var done = false
        try {
            while (!done) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) {
                    done = true
                    PageFinger.up(change?.uptimeMillis)
                    if (turning) change?.consume()
                } else {
                    val p = change.position / density
                    if (abs(p.x - p0.x) >= TurnDrag.SLOP || abs(p.y - p0.y) >= TurnDrag.SLOP) turning = true
                    PageFinger.move(p.x, p.y, change.uptimeMillis)
                    if (turning) change.consume()
                }
            }
        } finally {
            if (!done) PageFinger.up(null)
        }
    }
}

/**
 * A game's page over the dimmed world: the game standing on the left, the text column on the right. Taps outside the
 * column go back. Get, Remove and the achievements are the bottom screen's (the owner's change: they said the same
 * thing twice), so the description and the media strip have the column's room.
 */
@Composable
fun GamePageView(
    m: GamePageModel,
    obj: SceneObject?,
    onTap: (TapTarget) -> Unit,
    onMedia: (MediaInput) -> Unit = {},
    showObject: Boolean = true,
    trail: List<SceneObject> = emptyList(),
    pageDepth: Int = 0,
) {
    Box(
        Modifier.fillMaxSize().testTag("page")
            .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) },
    ) {
        // The game, standing in the page's light (the 3D stage stands its own object there instead).
        if (showObject) {
            val duration = if (LocalReducedMotion.current) 0 else 420
            for (i in 0..trail.size) {
                val entry = trail.getOrNull(i) ?: obj
                val item = entry?.item ?: m.item
                val lane = trail.size - i
                key(pageDepth - lane, item.id) {
                    val (w, h) = entry?.let { SceneLayout.size(it.format, SizeMode.PAGE) } ?: SceneLayout.size(item.consoleId, SizeMode.PAGE)
                    val x = SceneLayout.PX + (COL_X - 40f - SceneLayout.PX - w) / 2
                    val amount = animateFloatAsState(lane.toFloat(), tween(duration), label = "page trail")
                    Box(Modifier.offset(x.dp, (420f - h).dp).size(w.dp, h.dp).graphicsLayer {
                        val step = amount.value
                        val first = step.coerceIn(0f, 1f)
                        val older = (step - 1f).coerceAtLeast(0f)
                        translationX = ((96f - (x + w / 2)) * first - 26f * older).dp.toPx()
                        translationY = ((161f - (420f - h / 2)) * first - 24f * older).dp.toPx()
                        scaleX = 1f - .36f * first - .09f * older
                        scaleY = scaleX
                        rotationZ = -5f * first - 3f * older
                    }) {
                        CoverArt(item, Modifier.fillMaxSize().then(if (lane == 0) Modifier.testTag("page:object") else Modifier), corner = 4.dp)
                        entry?.progress?.let { progress ->
                            Box(Modifier.fillMaxWidth().height((h * (1f - progress)).dp)
                                .background(androidx.compose.ui.graphics.Color(0xA6000000)))
                        }
                    }
                }
            }
            Box(Modifier.offset(0.dp, 420.dp).width(COL_X.dp).height(10.dp).background(Retro.s2))
        } else {
            // A finger on the 3D game turns it (a tap there still goes back).
            Box(Modifier.offset(0.dp, TURN_TOP.dp).size((COL_X - 20f).dp, (COL_BOTTOM - TURN_TOP).dp).testTag("page:turn").turnsTheGame())
        }
        // Where B goes back to (the mockup's "B Store"): a solid pill, so it stands out from the game's screenshot
        // behind it; level with the text column's top, clear of the header's bar and its shadow.
        Row(
            // A game's title can be long: never over the text column.
            Modifier.offset(36.dp, COL_TOP.dp).height(30.dp).widthIn(max = (COL_X - 36f - BACK_ROOM).dp).testTag("page:back")
                .clip(RoundedCornerShape(15.dp)).background(Retro.s3).border(1.dp, Retro.line, RoundedCornerShape(15.dp))
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) }
                .padding(start = 5.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            KeyGlyph("B", color = Retro.accent)
            Text(
                m.back, color = Retro.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
        }

        Column(
            Modifier.offset(COL_X.dp, COL_TOP.dp).width(COL_W.dp).height((COL_BOTTOM - COL_TOP).dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) { },
        ) {
            Text(m.eyebrow.uppercase(), style = Retro.eyebrow, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            val big = m.title.length <= 22
            Text(
                m.title, color = Retro.text, fontSize = if (big) 31.sp else 26.sp, lineHeight = if (big) 34.sp else 30.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            m.subtitle?.let { Text(it, color = Retro.text2, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            m.meta?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = Retro.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // The description takes the room left above the strip, in whole lines.
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
                m.description?.let {
                    val line = with(LocalDensity.current) { Retro.body.lineHeight.toDp() }
                    val lines = (maxHeight / line).toInt().coerceIn(0, MAX_DESCRIPTION_LINES)
                    val text = remember(it, lines) { TextClip.words(it, lines * TextClip.LINE_CHARS) }
                    if (lines > 0) Text(text, style = Retro.body, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("page:description"))
                }
            }
            m.strip?.let {
                Spacer(Modifier.height(12.dp))
                MediaStripView(it, COL_W, onMedia)
            }
        }
    }
}
