package com.santiifm.milou.store.ui.bottom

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.ActionPill
import com.santiifm.milou.store.ui.parts.ActionSize
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons
import com.santiifm.milou.ui.companion.KEEP_HOLDING_MS
import com.santiifm.milou.ui.companion.holdFill
import com.santiifm.milou.ui.companion.holdToConfirm
import kotlinx.coroutines.delay

/*
 * The store's bottom screen. It runs in a Presentation on the second display, whose context is not the activity: the
 * state comes in as a parameter, taps go out as inputs, and nothing here opens a window, takes text or the focus
 * (see CompanionWindowRulesTest). Anything that starts or stops a download acts after a 600 ms hold.
 */

/** The whole bottom screen for [state] (538 x 468 dp on the Thor). */
@Composable
fun StoreBottomScreen(state: StoreState, dispatch: (StoreInput) -> Unit) {
    val view = remember(state) { BottomView.of(state) }
    val tap = remember(dispatch) { { t: TapTarget -> dispatch(StoreInput.Tap(t)) } }
    Box(Modifier.fillMaxSize().background(Retro.bg).padding(16.dp)) {
        when (view) {
            is BottomView.Details -> DetailsPanel(view.details, tap)
            is BottomView.Install -> InstallPanel(view.panel, tap)
            is BottomView.Keyboard -> KeyboardPanel(view.keyboard, tap)
            is BottomView.Downloads -> DownloadsStrip(view.strip, tap)
            is BottomView.Console -> ConsolePanel(view.console, tap)
            BottomView.Empty -> Unit
        }
    }
}

// ---------- the game under the cursor ----------

@Composable
private fun DetailsPanel(d: DetailsModel, tap: (TapTarget) -> Unit) {
    Row(Modifier.fillMaxSize().testTag("bottom:details"), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        // The turntable's place (the 3D stage fills it later): the box art meanwhile.
        Box(Modifier.size(212.dp, 234.dp).testTag("bottom:turntable"), contentAlignment = Alignment.BottomCenter) {
            CoverArt(d.item, Modifier.size(170.dp, 220.dp), corner = 4.dp)
        }
        Column(Modifier.fillMaxHeight().weight(1f)) {
            Text(d.eyebrow.uppercase(), style = Retro.eyebrow, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(d.title, color = Retro.text, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            d.subtitle?.let { Text(it, color = Retro.text2, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(10.dp))
            Text(d.facts.joinToString(" · "), style = Retro.small, maxLines = 1)
            if (d.languages.isNotEmpty()) FactRow(RetroIcons.lang, d.languages.joinToString(", "))
            (d.installedIn?.let { "Installed in $it" } ?: d.installsTo?.let { "Installs to $it" })?.let { FactRow(RetroIcons.folder, it) }
            Spacer(Modifier.weight(1f))
            HoldAction(d.item.id, d.action, tap)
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
private fun InstallPanel(p: InstallPanelModel, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("bottom:install")) {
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
            val range = InstallPanelModel.shownVersions(versions.size, versions.indexOfFirst { it.selected })
            for (pair in versions.withIndex().toList().slice(range).chunked(2)) {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((i, v) in pair) VersionTileView(v, Modifier.weight(1f)) { tap(TapTarget.Version(i)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (p.others > 0) Text("+${p.others} other files", style = Retro.small.copy(color = Retro.text3))
        if (p.languages.isNotEmpty()) FactRow(RetroIcons.lang, p.languages.joinToString(", "))
        (p.installedIn?.let { "Installed in $it" } ?: p.installsTo?.let { "Installs to $it" })?.let { FactRow(RetroIcons.folder, it) }
        if (p.achievements) FactRow(RetroIcons.trophy, "Achievements")
        Spacer(Modifier.weight(1f))
        HoldAction(p.item.id, p.action, tap)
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
        Text(StoreSize.text(v.size), style = Retro.small)
    }
}

// ---------- Search: the keyboard ----------

@Composable
private fun KeyboardPanel(k: KeyboardModel, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("bottom:keyboard")) {
        // The best result, to open without going through the list.
        Box(Modifier.fillMaxWidth().height(64.dp)) {
            k.topResult?.let { top ->
                Row(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Retro.s1)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { tap(TapTarget.OpenGame(top.id)) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CoverArt(top, Modifier.size(36.dp, 48.dp))
                    Column(Modifier.weight(1f)) {
                        Text(top.parts.full, color = Retro.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (k.resultCount > 1) "${k.resultCount} games" else "1 game", style = Retro.small)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        for ((r, row) in k.keys.withIndex()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                for ((c, key) in row.withIndex()) {
                    val focused = k.focus == r to c
                    val wide = key == "sp" || key == "go"
                    KeyView(key, focused, if (wide) Modifier.width(if (key == "sp") 300.dp else 120.dp) else Modifier.width(46.6.dp)) {
                        tap(TapTarget.Key(key))
                    }
                }
            }
        }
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
    Column(Modifier.fillMaxSize().testTag("bottom:downloads"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in range) {
            val item = s.items[i]
            StripRow(item, focused = i == s.focused) { tap(TapTarget.DownloadItem(item.item.id, open = false)) }
        }
        if (hold && current != null) {
            Spacer(Modifier.weight(1f))
            HoldAction(current.item.id, ActionState.Queued(0), tap, cancelLabel = "Hold to cancel")
        }
    }
}

@Composable
private fun StripRow(item: StripItem, focused: Boolean, onTap: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(shape).background(if (focused) Retro.s2 else Retro.s1)
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier)
            .testTag("bottom:strip-row")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverArt(item.item, Modifier.size(30.dp, 40.dp))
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

@Composable
private fun ConsolePanel(c: ConsolePanelModel, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("bottom:console")) {
        Text(c.name.uppercase(), style = Retro.eyebrow)
        Text("${c.count} games", color = Retro.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        (c.game?.installsTo ?: c.folder)?.let { FactRow(RetroIcons.folder, "Installs to $it") }
        Spacer(Modifier.height(16.dp))
        c.game?.let { g ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CoverArt(g.item, Modifier.size(96.dp, 128.dp))
                Column {
                    Text(g.title, color = Retro.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    g.subtitle?.let { Text(it, color = Retro.text2, fontSize = 14.sp, maxLines = 1) }
                    Text(g.facts.joinToString(" · "), style = Retro.small)
                }
            }
            Spacer(Modifier.weight(1f))
            HoldAction(g.item.id, g.action, tap)
        }
    }
}

// ---------- hold-to-Get, hold-to-Cancel ----------

/**
 * The action on the bottom screen: Get after a hold, Cancel after a hold while it downloads or waits, nothing for an
 * installed game. A brush (shorter than the hold) does nothing and says to keep holding, for [KEEP_HOLDING_MS]. The
 * panel stays while the pad moves to another game: a new game or action under it starts afresh (no press, fill or
 * "Keep holding" carried over), and a hold under way when it changes is dropped (holdToConfirm's doc).
 */
@Composable
private fun HoldAction(id: String, action: ActionState, tap: (TapTarget) -> Unit, cancelLabel: String? = null) {
    val target = when (action) {
        is ActionState.Get -> TapTarget.Get(id)
        is ActionState.Progress, is ActionState.Queued -> TapTarget.Cancel(id)
        ActionState.Installed, ActionState.Checking -> null
    }
    if (target == null) {
        ActionPill(action, ActionSize.PANEL, Modifier.fillMaxWidth())
        return
    }
    key(id, target) { HoldTarget(action, target, tap, cancelLabel) }
}

@Composable
private fun HoldTarget(action: ActionState, target: TapTarget, tap: (TapTarget) -> Unit, cancelLabel: String?) {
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
                ActionPill(action, ActionSize.PANEL, Modifier.fillMaxWidth())
            }
        }
        Text(
            when {
                keep -> "Keep holding"
                target is TapTarget.Get -> "Hold to get"
                cancelLabel == null -> "Hold to cancel"
                else -> ""
            },
            style = Retro.small.copy(color = if (keep) Retro.accent else Retro.text3), modifier = Modifier.padding(top = 4.dp),
        )
    }
}
