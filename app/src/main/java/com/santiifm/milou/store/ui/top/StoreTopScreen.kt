package com.santiifm.milou.store.ui.top

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.santiifm.milou.store.stage.Scenes
import com.santiifm.milou.store.stage.Stage
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.state.Tab
import com.santiifm.milou.store.ui.theme.Retro

/** The top screen: the stage, the page over it, the header. Drawn from [state] alone; taps go to [dispatch]. */
@Composable
fun StoreTopScreen(state: StoreState, stage: Stage, dispatch: (StoreInput) -> Unit) {
    val scene = remember(state) { Scenes.of(state) }
    val onTap = remember(dispatch) { { t: com.santiifm.milou.store.state.TapTarget -> dispatch(StoreInput.Tap(t)) } }
    Box(Modifier.fillMaxSize().background(Retro.bg)) {
        stage.Content(scene, onTap, Modifier.fillMaxSize())
        if (state.data.loaded && state.tab == Tab.STORE && state.data.shelves.isEmpty() && state.data.featured.isEmpty()) {
            Text("No games yet", style = Retro.body, modifier = Modifier.align(Alignment.Center))
        }
        Header(state, onTap)
    }
}
