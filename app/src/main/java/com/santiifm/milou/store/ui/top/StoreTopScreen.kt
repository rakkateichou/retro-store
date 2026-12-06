package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
        SideEffect { stage.pulls { dispatch(StoreInput.Pull(it)) } }
        state.gamePage?.let { page ->
            GamePageView(GamePageModel.of(state, page), scene.page, onTap, dispatch, showObject = !stage.drawsPage)
        }
        Header(state, onTap) { SearchField(it.page, onTap, it.onTop) }
        SettingsModel.of(state)?.let { SettingsView(it, onTap) }
        state.remove?.let { RemoveOverlay(remember(it) { RemoveCardModel.of(it) }, onTap) }
        // Over everything, the header too: nothing is drawn over the player.
        MediaViewer(state, dispatch)
    }
}
