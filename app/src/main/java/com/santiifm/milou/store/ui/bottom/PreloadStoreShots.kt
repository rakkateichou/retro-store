package com.santiifm.milou.store.ui.bottom

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Scale
import com.santiifm.milou.store.model.ScreenShape
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.ShelfTracks
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.Focus
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.ShelfRow
import com.santiifm.milou.store.state.StoreData
import com.santiifm.milou.store.state.StoreFocus
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The current game and the destinations of a single D-pad press, including the offset of each shelf. */
internal fun nearbyGames(shelves: List<ShelfRow>, focus: StoreFocus, data: StoreData? = null): List<StoreItem.OfGame> {
    val row = shelves.getOrNull(focus.row) ?: return emptyList()
    val col = Focus.col(focus, row)
    return buildList {
        add(row.items.getOrNull(col))
        add(row.items.getOrNull(col + 1))
        add(row.items.getOrNull(col - 1))
        for (r in listOf(focus.row + 1, focus.row - 1)) {
            val other = shelves.getOrNull(r) ?: continue
            add(other.items.getOrNull(ShelfTracks.under(focus, row, other, data)))
        }
    }.filterIsInstance<StoreItem.OfGame>().distinctBy { it.game.key }
}

/** The speculative decode and the visible tile use the second screen's pixel dimensions. */
@Composable
internal fun shotRequest(url: String, shape: Float): ImageRequest {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(context, density, url, shape) {
        with(density) {
            ImageRequest.Builder(context).data(url)
                .size(TurntableZoom.W.dp.roundToPx(), (TurntableZoom.W / shape).dp.roundToPx())
                .scale(Scale.FILL).build()
        }
    }
}

@Composable
internal fun PreloadStoreShots(
    state: StoreState,
    pictures: suspend (StoreItem.OfGame) -> GameMedia?,
    dispatch: (StoreInput) -> Unit,
) {
    if (state.tab != Tab.STORE || state.top != null || state.settings != null || state.remove != null) return
    val games = remember(state.store, state.data.shelves, state.data.meta) { nearbyGames(state.data.shelves, state.store, state.data) }
    val selected = Focus.storeItem(state)?.id
    val context = LocalContext.current
    val background = remember { Semaphore(2) }
    for (item in games) key(item.id) {
        val gameKey = item.game.key
        val known = state.data.media.games[gameKey]
        val focused = item.id == selected
        // A first import can supply pictures to a shelf that was already open.
        if (known == null || known == GameMedia()) {
            LaunchedEffect(gameKey, state.data.meta[gameKey], focused) {
                if (!focused || state.fast) delay(BottomView.STEADY_MS)
                try {
                    val found = withContext(Dispatchers.IO) { pictures(item) }
                    if (found != null && (found.shots.isNotEmpty() || found.titleShot != null)) {
                        dispatch(MediaInput.PicturesReady(gameKey, found))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("StoreShots", "Could not preload pictures for ${item.id}", e)
                }
            }
        }
        // The selected game's column loads its own tiles. A failed speculative request leaves the visible tile free to retry.
        if (!focused && known != null) {
            val shots = (known.shots + listOfNotNull(known.titleShot)).distinct()
                .filterNot { it in state.data.media.failed }.take(3)
            for (url in shots) key(url) {
                val request = shotRequest(url, ScreenShape.of(item.consoleId))
                LaunchedEffect(request) {
                    delay(BottomView.STEADY_MS)
                    background.withPermit { SingletonImageLoader.get(context).execute(request) }
                }
            }
        }
    }
}
