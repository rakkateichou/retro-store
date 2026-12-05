package com.santiifm.milou.ui.companion

import androidx.activity.ComponentActivity
import com.santiifm.milou.ui.theme.MilouTheme
import com.santiifm.milou.store.screen2.CompanionHost as SecondScreenHost

/** Milou r: the old UI's companion on the second screen, through the shared window plumbing in `store/screen2`. */
object CompanionHost {
    /** Puts the companion of [vm] on the second screen for [activity]'s lifetime. Call in onCreate. */
    fun attach(activity: ComponentActivity, vm: CompanionViewModel): SecondScreenHost =
        SecondScreenHost.attach(activity, vm) { MilouTheme { CompanionScreen(vm) } }
}
