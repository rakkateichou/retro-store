package com.santiifm.milou.store.ui.bottom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ScreenShape
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.theme.MediaIcons
import com.santiifm.milou.store.ui.theme.Retro

/**
 * Milou r: the game under the cursor's media on the bottom screen, where the turntable stood (the owner's change):
 * the trailer (YouTube's thumbnail with a play glyph), then the gameplay shots and the title screen at the console's
 * screen shape, top to bottom, scrolled with a finger. A tap opens the game's page with the viewer on that tile. Until
 * the media come (or when the game has none), its box art.
 */
@Composable
fun MediaColumn(item: StoreItem, media: List<MediaItem>, onTile: (Int) -> Unit, onFailed: (String) -> Unit, modifier: Modifier = Modifier) {
    // A new game's column starts at its top.
    key(item.id) {
        val scroll = rememberScrollState()
        Column(
            // It runs from the screen's top edge to its bottom one: at rest its first tile lines up with the details'
            // title, and its last scrolls up clear of the bottom edge.
            modifier.fillMaxSize().testTag("bottom:media").verticalScroll(scroll).padding(top = TURNTABLE_Y.dp, bottom = END_ROOM.dp),
            verticalArrangement = Arrangement.spacedBy(GAP.dp),
        ) {
            if (media.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(TurntableZoom.H.dp), contentAlignment = Alignment.Center) {
                    CoverArt(item, Modifier.size(170.dp, 220.dp), corner = 4.dp)
                }
            }
            val shape = remember(item.consoleId) { ScreenShape.of(item.consoleId) }
            val pixel = remember(item.consoleId) { ObjectFormat.isPixelArt(item.consoleId) }
            media.forEachIndexed { i, m -> ColumnTile(m, if (m is MediaItem.Video) VIDEO_SHAPE else shape, pixel && m !is MediaItem.Video, { onTile(i) }, onFailed) }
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
            model = m.image, contentDescription = null,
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

/** Room under the last tile, over the screen's bottom edge (dp). */
private const val END_ROOM = 16f
private const val VIDEO_SHAPE = 16f / 9f
