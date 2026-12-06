package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.SceneObject
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.state.MediaInput
import com.santiifm.milou.store.state.RemoveTap
import com.santiifm.milou.store.state.TapTarget
import com.santiifm.milou.store.ui.parts.ActionPill
import com.santiifm.milou.store.ui.parts.ActionSize
import com.santiifm.milou.store.ui.parts.CoverArt
import com.santiifm.milou.store.ui.parts.DlcRowsView
import com.santiifm.milou.store.ui.parts.Icon
import com.santiifm.milou.store.ui.parts.KeyGlyph
import com.santiifm.milou.store.ui.parts.RemoveButton
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroIcons

/** The page column's left edge and top (the mockup's game page), its width, and its bottom (the media strip's). */
private const val COL_X = 410f
private const val COL_TOP = 62f
private const val COL_W = SceneLayout.W - COL_X - SceneLayout.PX
private const val COL_BOTTOM = 432f
private const val MAX_DESCRIPTION_LINES = 6

/**
 * A game's page over the dimmed world: the game standing on the left, the text column on the right. Taps outside the
 * column go back.
 */
@Composable
fun GamePageView(
    m: GamePageModel,
    obj: SceneObject?,
    onTap: (TapTarget) -> Unit,
    onMedia: (MediaInput) -> Unit = {},
    showObject: Boolean = true,
) {
    Box(
        Modifier.fillMaxSize().testTag("page")
            .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) },
    ) {
        // The game, standing in the page's light (the 3D stage stands its own object there instead).
        if (showObject) {
            val (w, h) = remember(m.item.id) { SceneLayout.size(m.item.consoleId, SizeMode.PAGE) }
            val x = SceneLayout.PX + (COL_X - 40f - SceneLayout.PX - w) / 2
            CoverArt(m.item, Modifier.offset(x.dp, (420f - h).dp).size(w.dp, h.dp).testTag("page:object"), corner = 4.dp)
            obj?.progress?.let { p ->
                Box(
                    Modifier.offset(x.dp, (420f - h).dp).size(w.dp, (h * (1f - p)).dp)
                        .background(androidx.compose.ui.graphics.Color(0xA6000000)),
                )
            }
            Box(Modifier.offset(0.dp, 420.dp).width(COL_X.dp).height(10.dp).background(Retro.s2))
        }
        // Where B goes back to (the mockup's "B Store").
        Row(
            Modifier.offset(36.dp, 50.dp).height(24.dp).testTag("page:back")
                .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Back) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KeyGlyph("B")
            Text(m.back, color = Retro.text2, fontSize = 13.sp, maxLines = 1)
        }

        Column(
            Modifier.offset(COL_X.dp, COL_TOP.dp).width(COL_W.dp).height((COL_BOTTOM - COL_TOP).dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) { },
        ) {
            Text(m.eyebrow.uppercase(), style = Retro.eyebrow, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            val big = m.title.length <= 22
            Text(
                m.title, color = Retro.text, fontSize = if (big) 31.sp else 26.sp, lineHeight = if (big) 34.sp else 30.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            m.subtitle?.let { Text(it, color = Retro.text2, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            m.meta?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = Retro.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (m.achievements) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(13.dp)).background(Retro.s2).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(RetroIcons.trophy, Retro.accent, 14.dp)
                    Text("Achievements", color = Retro.text2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(16.dp))
            // [✓ Installed] [Remove]: Remove is one press right, never where the cursor starts (#24). Neither has the
            // ring while the cursor is on the media strip.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.testTag("page:action")
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onTap(TapTarget.Get(m.item.id)) },
                ) { ActionPill(m.action, ActionSize.PAGE, focused = m.actionFocused && !m.onRemove, glyph = m.actionFocused && !m.onRemove) }
                if (m.removable) {
                    RemoveButton(ActionSize.PAGE.height, m.onRemove, Modifier.testTag("page:remove")) { onTap(RemoveTap.Ask(m.item.id)) }
                }
            }
            // A PS Vita game's DLC, between the action and the description.
            m.dlc?.let { DlcRowsView(it, 26.dp, tapGets = true, onTap = onTap, modifier = Modifier.padding(top = 12.dp)) }
            // The description takes the room left above the strip, in whole lines, 6 at most.
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
                m.description?.let {
                    val line = with(LocalDensity.current) { Retro.body.lineHeight.toDp() }
                    val lines = (maxHeight / line).toInt().coerceIn(0, MAX_DESCRIPTION_LINES)
                    if (lines > 0) Text(it, style = Retro.body, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("page:description"))
                }
            }
            m.strip?.let {
                Spacer(Modifier.height(12.dp))
                MediaStripView(it, COL_W, onMedia)
            }
        }
    }
}
