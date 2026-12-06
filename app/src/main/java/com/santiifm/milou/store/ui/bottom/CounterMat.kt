package com.santiifm.milou.store.ui.bottom

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage3d.CoverTones
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import kotlin.random.Random

/**
 * The bottom screen's ground: a shop counter's dark felt mat (a fine grain over a warm near-black, darker at the
 * edges) lit from behind the turntable in the colour of the game shown ([item]'s cover; a warm lamp without one). The
 * colour moves with the cursor. Behind everything; it takes no touches.
 */
@Composable
internal fun CounterMat(item: StoreItem?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tint = remember(item?.id) {
        item?.let { Color(CoverTones.of(context).tones(it.id, it.parts.title, it.consoleId, it.coverName).spine) } ?: LAMP
    }
    val glow by animateColorAsState(tint, tween(GLOW_MS), label = "counter glow")
    val grain = remember { grain() }
    Canvas(modifier.fillMaxSize().testTag("bottom:mat")) {
        drawRect(BASE)
        // The lamp behind the turntable, in the game's colour.
        val c = Offset((TURNTABLE_X + TurntableZoom.W / 2).dp.toPx(), (TURNTABLE_Y + TurntableZoom.H * 0.62f).dp.toPx())
        drawRect(Brush.radialGradient(listOf(glow.copy(alpha = GLOW_A), glow.copy(alpha = GLOW_A * 0.35f), Color.Transparent), c, 330.dp.toPx()))
        // The felt's grain, then the edges falling into shadow.
        drawRect(ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)), alpha = GRAIN_A)
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0x99000000)), center, size.maxDimension * 0.72f))
    }
}

/** A tile of soft noise: the felt's fibres, light and dark specks. */
private fun grain(): ImageBitmap {
    val n = 96
    val r = Random(7)
    val px = IntArray(n * n) {
        val v = r.nextInt(256)
        val a = r.nextInt(40, 140)
        (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val BASE = Color(0xFF0D0B0C)
private val LAMP = Color(0xFFB07A3A)
private const val GLOW_A = 0.42f
private const val GRAIN_A = 0.09f
private const val GLOW_MS = 600
