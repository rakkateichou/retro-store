package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
 * The top screen's header: the logo, the tabs (L1/R1) with the downloads ring on Downloads, and Search (Y). No rail.
 * While Search is open, its field takes the tabs' place ([searchField]).
 */
@Composable
fun Header(state: StoreState, onTap: (TapTarget) -> Unit, searchField: @Composable () -> Unit = {}) {
    val searching = state.top is Page.SearchPage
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
            if (searching) {
                Box(Modifier.padding(start = 154.dp).align(Alignment.CenterStart)) { searchField() }
            } else {
                Tabs(state, onTap, Modifier.align(Alignment.Center))
                SearchButton(Modifier.align(Alignment.CenterEnd)) { onTap(TapTarget.Search) }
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
                if (on) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).fillMaxWidth().height(3.dp)
                            .clip(RoundedCornerShape(2.dp)).background(Retro.accent),
                    )
                }
            }
        }
        KeyGlyph("R1", Modifier.padding(horizontal = 8.dp))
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
