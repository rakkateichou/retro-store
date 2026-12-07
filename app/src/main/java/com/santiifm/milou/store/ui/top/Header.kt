package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.model.ConsoleFilter
import com.santiifm.milou.store.model.ConsoleBrowse
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.model.DownloadPhase
import com.santiifm.milou.store.model.GameDownload
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.parts.ProgressRing
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/**
 * What the header shows in the tabs' place, by the page under the game pages (the mockup's base()): Search's field
 * while Search is open, also under a game opened from it; a console's chip, its game count and Back on its page (and
 * under its games); the tabs otherwise.
 */
sealed interface HeaderMode {
    data object Tabs : HeaderMode
    /** [onTop]: no game page over it (the field's focus shows only then). */
    data class Search(val page: Page.SearchPage, val onTop: Boolean) : HeaderMode
    /** [count]: the console's games, 0 until the consoles are loaded. */
    data class Console(val name: String, val count: Int) : HeaderMode

    companion object {
        fun of(state: StoreState): HeaderMode = when (val base = state.base) {
            is Page.SearchPage -> Search(base, state.top === base)
            is Page.ConsolePage -> state.data.console(base.consoleId).let { c ->
                Console(c?.name ?: ObjectFormat.displayName(base.consoleId), c?.gameCount ?: 0)
            }
            else -> Tabs
        }
    }
}

/**
 * The top screen's header: the logo, then by [HeaderMode] the tabs (L1/R1) with the downloads ring on Downloads and
 * Search (Y), Search's field ([searchField]), or a console's chip. No rail.
 */
@Composable
fun Header(state: StoreState, onTap: (TapTarget) -> Unit, searchField: @Composable (HeaderMode.Search) -> Unit = {}) {
    val mode = HeaderMode.of(state)
    Box(Modifier.fillMaxWidth().height(52.dp)) {
        Box(Modifier.fillMaxWidth().height(8.dp).offset(y = 44.dp).background(Brush.verticalGradient(listOf(Color.Black, Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(44.dp).background(Color.Black).padding(start = 18.dp, end = 14.dp)) {
            Row(
                Modifier.align(Alignment.CenterStart).fillMaxHeight()
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.TabTarget(Tab.STORE)) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Image(RetroIcons.logo, contentDescription = null, modifier = Modifier.size(24.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Retro.text)) { append("Retro") }
                        withStyle(SpanStyle(color = Color(0xD9FFFFFF))) { append(" Store") }
                    },
                    fontSize = 16.sp,
                )
            }
            when (mode) {
                is HeaderMode.Search -> Box(Modifier.padding(start = 154.dp).align(Alignment.CenterStart)) { searchField(mode) }
                is HeaderMode.Console -> Box(Modifier.padding(start = 154.dp).align(Alignment.CenterStart)) { ConsoleField(mode, onTap, (state.top as? Page.ConsolePage)?.let { state.data.consolePages[it.consoleId]?.browse ?: ConsoleBrowse() }) }
                HeaderMode.Tabs -> {
                    Tabs(state, onTap, Modifier.align(Alignment.Center))
                    SearchButton(Modifier.align(Alignment.CenterEnd)) { onTap(TapTarget.Search) }
                }
            }
        }
    }
}

@Composable
private fun Tabs(state: StoreState, onTap: (TapTarget) -> Unit, modifier: Modifier) {
    val ring = downloadsRing(state.data.downloads)
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        KeyGlyph("L1", Modifier.padding(horizontal = 8.dp))
        for (tab in Tab.entries) {
            val on = tab == state.tab
            Box(
                Modifier.fillMaxHeight().testTag("tab:${tab.name}")
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.TabTarget(tab)) }
                    .padding(horizontal = 13.dp),
            ) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        tab.title, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) Retro.text else Color(0xFF9A9AA4),
                    )
                    if (tab == Tab.DOWNLOADS && ring != null) ProgressRing(ring)
                }
                if (on) TabUnderline()
            }
        }
        KeyGlyph("R1", Modifier.padding(horizontal = 8.dp))
    }
}

/**
 * The selected tab's bar, under its label (the header's tabs and Settings' sections). It takes the tab's size and never
 * sets it: a bar filling the width the row offers made the tab as wide as all the row had left, which put L1 over the
 * title on the left and left the other tabs and R1 no room.
 */
@Composable
internal fun BoxScope.TabUnderline() {
    Box(Modifier.matchParentSize().padding(bottom = 3.dp), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Retro.accent))
    }
}

/** A console's page in the field's place: the console as a chip, how many games it has, and Back. */
@Composable
private fun ConsoleField(mode: HeaderMode.Console, onTap: (TapTarget) -> Unit, browse: ConsoleBrowse?) {
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(16.dp)).background(Retro.s2).testTag("header:console")
            .padding(start = 13.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(RetroIcons.search, Retro.text2, 17.dp)
        Box(Modifier.height(24.dp).clip(RoundedCornerShape(12.dp)).background(Retro.text).padding(horizontal = 11.dp)) {
            Text(mode.name, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.weight(1f))
        if (browse != null) {
            BrowseChip("L3", browse.sort.label) { onTap(TapTarget.CycleSort) }
            BrowseChip("R3", browse.filter.label) { onTap(TapTarget.CycleFilter) }
        }
        if (mode.count > 0 && (browse == null || browse.filter == ConsoleFilter.ALL)) Text(if (mode.count == 1) "1 game" else "${mode.count} games", color = Retro.text2, fontSize = 13.sp)
        Row(
            Modifier.clip(RoundedCornerShape(12.dp))
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Back", color = Retro.text2, fontSize = 13.sp)
            KeyGlyph("B")
        }
    }
}

@Composable
private fun BrowseChip(key: String, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxHeight().clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        KeyGlyph(key)
        Text(label, color = Retro.text, fontSize = 13.sp)
    }
}

@Composable
private fun SearchButton(modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Retro.s2)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(RetroIcons.search, Retro.text2, 16.dp)
        Text("Search", color = Retro.text2, fontSize = 14.sp)
        KeyGlyph("Y")
    }
}

/** The ring's fill: every running and waiting download's bytes together; null when nothing is under way. */
fun downloadsRing(downloads: List<GameDownload>): Float? {
    val open = downloads.filter { it.open }
    if (open.isEmpty()) return null
    val total = open.sumOf { it.totalBytes }
    if (total <= 0) return open.map { it.progress }.average().toFloat()
    val done = open.sumOf { if (it.phase == DownloadPhase.QUEUED) 0L else it.doneBytes }
    return (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
}
