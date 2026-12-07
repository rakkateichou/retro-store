package com.santiifm.milou.store

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.santiifm.milou.store.screen2.CompanionHost
import com.santiifm.milou.store.screen2.CompanionSource
import com.santiifm.milou.store.stage3d.turntable.Turntable3d
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.StoreState
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.state.GameMedia
import com.santiifm.milou.store.ui.bottom.LocalTurntable
import com.santiifm.milou.store.ui.bottom.StoreBottomScreen
import com.santiifm.milou.store.ui.bottom.PreloadStoreShots
import com.santiifm.milou.store.ui.theme.CoverSource
import com.santiifm.milou.store.ui.theme.Retro
import com.santiifm.milou.store.ui.theme.RetroStoreTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The store's bottom screen: on the second screen while the store is in front and [enabled] (the second-screen switch
 * in Settings); Cocoon's bottom screen is back when the store leaves. The window never takes the focus, so the
 * controller stays on the top screen; taps come back as inputs through [dispatch].
 */
object StoreBottom {
    fun attach(
        activity: ComponentActivity,
        enabled: StateFlow<Boolean>,
        state: StateFlow<StoreState>,
        covers: CoverSource?,
        pictures: (suspend (StoreItem.OfGame) -> GameMedia?)? = null,
        dispatch: (StoreInput) -> Unit,
    ): CompanionHost {
        // The details panel's turntable in 3D (the box art when Filament can't start).
        val turntable = Turntable3d.Factory(covers ?: CoverSource { _, _ -> null })
        return CompanionHost.attach(activity, Source(enabled), backgroundArgb = Retro.bg.toArgb()) {
            val s by state.collectAsStateWithLifecycle()
            if (pictures != null) PreloadStoreShots(s, pictures, dispatch)
            RetroStoreTheme(covers) {
                CompositionLocalProvider(LocalTurntable provides turntable) { StoreBottomScreen(s, dispatch) }
            }
        }
    }

    /** The store's bottom screen has no Hide of its own: only the switch turns it off. */
    private class Source(override val enabled: StateFlow<Boolean>) : CompanionSource {
        override val hidden: StateFlow<Boolean> = MutableStateFlow(false)
        override fun onForeground() = Unit
        override fun onBackground(recreating: Boolean) = Unit
    }
}
