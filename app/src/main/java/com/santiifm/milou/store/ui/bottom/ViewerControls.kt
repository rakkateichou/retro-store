package com.santiifm.milou.store.ui.bottom

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.santiifm.milou.store.media.TrailerThumbs
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import com.santiifm.milou.store.ui.theme.MediaIcons
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.top.MediaStripModel
import com.santiifm.milou.store.ui.top.rememberShotShapes

/** A video's controls on the bottom screen: its pause and mute, and how far it is. */
data class VideoControls(val paused: Boolean, val muted: Boolean, val at: Float, val duration: Float) {
    /** 0 to 1; 0 until the length is known. */
    val progress: Float get() = if (duration > 0f) (at / duration).coerceIn(0f, 1f) else 0f

    companion object {
        /** "2:05", "1:02:05". */
        fun time(seconds: Float): String {
            val s = seconds.toInt().coerceAtLeast(0)
            val (h, m, r) = Triple(s / 3600, s / 60 % 60, s % 60)
            return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
        }
    }
}

/**
 * The bottom screen while the viewer is open (pure): every item of the strip as a thumbnail ([current] the one on
 * show; a tap shows another), and for the video large buttons (10 s back, play/pause, 10 s on, mute) over a thin
 * progress bar. Close goes back to the page; then the bottom screen is the install panel again.
 */
data class ViewerControlsModel(
    val items: List<MediaItem>,
    val current: Int,
    /** A screenshot's width at the strip's 72 dp: the console's screen shape. */
    val shotWidth: Float,
    val pixel: Boolean,
    val video: VideoControls?,
    val consoleId: String = "",
) {
    companion object {
        fun of(state: StoreState, page: Page.GamePage): ViewerControlsModel {
            val items = MediaReducer.items(state, page)
            val p = page.media.viewer?.playback
            val video = if (p != null && items.getOrNull(page.media.tile) is MediaItem.Video) {
                VideoControls(p.paused, p.muted, p.at, p.duration)
            } else null
            val consoleId = page.item.consoleId
            return ViewerControlsModel(items, page.media.tile, MediaStripModel.shotWidth(consoleId), ObjectFormat.isPixelArt(consoleId), video, consoleId)
        }
    }
}

/** The viewer's controls (538 x 468 dp): taps only, every target at least 48 dp. */
@Composable
fun ViewerControls(m: ViewerControlsModel, onMedia: (MediaInput) -> Unit) {
    fun tap(t: MediaTap) = onMedia(MediaInput.Tap(t))
    Column(Modifier.fillMaxSize().testTag("bottom:viewer")) {
        Thumbnails(m, onTap = { tap(MediaTap.Tile(it)) }, onFailed = { onMedia(MediaInput.ImageFailed(it)) })
        Spacer(Modifier.weight(1f))
        m.video?.let { v ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(VideoControls.time(v.at), color = Retro.text2, fontSize = 13.sp, modifier = Modifier.width(56.dp))
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x1FFFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(v.progress).background(Retro.accent))
                }
                Text(if (v.duration > 0f) VideoControls.time(v.duration) else "", color = Retro.text2, fontSize = 13.sp, modifier = Modifier.width(56.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                ControlButton(MediaIcons.back, "L1", "media:back") { tap(MediaTap.SeekBack) }
                ControlButton(if (v.paused) MediaIcons.play else MediaIcons.pause, "A", "media:play", big = true) { tap(MediaTap.PlayPause) }
                ControlButton(MediaIcons.forward, "R1", "media:forward") { tap(MediaTap.SeekForward) }
                ControlButton(if (v.muted) MediaIcons.muted else MediaIcons.sound, "Y", "media:mute") { tap(MediaTap.Mute) }
            }
            Spacer(Modifier.height(18.dp))
        }
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(Retro.s2).testTag("media:close")
                .clickable(remember { MutableInteractionSource() }, indication = null) { tap(MediaTap.Close) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            KeyGlyph("B")
            Spacer(Modifier.width(10.dp))
            Text("Close", color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Thumbnail tiles: 64 dp tall at the strip's shapes, scrolled so the one on show stays in view. */
@Composable
private fun Thumbnails(m: ViewerControlsModel, onTap: (Int) -> Unit, onFailed: (String) -> Unit) {
    val h = THUMB_H
    val k = h / MediaStripModel.H
    val shapes = rememberShotShapes(m.consoleId)
    val slots = remember(m.items, m.shotWidth, shapes.toMap()) {
        SceneLayout.track(m.items.map { shapes.width(it, (if (it is MediaItem.Video) MediaStripModel.VIDEO_W else m.shotWidth) * k, h) to h }, 10f)
    }
    val last = remember(m.items) { floatArrayOf(0f) }
    val target = SceneLayout.scrollTo(slots, m.current, last[0], VIEW_W).also { last[0] = it }
    val scroll by animateFloatAsState(target, if (LocalReducedMotion.current) tween(0) else tween(220), label = "thumbs")
    Box(Modifier.fillMaxWidth().height(h.dp).clipToBounds().testTag("bottom:thumbs")) {
        m.items.forEachIndexed { i, item ->
            val slot = slots[i]
            val shape = RoundedCornerShape(8.dp)
            val ring = if (i == m.current) Modifier.border(2.dp, Retro.focus, shape) else Modifier.border(1.dp, Color(0x17FFFFFF), shape)
            Box(
                Modifier.offset((slot.x - scroll).dp, 0.dp).size(slot.w.dp, h.dp).clip(shape).background(Retro.s2).then(ring)
                    .testTag("bottom:thumb")
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(i) },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = if (item is MediaItem.Video) TrailerThumbs.model(item.image) else item.image, contentDescription = null,
                    contentScale = if (item is MediaItem.Video) ContentScale.Crop else ContentScale.FillBounds,
                    filterQuality = if (m.pixel && item is MediaItem.Shot) FilterQuality.None else FilterQuality.Low,
                    onError = { onFailed(item.image) },
                    onSuccess = { st -> if (item is MediaItem.Shot) st.result.image.let { shapes.loaded(item.image, it.width, it.height) } },
                    modifier = Modifier.fillMaxSize(),
                )
                if (item is MediaItem.Video) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        Icon(MediaIcons.play, Color.White, 14.dp)
                    }
                }
            }
        }
    }
}

/** A round control, [big] for play/pause; its pad button's glyph under it. */
@Composable
private fun ControlButton(icon: ImageVector, glyph: String, tag: String, big: Boolean = false, onTap: () -> Unit) {
    val d = if (big) 76.dp else 60.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(d).clip(CircleShape).background(if (big) Retro.accent else Retro.s2).testTag(tag)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, if (big) Retro.onAccent else Retro.text, if (big) 34.dp else 28.dp)
        }
        Spacer(Modifier.height(6.dp))
        KeyGlyph(glyph)
    }
}

private const val THUMB_H = 64f

/** The thumbnails' row: the bottom screen's 538 dp less its 16 dp padding. */
private const val VIEW_W = 538f - 2 * 16f
