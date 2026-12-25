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
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.R
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.stage.SceneLayout.BAY
import com.santiifm.milou.store.stage.SceneLayout.H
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
                    World.LIBRARY -> LibraryWorld(s, onTap, still)
                    World.DOWNLOADS -> DownloadsWorld(s, onTap, still)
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
        s.rows.forEachIndexed { i, row ->
            val top = SceneLayout.storeRowTop(i)
            // The rows in view, and those the camera passes while it catches up.
            if (top + LINE + 45f >= camTarget - BAY && top - 70f <= camTarget + H + BAY) {
                key(row.key) { Shelf(row, top, i == s.row, s.fast, still, offs, shop = true) { o -> onTap(TapTarget.ShelfItem(row.key, o.id)) } }
            }
        }
    }
}

/**
 * Milou r: the Library's bookcase ([LibraryShelf]) drawn flat: its planks, a bookend and a tag at each console's set,
 * the games as they rest (a face-out one as its tile, the others as their spines, leaning or lying as they do), the
 * focused one out as its tile, its caption under the plank.
 */
@Composable
private fun LibraryWorld(s: StageScene, onTap: (TapTarget) -> Unit, still: Boolean) {
    val pack = remember(s.rows) { LibraryShelf.of(LibraryShelf.groupsOfScene(s.rows)) }
    val at = s.rows.getOrNull(s.row)?.let { r -> pack.find(s.row, r.col.coerceIn(0, max(0, r.objects.size - 1))) }
    val fp = at?.first ?: 0
    val camTarget = SceneLayout.plankCamY(fp)
    val cam = rememberGlide(
        camTarget, if (s.fast) SceneLayout.CAMERA_FAST_MS else SceneLayout.CAMERA_MS, SceneLayout.CAMERA_LAG, still,
    )
    val paper = ImageBitmap.imageResource(R.drawable.library_wallpaper)
    val oak = ImageBitmap.imageResource(R.drawable.library_oak)
    Box(Modifier.fillMaxSize().drawWithCache {
        val tile = SceneLayout.LIB_PAPER_H.dp.toPx()
        val scale = tile / paper.height
        val brush = ShaderBrush(ImageShader(paper, TileMode.Repeated, TileMode.Repeated))
        val extent = Size(size.width / scale, (size.height + tile) / scale)
        onDrawBehind {
            val scroll = cam.value.dp.toPx() % tile
            withTransform({
                translate(0f, -scroll)
                scale(scale, scale, Offset.Zero)
            }) { drawRect(brush, size = extent) }
            drawRect(Color(0x990E180F))
        }
    })
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = -cam.value * density }) {
        pack.planks.forEachIndexed { p, plank ->
            val top = SceneLayout.plankTop(p)
            if (top + SceneLayout.LIB_BAY < camTarget - SceneLayout.LIB_BAY || top > camTarget + H + SceneLayout.LIB_BAY) return@forEachIndexed
            val line = top + SceneLayout.LIB_LINE
            val active = p == fp
            val focus = if (active) at?.second ?: -1 else -1
            val pulled = LibraryShelf.pull(plank, focus)
            val shade = if (active) 1f else 0.55f
            Box(Modifier.offset(0.dp, line.dp).size(W.dp, (LIP + 31f).dp).drawWithCache {
                val lip = LIP.dp.toPx()
                val front = IntSize(size.width.toInt(), lip.toInt())
                val shade = Brush.verticalGradient(
                    listOf(Color(0x40FFF2D8), Color.Transparent, Color(0x660E0904)), endY = lip,
                )
                onDrawBehind {
                    for (x in listOf(8.dp.toPx(), size.width - 23.dp.toPx())) {
                        drawRect(Color(0xFF665037), Offset(x, lip), Size(5.dp.toPx(), 31.dp.toPx()))
                        drawLine(Color(0xFFAD8D57), Offset(x, lip + 27.dp.toPx()),
                            Offset(x + 10.dp.toPx(), lip), 2.5.dp.toPx())
                    }
                    drawImage(oak, srcOffset = IntOffset(0, oak.height * 4 / 5),
                        srcSize = IntSize(oak.width, oak.height / 8), dstSize = front)
                    drawRect(shade, size = Size(size.width, lip))
                }
            })
            plank.ends.forEachIndexed { i, e ->
                Box(
                    Modifier.offset((PX + e.x + pulled.endShift[i]).dp, (line - e.h).dp).size(LibraryShelf.BOOKEND_T.dp, e.h.dp)
                        .background(Color(FLAT_BOOKENDS[Math.floorMod(e.tone, FLAT_BOOKENDS.size)])),
                )
            }
            plank.tags.forEachIndexed { i, t ->
                Text(
                    t.text, style = Retro.small.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF2F1EB)), maxLines = 1,
                    modifier = Modifier.offset((PX + t.x + pulled.tagShift[i]).dp, (line + 1.5f).dp).rotate(t.tilt)
                        .background(Color(FLAT_TAPES[Math.floorMod(t.tone, FLAT_TAPES.size)]), RoundedCornerShape(1.5.dp))
                        .padding(horizontal = 4.dp),
                )
            }
            plank.pieces.forEachIndexed { i, q ->
                val row = s.rows[q.group]
                val o = row.objects[q.col]
                val focused = i == focus
                val tap = { onTap(TapTarget.LibraryItem(row.key, o.id)) }
                key(o.id) {
                    if (focused || q.pose == LibraryShelf.Pose.FACE) {
                        val x = PX + q.cx + pulled.shift[i] - q.w / 2
                        ObjectTile(o, Modifier.offset(x.dp, (line - q.h).dp).size(q.w.dp, q.h.dp).alpha(shade), focused, tap)
                        if (focused) {
                            Layout(content = { Caption(o, Modifier, true) },
                                modifier = Modifier.fillMaxWidth().offset(y = (line + LIP + 6).dp)) { children, constraints ->
                                val caption = children.single().measure(constraints.copy(minWidth = 0))
                                val width = caption.width / density
                                val left = if (x > W - 330f) x + q.w - width else x
                                layout(constraints.maxWidth, caption.height) {
                                    caption.place(LibraryShelf.captionLeft(left, width).dp.roundToPx(), 0)
                                }
                            }
                        }
                    } else {
                        // Its spine, rolled about its middle and lifted as it rests.
                        val cx = PX + q.cx + pulled.shift[i]
                        val cy = line - q.h / 2 - pulled.lift[i]
                        Box(
                            Modifier.offset((cx - q.d / 2).dp, (cy - q.h / 2).dp).size(q.d.dp, q.h.dp)
                                .graphicsLayer { rotationZ = pulled.lean[i] }
                                .alpha(shade)
                                .background(Color(0xFF34343C))
                                .border(0.5.dp, Color(0x40FFFFFF))
                                .testTag("spine:${o.id}")
                                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = tap),
                        )
                    }
                }
            }
        }
    }
}

private val FLAT_BOOKENDS = longArrayOf(0xFF8E949C, 0xFFA8432F, 0xFF2F7385, 0xFFC4922F)
private val FLAT_TAPES = longArrayOf(0xFF1E1E21, 0xFFB42A22, 0xFF1D4F9E, 0xFF1F6E3E)

/** The Downloads room as the 3D scene has it: glazed brick under a lamp, the conveyor, the selected download on it. */
@Composable
private fun DownloadsWorld(s: StageScene, onTap: (TapTarget) -> Unit, still: Boolean) {
    val line = SceneLayout.DOWNLOAD_LINE
    val brick = ImageBitmap.imageResource(R.drawable.downloads_brick)
    Box(Modifier.fillMaxSize().drawWithCache {
        val scale = 360.dp.toPx() / brick.width
        val wall = ShaderBrush(ImageShader(brick, TileMode.Repeated, TileMode.Repeated))
        val lamp = Brush.radialGradient(listOf(Color(0x59060A0D), Color(0xF2060A0D)),
            center = Offset(size.width / 2, 120.dp.toPx()), radius = size.width * 0.55f)
        val top = line.dp.toPx()
        val rail = 20.dp.toPx()
        val paint = Brush.verticalGradient(listOf(Color(0xFFD98E1F), Color(0xFF7A4A0C)), startY = top, endY = top + rail)
        onDrawBehind {
            withTransform({ scale(scale, scale, Offset.Zero) }) { drawRect(wall, size = Size(size.width / scale, size.height / scale)) }
            drawRect(lamp)
            drawRect(Color(0xFF59636B), Offset(0f, top - 5.dp.toPx()), Size(size.width, 5.dp.toPx()))
            drawRect(paint, Offset(0f, top), Size(size.width, rail))
        }
    })
    val row = s.rows.getOrNull(s.row) ?: return
    val game = row.objects.getOrNull(row.col) ?: return
    val (w, h) = SceneLayout.size(game.format, SizeMode.DL)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        key(game.id) {
            val lift = rememberGlide(if (game.progress != null) 1f else 0f, 450, 1f, still)
            ObjectTile(game, Modifier.offset(y = (line - h).dp).size(w.dp, h.dp).graphicsLayer {
                translationY = -10.dp.toPx() * lift.value
                rotationZ = -3f * lift.value
            }, false) { onTap(TapTarget.DownloadItem(game.id)) }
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
                val (w, h) = remember(o.format, g.mode) { SceneLayout.size(o.format, g.mode) }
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
    shop: Boolean = false,
    onTap: (SceneObject) -> Unit,
) {
    val slots = remember(row.objects, row.mode, shop) {
        if (shop) {
            val formats = row.objects.associate { it.id to it.format }
            ShelfTracks.slots(row.objects.map { it.item }, row.mode) { formats.getValue(it.id) }
        }
        else SceneLayout.track(row.objects.map { SceneLayout.size(it.format, row.mode) })
    }
    val col = row.col.coerceIn(0, max(0, slots.size - 1))
    val off = SceneLayout.scrollTo(slots, col, offs[row.key] ?: 0f).also { offs[row.key] = it }
    val track = rememberGlide(
        off, if (fast && active) SceneLayout.TRACK_FAST_MS else SceneLayout.TRACK_MS,
        SceneLayout.trackLag(slots.getOrNull(col)?.w ?: SceneLayout.OBJ_W), still,
    )
    val shade = if (active) 1f else 0.55f

    if (shop) {
        val lamp = StoreDisplay.lamp(row.key)
        Box(Modifier.zIndex(-1f).offset(y = (top + LINE - BAY + LIP).dp).size(W.dp, (BAY - LIP).dp).drawWithCache {
            val wash = Brush.radialGradient(listOf(Color(lamp.tint).copy(alpha = 0.14f), Color.Transparent),
                Offset(size.width * lamp.x, 0f), 290.dp.toPx())
            onDrawBehind {
                drawRect(Color(0xFF1A1515))
                drawRect(wash)
            }
        })
    }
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
                val rest = remember(o.id, slot.w, slot.h, shop) {
                    if (shop) {
                        val px = SceneLayout.pxFor(o.format, row.mode)
                        StoreDisplay.pose(o.id, slot.w, slot.h, max(2.5f, o.format.d * px))
                    } else null
                }
                val angle = if (rest != null && !focused) Modifier.graphicsLayer {
                    rotationY = rest.yaw
                    rotationZ = rest.lean
                    translationY = -rest.lift * density
                    cameraDistance = 1000f * density
                } else Modifier
                ObjectTile(
                    o,
                    Modifier.offset(slot.x.dp, (top + LINE - slot.h).dp).size(slot.w.dp, slot.h.dp).then(angle).alpha(shade),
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

