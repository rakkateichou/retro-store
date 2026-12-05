package com.santiifm.milou.store.ui.top

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaItem
import com.santiifm.milou.store.state.MediaReducer
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import com.santiifm.milou.store.ui.theme.MediaIcons
import com.santiifm.milou.store.ui.theme.Retro
import kotlin.math.roundToInt

/** A tile of the media strip: its item, its width in dp (72 dp tall), and whether it scales without smoothing. */
data class MediaTile(val item: MediaItem, val width: Float, val pixel: Boolean)

/**
 * A game page's media strip (pure): the video tile (YouTube's thumbnail with a play glyph, 128 x 72 dp), the gameplay
 * shots and the title screen at the console's screen shape, pixel consoles' without smoothing; [focused] is the
 * cursor's tile, -1 while it is on Get. No label: the strip is there when the game has media, and not otherwise.
 */
data class MediaStripModel(val tiles: List<MediaTile>, val focused: Int) {
    companion object {
        const val H = 72f
        const val GAP = 8f
        const val VIDEO_W = 128f

        /** The strip of [page], or null when the game has nothing to show. */
        fun of(state: StoreState, page: Page.GamePage): MediaStripModel? {
            val items = MediaReducer.items(state, page)
            if (items.isEmpty()) return null
            val consoleId = page.item.consoleId
            val shot = shotWidth(consoleId)
            val pixel = ObjectFormat.isPixelArt(consoleId)
            val tiles = items.map {
                when (it) {
                    is MediaItem.Video -> MediaTile(it, VIDEO_W, pixel = false)
                    is MediaItem.Shot -> MediaTile(it, shot, pixel)
                }
            }
            return MediaStripModel(tiles, if (page.media.onStrip) page.media.tile else -1)
        }

        /** A screenshot tile's width at [H]: the console's screen shape (SNES 82, GBA 108, PSP 127, NDS 48, 3DS 60). */
        fun shotWidth(consoleId: String): Float = (H * ScreenShape.of(consoleId)).roundToInt().toFloat()
    }
}

/** The shape of a console's screenshots, width over height (two-screen handhelds: both screens, one over the other). */
object ScreenShape {
    private val BY_PLATFORM = mapOf(
        "snes" to 256f / 224, "nes" to 256f / 240, "gba" to 240f / 160, "gb" to 160f / 144, "gbc" to 160f / 144,
        "genesis" to 320f / 224, "segacd" to 320f / 224, "mastersystem" to 256f / 192, "psp" to 480f / 272,
        "psvita" to 960f / 544, "nds" to 256f / 384, "n3ds" to 400f / 480,
    )

    /** The TV consoles' and anything else's: 4:3. */
    fun of(consoleId: String): Float = PlatformCatalog.forConsole(consoleId)?.id?.let { BY_PLATFORM[it] } ?: (4f / 3)
}

/**
 * The strip, [width] dp wide: scrolled so the cursor's tile stays in view. A tap on a tile opens it in the viewer; a
 * picture that doesn't load takes its tile away ([MediaInput.ImageFailed]).
 */
@Composable
fun MediaStripView(m: MediaStripModel, width: Float, onMedia: (MediaInput) -> Unit) {
    val slots = remember(m.tiles) { SceneLayout.track(m.tiles.map { it.width to MediaStripModel.H }, MediaStripModel.GAP) }
    val last = remember(m.tiles) { floatArrayOf(0f) }
    val target = if (m.focused < 0) 0f else SceneLayout.scrollTo(slots, m.focused, last[0], width).also { last[0] = it }
    val scroll by animateFloatAsState(target, if (LocalReducedMotion.current) tween(0) else tween(220), label = "strip")
    Box(Modifier.fillMaxWidth().height(MediaStripModel.H.dp).clipToBounds().testTag("page:media")) {
        m.tiles.forEachIndexed { i, tile ->
            val slot = slots[i]
            MediaTileView(
                tile, focused = i == m.focused,
                modifier = Modifier.offset((slot.x - scroll).dp, 0.dp).size(slot.w.dp, MediaStripModel.H.dp),
                onTap = { onMedia(MediaInput.Tap(MediaTap.Tile(i))) },
                onFailed = { onMedia(MediaInput.ImageFailed(it)) },
            )
        }
    }
}

@Composable
private fun MediaTileView(tile: MediaTile, focused: Boolean, modifier: Modifier, onTap: () -> Unit, onFailed: (String) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    // A border draws over the tile's picture.
    val ring = if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier.border(1.dp, Color(0x17FFFFFF), shape)
    val video = tile.item is MediaItem.Video
    Box(
        modifier.clip(shape).background(Retro.s2).then(ring)
            .testTag(if (video) "media:video" else "media:shot")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        val image = tile.item.image
        AsyncImage(
            model = image, contentDescription = null, contentScale = ContentScale.Crop,
            filterQuality = if (tile.pixel) FilterQuality.None else FilterQuality.Low,
            onError = { onFailed(image) },
            modifier = Modifier.fillMaxSize(),
        )
        if (video) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Icon(MediaIcons.play, Color.White, 16.dp)
            }
        }
    }
}
