package com.santiifm.milou.store.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.stage.SceneLayout.BAY
import com.santiifm.milou.store.stage.SceneLayout.H
import com.santiifm.milou.store.stage.SceneLayout.HERO_H
import com.santiifm.milou.store.stage.SceneLayout.HERO_P
import com.santiifm.milou.store.stage.SceneLayout.HERO_TOP
import com.santiifm.milou.store.stage.SceneLayout.HERO_W
import com.santiifm.milou.store.stage.SceneLayout.LINE
import com.santiifm.milou.store.stage.SceneLayout.LIP
import com.santiifm.milou.store.stage.SceneLayout.PX
import com.santiifm.milou.store.stage.SceneLayout.TUP
import com.santiifm.milou.store.stage.SceneLayout.VIEW
import com.santiifm.milou.store.stage.SceneLayout.W
import com.santiifm.milou.store.stage3d.Tones
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.ActionPill
import com.santiifm.milou.store.ui.parts.ActionSize
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons
import kotlin.math.max

/**
 * The flat renderer: cover tiles standing on shelves, in Compose. It is the stage until the 3D one lands, the one the
 * JVM tests draw (Filament never loads there), and the fallback when Filament can't start. It does not imitate the
 * objects in 2.5D: a tile is the box art at the object's front size.
 *
 * Every move glides from where the view is now to the new target, never more than a step behind (a held D-pad can't
 * outrun the view), on the mockup's curve.
 */
class FlatStage : Stage {
    private var reduced by mutableStateOf(false)

    override fun setReducedMotion(on: Boolean) {
        reduced = on
    }

    override fun release() = Unit

    @Composable
    override fun Content(scene: StageScene, onTap: (TapTarget) -> Unit, modifier: Modifier) {
        val still = reduced || LocalReducedMotion.current
        val dim = if (scene.page != null) 0.18f else 1f
        AnimatedContent(
            targetState = scene,
            modifier = modifier.fillMaxSize().clipToBounds().background(Retro.bg).alpha(dim),
            contentKey = { it.worldKey },
            transitionSpec = { swing(targetState.tabDir, still) },
            label = "world",
        ) { s ->
            Box(Modifier.fillMaxSize()) {
                when (s.world) {
                    World.STORE -> StoreWorld(s, onTap, still)
                    World.LIBRARY -> ShelvesWorld(s, onTap, still) { row, o -> TapTarget.LibraryItem(row.key, o.id) }
                    World.DOWNLOADS -> ShelvesWorld(s, onTap, still) { _, o -> TapTarget.DownloadItem(o.id) }
                    World.SEARCH -> if (s.tiles != null) TilesWorld(s.tiles, onTap, still)
                    else s.grid?.let { GridWorld(it, s.fast, still) { o -> onTap(TapTarget.SearchResult(o.id)) } }
                    World.CONSOLE -> s.grid?.let { GridWorld(it, s.fast, still) { o -> onTap(TapTarget.ConsoleGame(o.id)) } }
                }
                s.empty?.let { Text(it, style = Retro.body, modifier = Modifier.align(Alignment.Center)) }
            }
        }
    }

    private fun swing(dir: Int, still: Boolean): ContentTransform = when {
        still -> EnterTransition.None togetherWith ExitTransition.None
        dir != 0 -> (slideInHorizontally(tween(SWING_MS, easing = EASE)) { dir * it / 5 } + fadeIn(tween(SWING_MS))) togetherWith
            (slideOutHorizontally(tween(SWING_MS, easing = EASE)) { -dir * it / 5 } + fadeOut(tween(SWING_MS / 2)))
        else -> fadeIn(tween(SWING_MS)) togetherWith fadeOut(tween(SWING_MS / 2))
    }

    companion object {
        const val SWING_MS = 260
        val EASE = CubicBezierEasing(SceneLayout.EASE[0], SceneLayout.EASE[1], SceneLayout.EASE[2], SceneLayout.EASE[3])
    }
}

/** A glide towards [target]: retargeted from where it is now, at most [lag] behind. */
@Composable
internal fun rememberGlide(target: Float, durationMs: Int, lag: Float, still: Boolean): Animatable<Float, AnimationVector1D> {
    val anim = remember { Animatable(target) }
    LaunchedEffect(target) {
        if (still) {
            anim.snapTo(target)
            return@LaunchedEffect
        }
        anim.snapTo(SceneLayout.lagged(anim.value, target, lag))
        anim.animateTo(target, tween(durationMs, easing = FlatStage.EASE))
    }
    return anim
}

// ---------- the Store tab ----------

@Composable
private fun StoreWorld(s: StageScene, onTap: (TapTarget) -> Unit, still: Boolean) {
    val camTarget = SceneLayout.storeCamY(s.row)
    val cam = rememberGlide(
        camTarget, if (s.fast) SceneLayout.CAMERA_FAST_MS else SceneLayout.CAMERA_MS, SceneLayout.CAMERA_LAG, still,
    )
    val offs = remember { HashMap<String, Float>() }
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -cam.value * density }) {
        s.hero?.let { if (SceneLayout.sees(HERO_TOP, HERO_TOP + HERO_H, camTarget - BAY)) Hero(it, s.row < 0, s.fast, still, onTap) }
        s.rows.forEachIndexed { i, row ->
            val top = SceneLayout.storeRowTop(i)
            // The rows in view, and those the camera passes while it catches up.
            if (top + LINE + 45f >= camTarget - BAY && top - 70f <= camTarget + H + BAY) {
                key(row.key) { Shelf(row, top, i == s.row, s.fast, still, offs) { o -> onTap(TapTarget.ShelfItem(row.key, o.id)) } }
            }
        }
    }
}

/** The Library's and Downloads' worlds: their shelves, one per row, every object labelled. */
@Composable
private fun ShelvesWorld(s: StageScene, onTap: (TapTarget) -> Unit, still: Boolean, tapOf: (SceneRow, SceneObject) -> TapTarget) {
    val camTarget = SceneLayout.libraryCamY(s.row)
    val cam = rememberGlide(
        camTarget, if (s.fast) SceneLayout.CAMERA_FAST_MS else SceneLayout.CAMERA_MS, SceneLayout.CAMERA_LAG, still,
    )
    val offs = remember { HashMap<String, Float>() }
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -cam.value * density }) {
        s.rows.forEachIndexed { i, row ->
            val top = SceneLayout.libraryRowTop(i)
            if (top + LINE + 70f >= camTarget - BAY && top - 70f <= camTarget + H + BAY) {
                key(row.key) { Shelf(row, top, i == s.row, s.fast, still, offs) { o -> onTap(tapOf(row, o)) } }
            }
        }
    }
}

// ---------- grids (Search, a console's page) ----------

@Composable
private fun GridWorld(g: SceneGrid, fast: Boolean, still: Boolean, onTap: (SceneObject) -> Unit) {
    val cols = SceneLayout.COLS
    val focusRow = if (g.focus >= 0) g.focus / cols else 0
    val camTarget = SceneLayout.gridCamY(focusRow)
    val cam = rememberGlide(camTarget, if (fast) SceneLayout.CAMERA_FAST_MS else SceneLayout.CAMERA_MS, SceneLayout.CAMERA_LAG, still)
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -cam.value * density }) {
        Text(
            g.title, style = Retro.shelfTitle,
            modifier = Modifier.offset(PX.dp, (SceneLayout.G_TOP - 6f).dp),
        )
        val rows = (g.objects.size + cols - 1) / cols
        for (r in 0 until rows) {
            val top = SceneLayout.gridRowTop(r)
            if (top + SceneLayout.G_P < camTarget - BAY || top > camTarget + H + BAY) continue
            Box(
                Modifier.offset(0.dp, (top + SceneLayout.G_LINE).dp).size(W.dp, LIP.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFF34343C), Color(0xFF16161A)))),
            )
            for (c in 0 until cols) {
                val i = r * cols + c
                val o = g.objects.getOrNull(i) ?: break
                val (w, h) = remember(o.id, g.mode) { SceneLayout.size(o.item.consoleId, g.mode) }
                val x = PX + c * SceneLayout.CELL_P + (SceneLayout.CELL_W - w) / 2
                val focused = i == g.focus
                key(o.id) {
                    ObjectTile(
                        o, Modifier.offset(x.dp, (top + SceneLayout.G_LINE - h).dp).size(w.dp, h.dp).alpha(if (g.focus < 0) 0.75f else 1f),
                        focused,
                    ) { onTap(o) }
                    if (focused) {
                        Caption(o, Modifier.offset((PX + c * SceneLayout.CELL_P).dp, (top + SceneLayout.G_LINE + LIP + 6).dp), true)
                    }
                }
            }
        }
    }
}

@Composable
private fun TilesWorld(t: SceneTiles, onTap: (TapTarget) -> Unit, still: Boolean) {
    val cols = SceneLayout.TILE_COLS
    val focusRow = if (t.focus >= 0) t.focus / cols else 0
    val camTarget = SceneLayout.tilesCamY(focusRow)
    val cam = rememberGlide(camTarget, SceneLayout.CAMERA_MS, SceneLayout.CAMERA_LAG, still)
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -cam.value * density }) {
        Text("Consoles", style = Retro.shelfTitle, modifier = Modifier.offset(PX.dp, (SceneLayout.G_TOP - 6f).dp))
        t.tiles.forEachIndexed { i, tile ->
            val r = i / cols
            val c = i % cols
            val x = PX + c * (SceneLayout.TILE_W + SceneLayout.TILE_GAP)
            val y = SceneLayout.TILE_TOP + r * (SceneLayout.TILE_H + SceneLayout.TILE_GAP)
            val focused = i == t.focus
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.offset(x.dp, y.dp).size(SceneLayout.TILE_W.dp, SceneLayout.TILE_H.dp).clip(shape)
                    .background(Retro.s2)
                    .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier.border(1.dp, Retro.line, shape))
                    .testTag("tile:${tile.consoleId}")
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Console(tile.consoleId)) }
                    .padding(14.dp),
            ) {
                Text(tile.name, style = Retro.shelfTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                Text("${tile.count} games", style = Retro.small.copy(color = Retro.text3))
            }
        }
    }
}

// ---------- a shelf ----------

@Composable
private fun Shelf(
    row: SceneRow,
    top: Float,
    active: Boolean,
    fast: Boolean,
    still: Boolean,
    offs: HashMap<String, Float>,
    onTap: (SceneObject) -> Unit,
) {
    val slots = remember(row.objects, row.mode) {
        SceneLayout.track(row.objects.map { SceneLayout.size(it.item.consoleId, row.mode) })
    }
    val col = row.col.coerceIn(0, max(0, slots.size - 1))
    val off = SceneLayout.scrollTo(slots, col, offs[row.key] ?: 0f).also { offs[row.key] = it }
    val track = rememberGlide(
        off, if (fast && active) SceneLayout.TRACK_FAST_MS else SceneLayout.TRACK_MS,
        SceneLayout.trackLag(slots.getOrNull(col)?.w ?: SceneLayout.OBJ_W), still,
    )
    val shade = if (active) 1f else 0.55f

    // The title, over the bay.
    Row(
        Modifier.offset(PX.dp, (top - TUP).dp).alpha(shade),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(row.title, style = Retro.shelfTitle, maxLines = 1)
        row.count?.let { Text("$it", style = Retro.small.copy(color = Retro.text3), maxLines = 1) }
    }
    // The plank, the objects standing on it.
    Box(
        Modifier.offset(0.dp, (top + LINE).dp).size(W.dp, LIP.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF34343C), Color(0xFF16161A)))),
    )
    Box(Modifier.offset(PX.dp, 0.dp).graphicsLayer { translationX = -track.value * density }) {
        row.objects.forEachIndexed { i, o ->
            val slot = slots[i]
            if (slot.x + slot.w < off - VIEW || slot.x > off + 2 * VIEW) return@forEachIndexed
            val focused = active && i == col
            key(o.id) {
                ObjectTile(
                    o,
                    Modifier.offset(slot.x.dp, (top + LINE - slot.h).dp).size(slot.w.dp, slot.h.dp).alpha(shade),
                    focused,
                ) { onTap(o) }
                if (focused || row.labels) Caption(o, Modifier.offset(slot.x.dp, (top + LINE + LIP + 6).dp), focused)
            }
        }
    }
}

/** The title and the line under it, below the plank. */
@Composable
private fun Caption(o: SceneObject, modifier: Modifier, focused: Boolean) {
    Column(modifier.widthIn(max = 240.dp)) {
        Text(
            o.item.parts.full, style = Retro.caption.copy(fontWeight = FontWeight.Bold, color = if (focused) Retro.text else Retro.text2),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (o.caption.isNotEmpty()) Text(o.caption, style = Retro.small.copy(color = Retro.text3), maxLines = 1)
    }
}

/** An object as a tile: its box art, its download's fill, its sticker; lifted and ringed when focused. */
@Composable
internal fun ObjectTile(o: SceneObject, modifier: Modifier, focused: Boolean, onClick: () -> Unit) {
    val lift = if (focused) TUP else 0f
    Box(
        modifier
            .graphicsLayer { translationY = -lift * density }
            .testTag("obj:${o.id}")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        CoverArt(o.item, Modifier.fillMaxSize())
        o.progress?.let { p ->
            // The print fills from the bottom as it downloads: what's still to come is shaded.
            Box(Modifier.fillMaxWidth().fillMaxHeight((1f - p).coerceIn(0f, 1f)).background(Color(0xA6000000)))
        }
        when (o.mark) {
            ObjMark.OWNED -> Badge(Modifier.align(Alignment.BottomEnd)) { Icon(RetroIcons.check, Retro.onAccent, 12.dp) }
            ObjMark.QUEUED -> Badge(Modifier.align(Alignment.BottomEnd), Retro.s3) { Icon(RetroIcons.clock, Retro.text, 12.dp) }
            ObjMark.NONE -> Unit
        }
        if (focused) Box(Modifier.fillMaxSize().border(2.dp, Retro.focus, RoundedCornerShape(3.dp)))
    }
}

@Composable
private fun Badge(modifier: Modifier, color: Color = Retro.ok, content: @Composable () -> Unit) {
    Box(
        modifier.padding(4.dp).size(18.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---------- the featured display ----------

@Composable
private fun Hero(h: HeroRow, focused: Boolean, fast: Boolean, still: Boolean, onTap: (TapTarget) -> Unit) {
    val n = h.cards.size
    if (n == 0) return
    val track = rememberGlide(
        h.pos * HERO_P, if (fast) SceneLayout.TRACK_FAST_MS else SceneLayout.TRACK_MS + 60, HERO_P, still,
    )
    Box(Modifier.graphicsLayer { translationX = -track.value * density }) {
        for (slot in h.pos - 2..h.pos + 2) {
            val i = ((slot % n) + n) % n
            val card = h.cards[i]
            val current = slot == h.pos
            key(slot) {
                HeroCardView(
                    card, i, n,
                    Modifier.offset((PX + slot * HERO_P).dp, HERO_TOP.dp).size(HERO_W.dp, HERO_H.dp),
                    focused = current && focused,
                    dimmed = !current || !focused,
                ) { onTap(TapTarget.Hero(i)) }
            }
        }
    }
}

@Composable
private fun HeroCardView(card: HeroCard, index: Int, count: Int, modifier: Modifier, focused: Boolean, dimmed: Boolean, onClick: () -> Unit) {
    val tones = remember(card.obj.id) { Tones.of(card.obj.id, card.title) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Retro.s1, Color(tones.ph2), Color(tones.ph))))
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier.border(1.dp, Retro.line, shape))
            .testTag("hero:$index")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Column(Modifier.padding(start = 28.dp, top = 22.dp, bottom = 20.dp).width(430.dp).fillMaxHeight().alpha(if (dimmed) 0.7f else 1f)) {
            Text(card.eyebrow.uppercase(), style = Retro.eyebrow, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Text(card.title, color = Retro.text, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            card.subtitle?.let {
                Text(it, color = Retro.text2, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (card.meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(card.meta, style = Retro.small, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionPill(card.action, ActionSize.HERO)
                if (card.action is ActionState.Get && card.versions > 1) {
                    Text("${card.versions} versions", style = Retro.small.copy(color = Retro.text3))
                }
            }
        }
        // The game on a ledge at the right.
        val (w, hgt) = remember(card.obj.id) { SceneLayout.size(card.obj.item.consoleId, SizeMode.HERO) }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 12.dp).size(w.dp + 40.dp, 6.dp)
                .background(Color(0x55000000), RoundedCornerShape(3.dp)),
        )
        ObjectTile(card.obj, Modifier.align(Alignment.BottomEnd).padding(end = 76.dp, bottom = 18.dp).size(w.dp, hgt.dp), false, onClick)
        // Where it is among the featured games.
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 8.dp).alpha(if (count > 1) 1f else 0f),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (k in 0 until count) {
                Box(
                    Modifier.size(if (k == index) 14.dp else 5.dp, 5.dp).clip(CircleShape)
                        .background(if (k == index) Retro.text else Color(0x55FFFFFF)),
                )
            }
        }
    }
}
