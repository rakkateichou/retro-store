package com.santiifm.milou.store.ui.bottom

import com.santiifm.milou.store.model.ObjectFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.ui.TextClip
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.stage3d.turntable.TurntableGame
import com.santiifm.milou.store.stage3d.turntable.TurntableZoom
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.RemoveFlow
import com.santiifm.milou.store.state.RemoveOffer
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.MediaStrip
import com.santiifm.milou.store.state.MediaTap
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.gameKey
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.ActionPill
import com.santiifm.milou.store.ui.parts.ActionSize
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.DlcRowsView
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.parts.RemoveButton
import com.santiifm.milou.store.ui.theme.LocalReducedMotion
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons
import kotlinx.coroutines.delay
import java.util.Locale

/*
 * The store's bottom screen. It runs in a Presentation on the second display, whose context is not the activity: the
 * state comes in as a parameter, taps go out as inputs, and nothing here opens a window, takes text or the focus
 * (see CompanionWindowRulesTest). Anything that starts or stops a download acts after a 600 ms hold.
 */

/**
 * What the bottom screen shows for [live]: while the cursor runs ([running], a held D-pad or quick presses) from game
 * to game, the game it showed, until the cursor rests [BottomView.STEADY_MS]; anything else at once.
 */
@Composable
private fun steady(live: BottomView, running: Boolean): BottomView {
    var settled by remember { mutableStateOf(live) }
    val holds = running && BottomView.passing(settled, live)
    LaunchedEffect(live, holds) {
        if (holds) delay(BottomView.STEADY_MS)
        settled = live
    }
    return if (holds) settled else live
}

/** The bottom screen's margin at its bottom edge (dp). */
private const val EDGE_MARGIN = 16f

/** The most lines of a game's description beside its media: it takes the room the rest leaves (the owner's ask). */
internal const val MAX_DESCRIPTION_LINES = 14

/** The whole bottom screen for [state] (538 x 468 dp on the Thor). */
@Composable
fun StoreBottomScreen(state: StoreState, dispatch: (StoreInput) -> Unit) {
    val view = steady(remember(state) { BottomView.of(state) }, state.fast)
    val strip = remember(state, view) { BottomView.miniStrip(state, view) }
    val remove = remember(state) { RemoveFlow.bottomOffer(state) }
    val tap = remember(dispatch) { { t: TapTarget -> dispatch(StoreInput.Tap(t)) } }
    // The turntable resting on a side or the back: it comes forward, the rest dims behind it.
    val turntable = view is BottomView.Details || view is BottomView.Console
    val zoomed = turntable && TurntableZoom.of(state.turn, TURNTABLE_X, TURNTABLE_Y).zoomed
    val dim by animateFloatAsState(if (zoomed) TurntableZoom.DIM else 1f, tween(TurntableZoom.DIM_MS), label = "details dim")
    val shown = when (view) {
        is BottomView.Details -> view.details.item
        is BottomView.Install -> view.panel.item
        is BottomView.Console -> view.console.game?.item
        else -> null
    }
    val still = LocalReducedMotion.current
    Box(Modifier.fillMaxSize().background(Retro.bg)) {
        CounterMat(shown)
        Column(Modifier.fillMaxSize().padding(start = TURNTABLE_X.dp, end = 16.dp, bottom = if (strip != null) EDGE_MARGIN.dp else 0.dp)) {
            // Milou r: a page opening comes up from below as what was here leaves, and going back comes down from above
            // as the page's goes (the owner's ask); the same panel for another game, or another panel at the same depth
            // (a removal's card, the viewer's controls), shows at once.
            AnimatedContent(
                Panel(view, state.stack.size), Modifier.fillMaxWidth().weight(1f), label = "bottom panel",
                contentKey = { it.view::class },
                transitionSpec = { panelMove(initialState.depth, targetState.depth, still) },
            ) { panel ->
                val v = panel.view
                val stickScroll = v == view && !state.turn.inspect
                // The game's media column runs from the screen's top edge to its bottom one (the details keep their
                // margins), unless the download strip is under it.
                val beside = v is BottomView.Details || v is BottomView.Console
                val head = if (beside) TURNTABLE_Y.dp else 0.dp
                val foot = if (beside && strip == null) EDGE_MARGIN.dp else 0.dp
                val edge = if (strip == null && !beside) EDGE_MARGIN.dp else 0.dp
                Box(Modifier.fillMaxSize().padding(top = TURNTABLE_Y.dp - head, bottom = edge)) {
                    when (v) {
                        is BottomView.Details -> DetailsPanel(v.details, { dim }, tap, remove, head, foot, { ShopMedia(state, v.details.item, dispatch, stickScroll) }) {
                            val game = remember(state.data, v.details) { TurntableGame.of(state.data, v.details.item, v.details.action) }
                            TurntableHost(game, v.details.item, state.turn, dispatch)
                        }
                        is BottomView.Install -> InstallPanel(v.panel, panel.depth, tap, remove)
                        is BottomView.Remove -> RemoveCard(v.card, tap)
                        is BottomView.Keyboard -> KeyboardPanel(v.keyboard, tap)
                        is BottomView.Downloads -> DownloadsStrip(v.strip, tap)
                        is BottomView.Console -> ConsolePanel(v.console, { dim }, tap, head, foot, { g -> ShopMedia(state, g.item, dispatch, stickScroll) }) { g ->
                            val game = remember(state.data, g) { TurntableGame.of(state.data, g.item, g.action) }
                            TurntableHost(game, g.item, state.turn, dispatch)
                        }
                        is BottomView.Settings -> SettingsPanel(v.settings, tap)
                        is BottomView.Viewer -> ViewerControls(v.controls, dispatch)
                        BottomView.Empty -> Unit
                    }
                }
            }
            strip?.let {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.graphicsLayer { alpha = if (turntable) dim else 1f }) {
                    MiniStrip(it) { tap(TapTarget.TabTarget(Tab.DOWNLOADS)) }
                }
            }
        }
    }
}

/** What the bottom screen shows, and how many pages deep the store is: a page opening, or going back, moves it. */
private data class Panel(val view: BottomView, val depth: Int)

/**
 * Milou r: how the bottom screen's panel changes from [from] pages deep to [to]: one page deeper (a game's page opened,
 * Search), the new one comes up from below as the old one fades up and away; back, it comes down from above as the
 * page's sinks and fades; at the same depth, or with reduced motion, at once.
 */
internal fun panelMove(from: Int, to: Int, still: Boolean): ContentTransform = when {
    still || from == to -> EnterTransition.None togetherWith ExitTransition.None
    to > from -> (fadeIn(tween(PANEL_IN_MS, delayMillis = PANEL_DELAY_MS)) + slideInVertically(tween(PANEL_MS)) { it / PANEL_RISE }) togetherWith
        (fadeOut(tween(PANEL_OUT_MS)) + slideOutVertically(tween(PANEL_MS)) { -it / (PANEL_RISE * 2) })
    else -> (fadeIn(tween(PANEL_IN_MS, delayMillis = PANEL_DELAY_MS)) + slideInVertically(tween(PANEL_MS)) { -it / PANEL_RISE }) togetherWith
        (fadeOut(tween(PANEL_OUT_MS)) + slideOutVertically(tween(PANEL_MS)) { it / PANEL_RISE })
}

/** The panel's move (ms): the new one's fade and its delay, the old one's fade, the slide; it slides a 1/[PANEL_RISE] of itself. */
private const val PANEL_IN_MS = 260
private const val PANEL_DELAY_MS = 60
private const val PANEL_OUT_MS = 160
private const val PANEL_MS = 320
private const val PANEL_RISE = 12

/** The download under way, along the bottom: its game, how far it is, how many more; a tap goes to Downloads. */
@Composable
private fun MiniStrip(m: MiniStripModel, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(Retro.s1).testTag("bottom:ministrip")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(RetroIcons.down, Retro.accent, 18.dp)
        CoverArt(m.item, Modifier.size(26.dp, 34.dp))
        Text(m.title, color = Retro.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(Modifier.width(108.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x1FFFFFFF))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(m.progress).background(Retro.accent))
        }
        Text(m.percent, color = Retro.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(38.dp))
        if (m.more > 0) {
            Text(
                "+${m.more}", color = Retro.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

// ---------- the game under the cursor ----------

/** Milou r: the game's media down the left side ([MediaColumn]); a tap opens its page with the viewer on the tile. */
@Composable
private fun ShopMedia(state: StoreState, item: StoreItem, dispatch: (StoreInput) -> Unit, stickScroll: Boolean) {
    val media = remember(state.data.media, item.gameKey) { MediaStrip.items(state.data, item.gameKey) }
    // Its media looked up (a game without a key has none to look up).
    val loaded = item.gameKey.let { it == null || it in state.data.media.games }
    MediaColumn(
        item, media, loaded,
        format = ObjectFormat.of(item, state.data.metaOf(item.gameKey)),
        onTile = { i ->
            dispatch(StoreInput.Tap(TapTarget.OpenGame(item.id)))
            dispatch(MediaInput.Tap(MediaTap.Tile(i, leavesPage = true, itemId = media[i].id)))
        },
        onFailed = { dispatch(MediaInput.ImageFailed(it)) },
        stickEnabled = stickScroll,
        onPull = { dispatch(StoreInput.Inspect(item.id, on = true)) },
    )
}

/**
 * The left side: the game's media ([media]), dimming with the details while its medium is inspected, and over them
 * the inspected medium's place ([turntable], [TurntableHost]): zoomed, it comes over the details (drawn after them).
 */
@Composable
private fun MediaSide(dim: () -> Float, head: Dp, media: @Composable () -> Unit, turntable: @Composable () -> Unit) {
    // From the screen's top edge: the inspected medium's place [head] under it, where it stood.
    Box(Modifier.width(TurntableZoom.W.dp).fillMaxHeight().zIndex(1f)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim() }) { media() }
        Box(Modifier.offset(y = head).size(TurntableZoom.W.dp, TurntableZoom.H.dp).testTag("bottom:turntable")) { turntable() }
    }
}

@Composable
private fun DetailsPanel(
    d: DetailsModel,
    dim: () -> Float,
    tap: (TapTarget) -> Unit,
    remove: RemoveOffer?,
    head: Dp,
    foot: Dp,
    media: @Composable () -> Unit,
    turntable: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxSize().testTag("bottom:details"), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        MediaSide(dim, head, media, turntable)
        Column(Modifier.fillMaxHeight().weight(1f).padding(top = head, bottom = foot).graphicsLayer { alpha = dim() }) {
            Text(d.eyebrow.uppercase(), style = Retro.eyebrow, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(d.title, color = Retro.text, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            d.subtitle?.let { Text(it, color = Retro.text2, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(10.dp))
            Text(d.facts.joinToString(" · "), style = Retro.small, maxLines = 1)
            d.meta?.let { Text(it, style = Retro.small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
            // The description takes the room the rest leaves, in whole lines (its last line that fits ends it); the action
            // keeps its place.
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).testTag("bottom:description")) {
                d.description?.let {
                    val line = with(LocalDensity.current) { Retro.body.lineHeight.toDp() }
                    val lines = (maxHeight / line).toInt().coerceIn(0, MAX_DESCRIPTION_LINES)
                    val text = remember(it, lines) { TextClip.words(it, lines * TextClip.LINE_CHARS) }
                    if (lines > 0) {
                        Text(text, style = Retro.body, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("bottom:description:text"))
                    }
                }
            }
            if (d.languages.isNotEmpty()) FactRow(RetroIcons.lang, d.languages.joinToString(", "))
            (d.installedIn?.let { "Installed in $it" } ?: d.installsTo?.let { "Installs to $it" })?.let { FactRow(RetroIcons.folder, it) }
            Spacer(Modifier.height(10.dp))
            ActionRow(d.item.id, d.action, tap, remove)
        }
    }
}

@Composable
private fun FactRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, Retro.text3, 16.dp)
        Text(text, style = Retro.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- a game's page: the install panel ----------

@Composable
private fun InstallPanel(p: InstallPanelModel, depth: Int, tap: (TapTarget) -> Unit, remove: RemoveOffer?) {
    // Games like it fall down the left half, where the turntable stands on a shelf; the game's own on the right. A
    // game opened from them comes in from below as the last one fades; going back to that one, it comes down from above.
    val still = LocalReducedMotion.current
    AnimatedContent(
        p to depth, Modifier.fillMaxSize(), label = "install panel",
        contentKey = { it.first.item.id },
        transitionSpec = { panelMove(initialState.second, targetState.second, still) },
    ) { (q, _) ->
        if (!q.besideSimilar) {
            Box(Modifier.fillMaxSize().testTag("bottom:install")) { InstallColumn(q, tap, remove, Modifier.fillMaxSize()) }
        } else {
            Row(Modifier.fillMaxSize().testTag("bottom:install"), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                if (q.similar.isEmpty()) Spacer(Modifier.width(TurntableZoom.W.dp)) // still being found
                else SimilarFall(q.similar, q.similarFormats, Modifier.width(TurntableZoom.W.dp).fillMaxHeight()) { tap(TapTarget.OpenGame(it.id)) }
                InstallColumn(q, tap, remove, Modifier.fillMaxHeight().weight(1f))
            }
        }
    }
}

@Composable
private fun InstallColumn(p: InstallPanelModel, tap: (TapTarget) -> Unit, remove: RemoveOffer?, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.title, color = Retro.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if ((p.versions?.size ?: 0) > 1) {
                KeyGlyph("X")
                Spacer(Modifier.width(6.dp))
                Text("Next", style = Retro.small)
            }
        }
        Spacer(Modifier.height(10.dp))
        val versions = p.versions
        if (versions == null) {
            Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp)).background(Retro.s1))
        } else {
            val range = InstallPanelModel.shownVersions(versions.size, versions.indexOfFirst { it.selected }, p.cols)
            for (pair in versions.withIndex().toList().slice(range).chunked(p.cols)) {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((i, v) in pair) VersionTileView(v, Modifier.weight(1f)) { tap(TapTarget.Version(i)) }
                    repeat(p.cols - pair.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (p.others > 0) Text("+${p.others} other files", style = Retro.small.copy(color = Retro.text3))
        if (p.languages.isNotEmpty()) FactRow(RetroIcons.lang, p.languages.joinToString(", "))
        (p.installedIn?.let { "Installed in $it" } ?: p.installsTo?.let { "Installs to $it" })?.let { FactRow(RetroIcons.folder, it) }
        if (p.achievements) FactRow(RetroIcons.trophy, "Achievements")
        p.dlc?.let { DlcRowsView(it, 32.dp, tapGets = false, onTap = tap, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.weight(1f))
        // The cursor on a DLC that can be got (or is on its way): its hold in the game's action's place.
        val dlc = p.dlc?.current?.takeIf { it.action != null }
        if (dlc != null) {
            val id = dlc.dlc.contentId
            HoldAction("dlc:$id", dlc.action!!, tap, get = TapTarget.GetDlc(id), cancel = TapTarget.CancelDlc(id))
        } else {
            ActionRow(p.item.id, p.action, tap, remove, focused = p.actionFocused, onRemove = p.onRemove)
        }
    }
}

@Composable
private fun VersionTileView(v: VersionTile, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier.height(42.dp).clip(shape).background(if (v.selected) Retro.s3 else Retro.s1)
            .border(if (v.selected) 2.dp else 1.dp, if (v.selected) Retro.accent else Retro.line, shape)
            .testTag("bottom:version")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(v.label, color = Retro.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (v.installed) Icon(RetroIcons.check, Retro.ok, 14.dp)
        if (v.achievements) Icon(RetroIcons.trophy, Retro.text3, 14.dp)
        if (v.size > 0) Text(StoreSize.text(v.size), style = Retro.small)
    }
}

// ---------- Search: the keyboard ----------

@Composable
private fun KeyboardPanel(k: KeyboardModel, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("bottom:keyboard")) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.CenterStart) {
            when (val head = k.head) {
                is KeyboardHead.Prompt -> KeyboardHint(
                    if (head.games > 0) "Search ${"%,d".format(Locale.US, head.games)} games" else "Search games",
                    "by title, console or genre",
                )
                KeyboardHead.NoMatches -> KeyboardHint("No matches yet", "Keep typing or delete a letter")
                is KeyboardHead.Top -> TopResult(head) { tap(TapTarget.OpenGame(head.item.id)) }
                KeyboardHead.Waiting -> Unit
            }
        }
        // What the pad does here.
        Row(
            Modifier.fillMaxWidth().height(34.dp).testTag("bottom:hints"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            for ((i, hint) in k.hints.withIndex()) {
                KeyGlyph(hint.first, Modifier.padding(start = if (i == 0) 0.dp else 14.dp, end = 6.dp), round = hint.first != "▼")
                Text(hint.second, style = Retro.small.copy(color = Retro.text3, fontSize = 13.sp), maxLines = 1)
            }
        }
        // Ten keys of 46 dp with 4 dp between them: 496 of the 506 dp there are.
        for ((r, row) in k.keys.withIndex()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                for ((c, key) in row.withIndex()) {
                    val focused = k.focus == r to c
                    val wide = key == "sp" || key == "go"
                    KeyView(key, focused, if (wide) Modifier.width(if (key == "sp") 300.dp else 120.dp) else Modifier.width(46.dp)) {
                        tap(TapTarget.Key(key))
                    }
                }
            }
        }
    }
}

/** The keyboard's head with no result to show: what Search finds, or that nothing matches. */
@Composable
private fun KeyboardHint(title: String, line: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(RetroIcons.search, Retro.accent, 34.dp)
        Column {
            Text(title, color = Retro.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(line, color = Retro.text3, fontSize = 14.sp, maxLines = 1)
        }
    }
}

/** The best result, to open without going through the list. */
@Composable
private fun TopResult(top: KeyboardHead.Top, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).testTag("bottom:top-result")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        CoverArt(top.item, Modifier.size(78.dp, 104.dp), corner = 4.dp)
        Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
            Text("TOP RESULT", style = Retro.eyebrow, maxLines = 1)
            Text(top.item.parts.full, color = Retro.text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(top.line, color = Retro.text3, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
        if (top.more > 0) Text("+${top.more} more", color = Retro.text3, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun KeyView(key: String, focused: Boolean, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val go = key == "go"
    Box(
        modifier.height(44.dp).clip(shape).background(if (go) Retro.accent else Retro.s2)
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier)
            .testTag("key:$key")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        when (key) {
            "bk" -> Icon(RetroIcons.backspace, Retro.text, 20.dp)
            "sp" -> Text("space", color = Retro.text2, fontSize = 14.sp)
            "go" -> Text("Go", color = Retro.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            else -> Text(key, color = Retro.text, fontSize = 18.sp, textAlign = TextAlign.Center)
        }
    }
}

// ---------- Downloads: the strip ----------

@Composable
private fun DownloadsStrip(s: DownloadsStripModel, tap: (TapTarget) -> Unit) {
    val current = s.current
    val hold = current?.open == true
    val range = DownloadsStripModel.shown(s.items.size, s.focused, if (hold) DownloadsStripModel.ROWS_WITH_HOLD else DownloadsStripModel.ROWS)
    Box(Modifier.fillMaxSize().testTag("bottom:downloads"), contentAlignment = Alignment.Center) {
        if (s.items.isEmpty()) {
            Text("Your queue is empty", style = Retro.body)
            return@Box
        }
        Column(Modifier.widthIn(max = 406.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Download queue", color = Retro.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (s.items.size == 1) "1 game" else "${s.items.size} games", style = Retro.small)
            }
            for (i in range) {
                val item = s.items[i]
                key(item.item.id) {
                    StripRow(item, focused = i == s.focused, roomy = s.items.size <= 3) {
                        tap(TapTarget.DownloadItem(item.item.id, open = false))
                    }
                }
            }
            if (hold) {
                Spacer(Modifier.height(2.dp))
                HoldAction(current.item.id, ActionState.Queued(0), tap, cancelLabel = "Hold to cancel")
            }
        }
    }
}

@Composable
private fun StripRow(item: StripItem, focused: Boolean, roomy: Boolean, onTap: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().height(if (roomy) 76.dp else 54.dp).clip(shape)
            .background(if (focused) Color(0xff26221d) else Retro.s1)
            .border(1.dp, if (focused) Retro.accent else Retro.line, shape)
            .testTag("bottom:strip-row")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverArt(item.item, if (roomy) Modifier.size(43.dp, 56.dp) else Modifier.size(28.dp, 38.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = Retro.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.line, style = Retro.small, maxLines = 1)
            item.progress?.let { p ->
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Retro.s3)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).background(Retro.accent))
                }
            }
        }
    }
}

// ---------- a console's page ----------

/** The console, and the game under the cursor on the turntable (in the details' place: a turn zooms it the same). */
@Composable
private fun ConsolePanel(
    c: ConsolePanelModel,
    dim: () -> Float,
    tap: (TapTarget) -> Unit,
    head: Dp,
    foot: Dp,
    media: @Composable (DetailsModel) -> Unit,
    turntable: @Composable (DetailsModel) -> Unit,
) {
    Row(Modifier.fillMaxSize().testTag("bottom:console"), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        c.game?.let { g -> MediaSide(dim, head, { media(g) }, { turntable(g) }) }
        Column(Modifier.fillMaxHeight().weight(1f).padding(top = head, bottom = foot).graphicsLayer { alpha = dim() }) {
            Text(c.name.uppercase(), style = Retro.eyebrow)
            Text(c.countLabel, color = Retro.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            (c.game?.installsTo ?: c.folder)?.let { FactRow(RetroIcons.folder, "Installs to $it") }
            c.game?.let { g ->
                Spacer(Modifier.height(16.dp))
                Text(g.title, color = Retro.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                g.subtitle?.let { Text(it, color = Retro.text2, fontSize = 14.sp, maxLines = 1) }
                Text(g.facts.joinToString(" · "), style = Retro.small)
                Spacer(Modifier.weight(1f))
                HoldAction(g.item.id, g.action, tap)
            }
        }
    }
}

// ---------- hold-to-Get, hold-to-Cancel ----------

/** The panel's action, with Remove beside it where the game can be removed from here (#24): [✓ Installed] [Remove]. */
@Composable
private fun ActionRow(
    id: String,
    action: ActionState,
    tap: (TapTarget) -> Unit,
    remove: RemoveOffer?,
    focused: Boolean = false,
    onRemove: Boolean = false,
) {
    if (remove?.id != id) {
        HoldAction(id, action, tap, focused = focused)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { HoldAction(id, action, tap, focused = focused) }
        RemoveButton(ActionSize.PANEL.height, focused = onRemove, Modifier.testTag("bottom:remove-ask"), key = remove.key) { tap(RemoveTap.Ask(id)) }
    }
}

/**
 * The action on the bottom screen: Get after a hold, Cancel after a hold while it downloads or waits, nothing for an
 * installed game or one Vita3K installs. A brush (shorter than the hold) does nothing and says to keep holding, for [KEEP_HOLDING_MS]. The
 * panel stays while the pad moves to another game: a new game or action under it starts afresh (no press, fill or
 * "Keep holding" carried over), and a hold under way when it changes is dropped (holdToConfirm's doc).
 */
@Composable
private fun HoldAction(
    id: String,
    action: ActionState,
    tap: (TapTarget) -> Unit,
    cancelLabel: String? = null,
    get: TapTarget = TapTarget.Get(id),
    cancel: TapTarget = TapTarget.Cancel(id),
    /** The pad's cursor is on it: ringed, and Get shows A. */
    focused: Boolean = false,
) {
    val target = when (action) {
        is ActionState.Get -> get
        is ActionState.Progress -> if (action.cancellable) cancel else null
        is ActionState.Queued -> cancel
        ActionState.Installed, ActionState.Checking -> null
    }
    if (target == null) {
        ActionPill(action, ActionSize.PANEL, Modifier.fillMaxWidth(), focused = focused)
        return
    }
    key(id, target) { HoldTarget(action, target, tap, cancelLabel, focused) }
}

@Composable
private fun HoldTarget(action: ActionState, target: TapTarget, tap: (TapTarget) -> Unit, cancelLabel: String?, focused: Boolean = false) {
    var pressed by remember { mutableStateOf(false) }
    var brushes by remember { mutableIntStateOf(0) }
    var keep by remember { mutableStateOf(false) }
    LaunchedEffect(brushes) {
        if (brushes == 0) return@LaunchedEffect
        keep = true
        delay(KEEP_HOLDING_MS)
        keep = false
    }
    val fill = holdFill(pressed)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().testTag("bottom:hold")
                .holdToConfirm(true, onPressed = { pressed = it; if (it) keep = false }, onHeld = { tap(target) }, onTooShort = { brushes++ })
                .drawWithContent {
                    drawContent()
                    drawRect(Color(0x47000000), size = Size(size.width * fill(), size.height))
                },
        ) {
            if (cancelLabel != null) {
                Box(
                    Modifier.fillMaxWidth().height(ActionSize.PANEL.height).clip(RoundedCornerShape(27.dp)).background(Retro.s2),
                    contentAlignment = Alignment.Center,
                ) { Text(cancelLabel, color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            } else {
                ActionPill(action, ActionSize.PANEL, Modifier.fillMaxWidth(), focused = focused, glyph = focused)
            }
        }
        Text(
            when {
                keep -> "Keep holding"
                action is ActionState.Get -> "Hold to get"
                cancelLabel == null -> "Hold to cancel"
                else -> ""
            },
            style = Retro.small.copy(color = if (keep) Retro.accent else Retro.text3), modifier = Modifier.padding(top = 4.dp),
        )
    }
}
