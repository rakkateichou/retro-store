package com.santiifm.milou.store.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.model.StoreSize
import com.santiifm.milou.store.state.ActionState
import com.santiifm.milou.store.state.DlcListModel
import com.santiifm.milou.store.state.DlcRow
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/**
 * A PS Vita game's DLC (both screens): "DLC", why none can be got now when that is so, and the rows on the screen,
 * the cursor's ringed. A tap puts the cursor on a row ([TapTarget.DlcRow]); with [tapGets] (the top screen) a tap on
 * the cursor's row gets it, as a tap on the page's action does. The bottom screen gets only after a hold.
 */
@Composable
fun DlcRowsView(m: DlcListModel, rowHeight: Dp, tapGets: Boolean, onTap: (TapTarget) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.testTag("dlc"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("DLC", style = Retro.eyebrow, maxLines = 1)
        m.note?.let { Text(it, style = Retro.small.copy(color = Retro.text3), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        for (i in m.shown) {
            DlcRowView(m.rows[i], focused = i == m.focused, rowHeight) { onTap(TapTarget.DlcRow(i, tapGets)) }
        }
    }
}

@Composable
private fun DlcRowView(row: DlcRow, focused: Boolean, height: Dp, onTap: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().height(height).clip(shape).background(if (focused) Retro.s2 else Retro.s1)
            .then(if (focused) Modifier.border(2.dp, Retro.focus, shape) else Modifier)
            .testTag("dlc:row")
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            row.dlc.name, color = Retro.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        when (val a = row.action) {
            is ActionState.Get -> {
                if (focused) KeyGlyph("A")
                Text("Get", color = Retro.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            ActionState.Installed -> Icon(RetroIcons.check, Retro.ok, 14.dp)
            is ActionState.Progress -> Text("${(a.progress * 100).toInt()}%", color = Retro.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            is ActionState.Queued -> Icon(RetroIcons.clock, Retro.text2, 14.dp)
            ActionState.Checking, null -> Unit
        }
        Text(StoreSize.text(row.dlc.size), style = Retro.small)
    }
}
