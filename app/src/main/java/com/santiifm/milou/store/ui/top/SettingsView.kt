package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.SettingsSection
import com.santiifm.milou.store.state.SettingsTap
import com.santiifm.milou.store.state.SettingsValues
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/**
 * The settings page on the top screen, over the whole store: the sections as tabs (L1/R1) where the store's tabs are,
 * then the section's rows. The cursor is the state's ([SettingsModel.focus]); a tap on a row does what A does, a tap
 * on a slider's or a choice's arrows steps it.
 */
@Composable
fun SettingsView(m: SettingsModel, onTap: (TapTarget) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Retro.bg).testTag("settings")
            .clickable(remember { MutableInteractionSource() }, indication = null) { },
    ) {
        SettingsHeader(m.section, onTap)
        val list = rememberLazyListState()
        LaunchedEffect(m.section, m.focus) {
            // Two rows above the cursor stay in sight.
            list.animateScrollToItem((m.focus - 2).coerceAtLeast(0))
        }
        if (m.empty != null) {
            Text(m.empty, style = Retro.body, modifier = Modifier.padding(horizontal = 36.dp, vertical = 24.dp))
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(m.rows, key = { _, r -> r.key }) { i, r ->
                val focused = i == m.focus
                SettingRow(r, focused, onTap)
                if (focused) {
                    val line = m.notice ?: removalLine(m)
                    line?.let { Text(it, color = Retro.accent, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 4.dp)) }
                }
            }
        }
    }
}

/** Under a system file: what A does now. */
private fun removalLine(m: SettingsModel): String? = when {
    m.removing -> "Looking at what goes..."
    m.removal == null -> null
    m.removal.blocked != null -> m.removal.blocked
    else -> "A removes ${m.removal.goes.size} ${if (m.removal.goes.size == 1) "file" else "files"} " +
        "(${StoreSize.text(m.removal.goes.sumOf { it.second })}); B keeps it"
}

@Composable
private fun SettingsHeader(section: SettingsSection, onTap: (TapTarget) -> Unit) {
    Box(Modifier.fillMaxWidth().height(44.dp).background(Color.Black).padding(start = 18.dp, end = 14.dp)) {
        Text(
            "Settings", color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Row(Modifier.align(Alignment.Center).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            KeyGlyph("L1", Modifier.padding(horizontal = 6.dp))
            for (s in SettingsSection.entries) {
                val on = s == section
                Box(
                    Modifier.fillMaxHeight().testTag("settings:section:${s.name}")
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(SettingsTap.Section(s)) }
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        s.title, fontSize = 13.sp, maxLines = 1,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) Retro.text else Color(0xFF9A9AA4),
                        modifier = Modifier.align(Alignment.Center),
                    )
                    if (on) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).fillMaxWidth().height(3.dp)
                                .clip(RoundedCornerShape(2.dp)).background(Retro.accent),
                        )
                    }
                }
            }
            KeyGlyph("R1", Modifier.padding(horizontal = 6.dp))
        }
        Row(
            Modifier.align(Alignment.CenterEnd).testTag("settings:close")
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(SettingsTap.Close) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Close", color = Retro.text2, fontSize = 13.sp)
            KeyGlyph("B")
        }
    }
}

@Composable
private fun SettingRow(r: SettingRowModel, focused: Boolean, onTap: (TapTarget) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(shape)
            .background(if (focused) Retro.s2 else Color.Transparent)
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier)
            .testTag("settings:row:${r.key}")
            .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(SettingsTap.Row(r.key)) }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            r.title, color = if (r.dim) Retro.text3 else Retro.text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        when (r.mark) {
            SettingMark.OK -> Icon(RetroIcons.check, Retro.ok, 16.dp)
            SettingMark.ATTENTION -> Box(Modifier.size(8.dp).clip(CircleShape).background(Retro.accent).testTag("settings:attention"))
            SettingMark.BUSY -> CircularProgressIndicator(Modifier.size(16.dp), color = Retro.accent, strokeWidth = 2.dp)
            null -> Unit
        }
        when (r.kind) {
            SettingKind.TOGGLE -> Switch(r.on)
            SettingKind.SLIDER -> Slider(r, onTap)
            SettingKind.CHOICE -> Row(verticalAlignment = Alignment.CenterVertically) {
                Arrow("‹") { onTap(SettingsTap.Step(r.key, -1)) }
                Text(
                    r.value.orEmpty(), color = if (r.own) Retro.accent else Retro.text2, fontSize = 14.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.width(200.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Arrow("›") { onTap(SettingsTap.Step(r.key, 1)) }
            }
            SettingKind.ACTION, SettingKind.INFO -> r.value?.let {
                Text(it, color = Retro.text2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(320.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

/** An on/off switch, drawn: amber with the knob right when on. */
@Composable
fun Switch(on: Boolean, modifier: Modifier = Modifier, width: Int = 40) {
    val h = width * 0.55f
    Box(
        modifier.width(width.dp).height(h.dp).clip(RoundedCornerShape((h / 2).dp))
            .background(if (on) Retro.accent else Retro.s3),
    ) {
        Box(
            Modifier.align(if (on) Alignment.CenterEnd else Alignment.CenterStart).padding(3.dp)
                .size((h - 6).dp).clip(CircleShape).background(if (on) Retro.onAccent else Retro.text2),
        )
    }
}

/** The volume: its steps as notches, filled up to the step; the arrows step it. */
@Composable
private fun Slider(r: SettingRowModel, onTap: (TapTarget) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Arrow("‹") { onTap(SettingsTap.Step(r.key, -1)) }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..SettingsValues.MUSIC_VOLUME_MAX) {
                Box(
                    Modifier.width(12.dp).height(14.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (i <= r.step) (if (r.dim) Retro.text3 else Retro.accent) else Retro.s3),
                )
            }
        }
        Text(r.value.orEmpty(), color = Retro.text2, fontSize = 14.sp, modifier = Modifier.width(26.dp).padding(start = 6.dp))
        Arrow("›") { onTap(SettingsTap.Step(r.key, 1)) }
    }
}

@Composable
private fun Arrow(glyph: String, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = Retro.text2, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.width(2.dp))
}
