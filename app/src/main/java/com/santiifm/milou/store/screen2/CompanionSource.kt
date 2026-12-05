package com.santiifm.milou.store.screen2

import kotlinx.coroutines.flow.StateFlow

/** What [CompanionHost] needs to know to show the window. */
interface CompanionSource {
    /** The Settings switch. */
    val enabled: StateFlow<Boolean>

    /** The Hide button, until Milou r next comes to the front. */
    val hidden: StateFlow<Boolean>

    fun onForeground()

    /** [recreating]: the activity stops for a configuration change, not because the user left. */
    fun onBackground(recreating: Boolean)
}
