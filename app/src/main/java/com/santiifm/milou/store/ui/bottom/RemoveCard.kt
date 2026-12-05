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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.store.state.RemoveCardModel
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.ActionSize
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.RemoveRed
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons
import com.santiifm.milou.store.ui.top.RemoveLineText
import com.santiifm.milou.ui.companion.KEEP_HOLDING_MS
import com.santiifm.milou.ui.companion.holdFill
import com.santiifm.milou.ui.companion.holdToConfirm
import kotlinx.coroutines.delay

/**
 * A removal's confirmation on the bottom screen (#24): an inline card in the panel, never a window (this screen's
 * window never takes the focus; CompanionWindowRulesTest). The plan as the top screen shows it, then Keep (a tap) and
 * "Hold to remove": like everything that starts or stops a download here, it acts after a 600 ms hold, and a brush
 * says to keep holding. After a removal that left files behind, the message and OK.
 */
@Composable
internal fun RemoveCard(m: RemoveCardModel, tap: (TapTarget) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("bottom:remove")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(RetroIcons.trash, RemoveRed, 22.dp)
            Text(m.title, color = Retro.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            for (line in m.lines) RemoveLineText(line)
        }
        m.error?.let { Text(it, color = RemoveRed, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
        m.message?.let { Text(it, color = Retro.text, fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(12.dp))
        if (m.message != null) {
            CardTap("OK", Modifier.fillMaxWidth().testTag("bottom:remove-ok")) { tap(RemoveTap.Keep) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardTap("Keep", Modifier.weight(1f).testTag("bottom:remove-keep")) { tap(RemoveTap.Keep) }
                val plan = m.plan
                val label = if (m.retry) "Hold to retry" else "Hold to remove"
                when {
                    // A new plan (the library changed) is a new hold: one under way confirms nothing.
                    plan != null && m.canRemove -> key(plan) { HoldRemove(plan, label, Modifier.weight(1.4f), tap) }
                    m.busy || m.planning -> RemovePill(label, Modifier.weight(1.4f).alpha(0.45f))
                }
            }
        }
    }
}

/** Keep and OK: a plain tap, as tall as the panel's action. */
@Composable
private fun CardTap(label: String, modifier: Modifier, onTap: () -> Unit) {
    val shape = RoundedCornerShape(ActionSize.PANEL.height / 2)
    Box(
        modifier.height(ActionSize.PANEL.height).clip(shape).background(Retro.s2).border(1.dp, Retro.line, shape)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Retro.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun RemovePill(label: String, modifier: Modifier) {
    Box(
        modifier.height(ActionSize.PANEL.height).clip(RoundedCornerShape(ActionSize.PANEL.height / 2)).background(RemoveRed),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color(0xFF2A0B07), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** "Hold to remove": confirms [plan] after the hold; a brush shows "Keep holding" for a moment. */
@Composable
private fun HoldRemove(plan: RemovalPlan, label: String, modifier: Modifier, tap: (TapTarget) -> Unit) {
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
    Box(
        modifier.testTag("bottom:remove-hold").clip(RoundedCornerShape(ActionSize.PANEL.height / 2))
            .holdToConfirm(true, onPressed = { pressed = it; if (it) keep = false }, onHeld = { tap(RemoveTap.Confirm(plan)) }, onTooShort = { brushes++ })
            .drawWithContent {
                drawContent()
                drawRect(Color(0x47000000), size = Size(size.width * fill(), size.height))
            },
    ) { RemovePill(if (keep) "Keep holding" else label, Modifier.fillMaxWidth()) }
}
