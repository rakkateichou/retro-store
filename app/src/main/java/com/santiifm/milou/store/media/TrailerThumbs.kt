package com.santiifm.milou.store.media

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.roundToInt

/**
 * Milou r: a trailer's preview tiles without the black bars of its thumbnail ([TrailerFrame]): the picture stretched
 * across to fill them. The trailer itself plays as YouTube shows it.
 */
object TrailerThumbs {
    /** [url], a trailer's tile thumbnail, without its bars: what a tile's AsyncImage loads (then crops to the tile). */
    @Composable
    fun model(url: String): ImageRequest {
        val context = LocalPlatformContext.current
        return remember(url) { ImageRequest.Builder(context).data(url).transformations(TrimBars).build() }
    }

    private fun pixels(bitmap: Bitmap): IntArray =
        IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }

    /** A thumbnail cut to its picture, stretched across to fill a 16:9 tile ([TrailerFrame.stretch]). */
    private object TrimBars : Transformation() {
        override val cacheKey: String = "trailer-bars-1"

        override suspend fun transform(input: Bitmap, size: Size): Bitmap {
            val box = TrailerFrame.content(pixels(input), input.width, input.height)
            if (box.w == input.width && box.h == input.height) return input
            val cut = Bitmap.createBitmap(input, box.left, box.top, box.w, box.h)
            val s = TrailerFrame.stretch(box, input.width)
            return if (s == 1f) cut else Bitmap.createScaledBitmap(cut, (box.w * s).roundToInt(), box.h, true)
        }
    }
}
