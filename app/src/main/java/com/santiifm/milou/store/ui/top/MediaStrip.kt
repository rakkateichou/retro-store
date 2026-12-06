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
import androidx.compose.runtime.mutableStateMapOf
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
import com.santiifm.milou.store.media.TrailerThumbs
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.ScreenShape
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

/**
 * A tile of the media strip: its item, its width in dp (104 dp tall) until the picture has loaded (then it takes the
 * picture's [ScreenShape.shot]), and whether it scales without smoothing.
 */
data class MediaTile(val item: MediaItem, val width: Float, val pixel: Boolean)

/**
 * A game page's media strip (pure): the video tile (YouTube's thumbnail with a play glyph, 185 x 104 dp), the gameplay
 * shots and the title screen at the console's screen shape, pixel consoles' without smoothing; [focused] is the
 * cursor's tile, -1 while it is on Get. No label: the strip is there when the game has media, and not otherwise.
 */
data class MediaStripModel(val tiles: List<MediaTile>, val focused: Int, val consoleId: String = "") {
    companion object {
        const val H = 104f
        const val GAP = 8f
        const val VIDEO_W = 185f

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
            return MediaStripModel(tiles, if (page.media.onStrip) page.media.tile else -1, consoleId)
        }

        /** A screenshot tile's width at [H] before it loads: the console's screen shape (SNES 96, GBA 108, PSP 127, NDS 48). */
        fun shotWidth(consoleId: String): Float = (H * ScreenShape.of(consoleId)).roundToInt().toFloat()
    }
}

/**
 * The strip, [width] dp wide: scrolled so the cursor's tile stays in view. A tap on a tile opens it in the viewer; a
 * picture that doesn't load takes its tile away ([MediaInput.ImageFailed]).
 */
@Composable
fun MediaStripView(m: MediaStripModel, width: Float, onMedia: (MediaInput) -> Unit) {
    val shapes = rememberShotShapes(m.consoleId)
    val slots = remember(m.tiles, shapes.toMap()) {
        SceneLayout.track(m.tiles.map { shapes.width(it.item, it.width, MediaStripModel.H) to MediaStripModel.H }, MediaStripModel.GAP)
    }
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
                onSize = { url, w, h -> shapes.loaded(url, w, h) },
            )
        }
    }
}

@Composable
private fun MediaTileView(
    tile: MediaTile, focused: Boolean, modifier: Modifier, onTap: () -> Unit, onFailed: (String) -> Unit,
    onSize: (url: String, w: Int, h: Int) -> Unit,
) {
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
            // A trailer's without its black bars (TrailerThumbs).
            model = if (video) TrailerThumbs.model(image) else image, contentDescription = null,
            // A shot's tile has the shape it shows at: stretched to it (a TV console's pixels aren't square).
            contentScale = if (video) ContentScale.Crop else ContentScale.FillBounds,
            filterQuality = if (tile.pixel) FilterQuality.None else FilterQuality.Low,
            onError = { onFailed(image) },
            onSuccess = { s -> if (!video) s.result.image.let { onSize(image, it.width, it.height) } },
            modifier = Modifier.fillMaxSize(),
        )
        if (video) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Icon(MediaIcons.play, Color.White, 16.dp)
            }
        }
    }
}

/**
 * The shapes of a game's screenshots once they have loaded ([ScreenShape.shot]), by URL: the strip's and the
 * viewer's thumbnails take them, so a DS shot of one screen or a PS2 capture shows at its own shape.
 */
class ShotShapes(private val consoleId: String) {
    private val shapes = mutableStateMapOf<String, Float>()

    fun loaded(url: String, w: Int, h: Int) {
        val k = ScreenShape.shot(consoleId, w, h)
        if (shapes[url] != k) shapes[url] = k
    }

    fun toMap(): Map<String, Float> = shapes.toMap()

    /** [item]'s tile width at [h] dp tall: [guess] until its picture has loaded, the video's always. */
    fun width(item: MediaItem, guess: Float, h: Float): Float =
        if (item is MediaItem.Video) guess else shapes[item.image]?.let { (it * h).coerceIn(h * 0.5f, h * 2.2f) } ?: guess
}

@Composable
fun rememberShotShapes(consoleId: String): ShotShapes = remember(consoleId) { ShotShapes(consoleId) }
