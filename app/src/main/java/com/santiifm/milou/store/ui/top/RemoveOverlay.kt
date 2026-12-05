package com.santiifm.milou.store.ui.top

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.state.RemoveCardModel
import com.santiifm.milou.store.state.RemoveLine
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.parts.RemoveRed
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/**
 * A removal's confirmation on the top screen (#24): over everything, in the store's own window (no dialog, so no
 * touch-mode trouble), the cursor in the store's state. The plan: what goes, what stays and why, the downloads it
 * cancels, Cocoon's line; Keep (where the cursor starts, and B) and Remove, one press right. A tap beside the card keeps.
 */
@Composable
fun RemoveOverlay(m: RemoveCardModel, onTap: (TapTarget) -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xD9000000)).testTag("remove:overlay")
            .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(RemoveTap.Keep) },
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier.width(560.dp).heightIn(max = 440.dp).clip(shape).background(Retro.s1).border(1.dp, Retro.line, shape)
                .clickable(remember { MutableInteractionSource() }, indication = null) { }
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(RetroIcons.trash, RemoveRed, 22.dp)
                Text(m.title, color = Retro.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(0.dp))) {
                for (line in m.lines) RemoveLineText(line)
            }
            m.error?.let { Text(it, color = RemoveRed, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)) }
            m.message?.let { Text(it, color = Retro.text, fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (m.message != null) {
                    CardButton("OK", focused = true, "remove:ok") { onTap(RemoveTap.Keep) }
                } else {
                    CardButton("Keep", focused = !m.onRemove, "remove:keep", glyph = "B") { onTap(RemoveTap.Keep) }
                    if (m.canRemove || m.busy || m.planning) {
                        CardButton(
                            if (m.retry) "Retry" else "Remove", focused = m.onRemove, "remove:confirm",
                            danger = true, enabled = m.canRemove,
                        ) { m.plan?.let { onTap(RemoveTap.Confirm(it)) } }
                    }
                }
            }
        }
    }
}

/** A line of the plan, drawn by what it is. */
@Composable
internal fun RemoveLineText(line: RemoveLine) {
    when (line.kind) {
        RemoveLine.Kind.CHANGED -> Text(line.text, color = Retro.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, modifier = Modifier.padding(bottom = 6.dp))
        RemoveLine.Kind.GOES -> Text(line.text, color = Retro.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        RemoveLine.Kind.PATH -> Text(line.text, style = Retro.small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
        RemoveLine.Kind.KEPT -> Text(line.text, style = Retro.small, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        RemoveLine.Kind.NOTE -> Text(line.text, style = Retro.small.copy(color = Retro.text3), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun CardButton(
    label: String,
    focused: Boolean,
    tag: String,
    glyph: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
    onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.height(44.dp).widthIn(min = 120.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier)
            .clip(shape)
            .background(if (danger) RemoveRed else Retro.s3)
            .testTag(tag)
            .semantics { selected = focused }
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onTap)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        glyph?.let { KeyGlyph(it) }
        Text(label, color = if (danger) Color(0xFF2A0B07) else Retro.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
