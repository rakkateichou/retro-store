package com.santiifm.milou.store.ui.parts

import com.santiifm.milou.core.platform.PlatformCatalog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.stage3d.Tones
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.ui.theme.LocalCoverSource
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/** An icon in [tint]. */
@Composable
fun Icon(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(icon, contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/**
 * A glyph's label, centred in its pill both ways like the mockup's `.k` (`line-height: 1` in a centring flex box): no
 * font padding, and the line box trimmed to one em around the text's middle, so the box Compose centres is the text's
 * own, not the font's ascent and descent with the padding above them.
 */
val KeyGlyphText = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    lineHeight = 11.sp,
    textAlign = TextAlign.Center,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

/** A controller button's glyph ("L1", "Y"): a small outlined pill. */
@Composable
fun KeyGlyph(label: String, modifier: Modifier = Modifier, color: Color = Retro.text3, round: Boolean = label.length == 1) {
    Box(
        modifier
            .height(20.dp)
            .widthIn(min = 20.dp)
            .border(1.dp, Color(0xFF3A3A44), if (round) CircleShape else RoundedCornerShape(10.dp))
            .padding(horizontal = if (round) 0.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, style = KeyGlyphText, maxLines = 1)
    }
}

/**
 * A game's box art, or the designed placeholder (its console and title on the game's own hue) until the art comes or
 * when there is none.
 */
@Composable
fun CoverArt(item: StoreItem, modifier: Modifier = Modifier, corner: Dp = 3.dp, alignment: Alignment = Alignment.Center,
             fadeIn: Boolean = true) {
    val covers = LocalCoverSource.current
    // Milou r: a cover already worked out shows at once; until the lookup says there is none (or the image fails), only
    // the game's tones show, not its designed placeholder: no title flashing up before the art comes (a game page's
    // waterfall of games like it filled with them as it opened).
    val key = item.consoleId to item.coverName
    var url by remember(key) { mutableStateOf(covers.known(item.consoleId, item.coverName)) }
    var looked by remember(key) { mutableStateOf(url != null) }
    var failed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (url == null) url = runCatching { covers.url(item.consoleId, item.coverName) }.getOrNull()
        looked = true
    }
    val tones = remember(item.id) { Tones.of(item.id, item.parts.title) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.verticalGradient(listOf(Color(tones.ph), Color(tones.ph2)))),
    ) {
        if (looked && (url == null || failed)) Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().background(Color(0x59000000)).padding(vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    ObjectFormat.shortName(item.consoleId), color = Color(0xD9FFFFFF), fontSize = 9.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1,
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(6.dp), contentAlignment = Alignment.Center) {
                Text(
                    item.parts.full, color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        url?.let { u ->
            val context = LocalContext.current
            val model = remember(context, u, fadeIn) {
                if (fadeIn) u else ImageRequest.Builder(context).data(u).crossfade(false).build()
            }
            AsyncImage(
                model = model, contentDescription = null, alignment = alignment,
                contentScale = when (PlatformCatalog.forConsole(item.consoleId)?.id) {
                    "mastersystem", "gamegear" -> ContentScale.Fit
                    else -> ContentScale.Crop
                },
                onError = { failed = true }, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Its children in a row [gap] apart on one line, each as wide as it is; the ones after the first that no longer fit
 * are left out rather than squeezed or broken over two lines.
 */
@Composable
fun FitRow(gap: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val g = gap.roundToPx()
        val loose = c.copy(minWidth = 0, minHeight = 0)
        val placed = ArrayList<Placeable>(ms.size)
        var w = 0
        for ((i, m) in ms.withIndex()) {
            val p = m.measure(if (i == 0) loose else loose.copy(maxWidth = Constraints.Infinity))
            val after = if (i == 0) p.width else w + g + p.width
            if (i > 0 && after > c.maxWidth) break
            placed += p
            w = after
        }
        val h = placed.maxOfOrNull { it.height } ?: 0
        layout(w.coerceIn(c.minWidth, c.maxWidth), h.coerceIn(c.minHeight, c.maxHeight)) {
            var x = 0
            placed.forEach { it.placeRelative(x, (h - it.height) / 2); x += it.width + g }
        }
    }
}

/** The action pill's sizes: the featured display's, the bottom screen's, the game page's. */
enum class ActionSize(val height: Dp, val text: Int) { PANEL(54.dp, 16), PAGE(46.dp, 16) }

/** Get (with the size), Installed, the download's progress, the place in line, or an empty pill while it checks. */
@Composable
fun ActionPill(state: ActionState, size: ActionSize, modifier: Modifier = Modifier, focused: Boolean = false, glyph: Boolean = false) {
    val shape = RoundedCornerShape(size.height / 2)
    val ring = if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier
    val base = modifier.height(size.height).then(ring).clip(shape)
    when (state) {
        is ActionState.Get -> Row(
            base.background(Retro.accent).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (glyph) KeyGlyph("A", color = Retro.onAccent)
            // Milou r: "Get Disc 2" and its size on one line, the size left out where the pill has no room for both.
            FitRow(10.dp) {
                Text(state.rest?.let { "Get $it" } ?: "Get", color = Retro.onAccent, fontSize = size.text.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                if (state.size > 0) Text(StoreSize.text(state.size), color = Retro.onAccent.copy(alpha = 0.75f), fontSize = (size.text - 2).sp, maxLines = 1, softWrap = false)
            }
        }
        ActionState.Installed -> Row(
            base.background(Retro.s2).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(RetroIcons.check, Retro.ok, 18.dp)
            Text("Installed", color = Retro.text, fontSize = size.text.sp, fontWeight = FontWeight.Bold)
        }
        is ActionState.Progress -> Box(base.background(Retro.s2)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(state.progress.coerceIn(0f, 1f)).background(Retro.accent.copy(alpha = 0.32f)))
            Row(
                Modifier.fillMaxHeight().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("${(state.progress * 100).toInt()}%", color = Retro.text, fontSize = size.text.sp, fontWeight = FontWeight.Bold)
                Text(StoreSize.progress(state.done, state.total), color = Retro.text2, fontSize = (size.text - 2).sp)
            }
        }
        // The library has some of it; until its versions say whether all of it, neither Get nor Installed.
        ActionState.Checking -> Box(base.width(size.height * 3).background(Retro.s2).testTag("action:checking"))
        is ActionState.Queued -> Row(
            base.background(Retro.s2).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(RetroIcons.clock, Retro.text2, 18.dp)
            Text("Queued", color = Retro.text, fontSize = size.text.sp, fontWeight = FontWeight.Bold)
            if (state.position > 0) Text("#${state.position} in line", color = Retro.text2, fontSize = (size.text - 2).sp)
        }
    }
}

/** The downloads ring: how far the running downloads are, as an amber arc on a faint circle. */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, diameter: Dp = 14.dp) {
    Canvas(modifier.size(diameter)) {
        val stroke = size.minDimension * 0.22f
        val inset = stroke / 2
        val arc = Size(size.width - stroke, size.height - stroke)
        drawArc(Color(0x30FFFFFF), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
        drawArc(Retro.accent, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = Stroke(stroke))
    }
}
