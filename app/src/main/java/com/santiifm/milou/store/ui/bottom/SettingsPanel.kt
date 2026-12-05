package com.santiifm.milou.store.ui.bottom

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.RemovalAsk
import com.santiifm.milou.store.state.SettingsTap
import com.santiifm.milou.store.state.SettingsValues
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.top.SettingKind
import com.santiifm.milou.store.ui.top.SettingRowModel
import com.santiifm.milou.store.ui.top.SettingsModel
import com.santiifm.milou.store.ui.top.Switch
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.ui.companion.holdFill
import com.santiifm.milou.ui.companion.holdToConfirm

/*
 * The settings page's bottom screen: the row under the cursor, large enough to set by touch (a switch, the volume's
 * notches, a choice's arrows), with what it does; a system file's removal plan with hold-to-remove; a credit's lines.
 * Like the rest of the bottom screen, it only sends taps.
 */

@Composable
fun SettingsPanel(m: SettingsModel, tap: (TapTarget) -> Unit) {
    val r = m.focused
    Column(Modifier.fillMaxSize().testTag("bottom:settings")) {
        Text(m.section.title.uppercase(), style = Retro.eyebrow, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        if (r == null) {
            m.empty?.let { Text(it, style = Retro.body) }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.title, color = Retro.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (r.kind == SettingKind.TOGGLE) {
                Box(Modifier.testTag("bottom:settings:switch").clickable(remember { MutableInteractionSource() }, indication = null) {
                    tap(SettingsTap.Row(r.key))
                }) { Switch(r.on, width = 64) }
            }
        }
        if (r.kind != SettingKind.TOGGLE && r.kind != SettingKind.SLIDER) r.value?.let {
            Text(it, color = if (r.own) Retro.accent else Retro.text2, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        when (r.kind) {
            SettingKind.SLIDER -> BigSlider(r, tap)
            SettingKind.CHOICE -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PanelButton("Previous", Modifier.weight(1f)) { tap(SettingsTap.Step(r.key, -1)) }
                PanelButton("Next", Modifier.weight(1f)) { tap(SettingsTap.Step(r.key, 1)) }
            }
            else -> Unit
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
            val removal = m.removal
            if (removal != null) RemovalPlanView(removal, tap)
            else Text(
                r.help, style = Retro.body,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
}

/** The volume: ten notches to tap, and the arrows. */
@Composable
private fun BigSlider(r: SettingRowModel, tap: (TapTarget) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PanelButton("-", Modifier.width(56.dp)) { tap(SettingsTap.Step(r.key, -1)) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..SettingsValues.MUSIC_VOLUME_MAX) {
                Box(
                    Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (i <= r.step) (if (r.dim) Retro.text3 else Retro.accent) else Retro.s3)
                        .testTag("bottom:settings:notch")
                        .clickable(remember { MutableInteractionSource() }, indication = null) { tap(SettingsTap.Step(r.key, i - r.step)) },
                )
            }
        }
        Text(r.value.orEmpty(), color = Retro.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
        PanelButton("+", Modifier.width(56.dp)) { tap(SettingsTap.Step(r.key, 1)) }
    }
}

/** What goes and what stays, then hold-to-remove (600 ms, as Get and Cancel on this screen). */
@Composable
private fun RemovalPlanView(plan: RemovalAsk, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Goes", style = Retro.eyebrow)
            for ((path, size) in plan.goes) Text("$path · ${StoreSize.text(size)}", style = Retro.small, maxLines = 2)
            if (plan.stays.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Stays", style = Retro.eyebrow)
                for ((path, why) in plan.stays) Text("$path ($why)", style = Retro.small, maxLines = 2)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (plan.blocked != null) {
            Text(plan.blocked, color = Retro.accent, fontSize = 14.sp)
        } else {
            var pressed by remember { mutableStateOf(false) }
            val fill = holdFill(pressed)
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(Retro.s2)
                    .testTag("bottom:settings:remove")
                    .holdToConfirm(
                        enabled = true,
                        onPressed = { pressed = it },
                        onHeld = { tap(SettingsTap.ConfirmRemoval) },
                        onTooShort = {},
                    ),
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fill()).background(Retro.accent.copy(alpha = 0.35f)))
                Text(
                    "Hold to remove", color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun PanelButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(Retro.s2)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
