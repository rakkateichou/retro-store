package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.state.Page
import com.santiifm.milou.store.state.SearchZone
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/**
 * Search's field in the header, typed from a keyboard (Megingiard, a hardware one) or the bottom screen's keys. Not a
 * text field: the text is the store's state, so the controller never has to get out of one. [onTop]: false under a
 * game opened from Search (the field stays, without its focus or caret).
 */
@Composable
fun SearchField(page: Page.SearchPage, onTap: (TapTarget) -> Unit, onTop: Boolean = true) {
    val shape = RoundedCornerShape(16.dp)
    val focus = when {
        !onTop -> Modifier
        page.zone == SearchZone.FIELD -> Modifier.border(2.dp, Retro.focus, shape)
        page.zone == SearchZone.KEYS -> Modifier.border(1.dp, Retro.accent, shape)
        else -> Modifier
    }
    val typing = onTop && page.zone != SearchZone.RESULTS
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(shape).background(Retro.s2).then(focus).testTag("search:field")
            .padding(start = 13.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(RetroIcons.search, Retro.text2, 17.dp)
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (page.query.isEmpty()) {
                if (typing) Caret()
                Text("Games, consoles, genres", color = Retro.text3, fontSize = 16.sp, maxLines = 1)
            } else {
                Text(page.query, color = Retro.text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                if (typing) Caret()
            }
        }
        Row(
            Modifier.clip(RoundedCornerShape(12.dp))
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Close", color = Retro.text2, fontSize = 13.sp)
            KeyGlyph("B")
        }
    }
}

@Composable
private fun Caret() {
    Box(Modifier.padding(horizontal = 1.dp).width(2.dp).height(18.dp).background(Retro.accent))
}
