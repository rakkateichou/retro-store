package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.santiifm.milou.store.stage.World
import com.santiifm.milou.store.model.ObjectFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.Stage
import com.santiifm.milou.store.state.RemoveCardModel
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.ui.theme.Retro

/** The top screen: the stage, the page over it, the header. Drawn from [state] alone; taps go to [dispatch]. */
@Composable
fun StoreTopScreen(state: StoreState, stage: Stage, dispatch: (StoreInput) -> Unit) {
    val scene = remember(state) { Scenes.of(state) }
    val onTap = remember(dispatch) { { t: com.santiifm.milou.store.state.TapTarget -> dispatch(StoreInput.Tap(t)) } }
    Box(Modifier.fillMaxSize().background(Retro.bg)) {
        stage.Content(scene, onTap, Modifier.fillMaxSize())
        if (scene.world == World.DOWNLOADS && scene.page == null && !scene.covered) {
            val row = scene.rows.getOrNull(scene.row)
            val game = row?.objects?.getOrNull(row.col)
            if (row != null && game != null) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.9f).padding(bottom = 27.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(row.title.uppercase(), style = Retro.eyebrow)
                    Text(game.item.parts.full, color = Retro.text, fontSize = 23.sp, lineHeight = 25.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(ObjectFormat.shortName(game.item.consoleId), game.caption).filter { it.isNotBlank() }.joinToString(" · "),
                        style = Retro.small, maxLines = 1)
                }
            }
        }
        SideEffect { stage.pulls { dispatch(StoreInput.Pull(it)) } }
        state.gamePage?.let { page ->
            GamePageView(GamePageModel.of(state, page), scene.page, onTap, dispatch, showObject = !stage.drawsPage,
                trail = scene.pageTrail, pageDepth = scene.pageDepth)
        }
        Header(state, onTap) { SearchField(it.page, onTap, it.onTop) }
        SettingsModel.of(state)?.let { SettingsView(it, onTap) }
        state.remove?.let { RemoveOverlay(remember(it) { RemoveCardModel.of(it) }, onTap) }
        // Over everything, the header too: nothing is drawn over the player.
        MediaViewer(state, dispatch)
    }
}
