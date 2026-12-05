package com.santiifm.milou.store.ui.parts

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/** Removing's colour: the confirmation's Remove (#24). */
val RemoveRed = Color(0xFFFF7A6B)

/**
 * A game's Remove, next to its action (#24): a ghost button with the trash glyph, [height] as the action's. [key]: with
 * the X glyph, where X removes (the Library shelf). A tap only asks: the confirmation shows what goes first.
 */
@Composable
fun RemoveButton(height: Dp, focused: Boolean, modifier: Modifier = Modifier, key: Boolean = false, onTap: () -> Unit) {
    val shape = RoundedCornerShape(height / 2)
    Row(
        modifier.height(height)
            .border(if (focused) 2.dp else 1.dp, if (focused) Retro.focus else Retro.line, shape)
            .clip(shape)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // "X Remove" where X removes (the bottom panel's narrow column); the trash glyph elsewhere.
        if (key) KeyGlyph("X") else Icon(RetroIcons.trash, Retro.text2, 18.dp)
        Text("Remove", color = Retro.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
