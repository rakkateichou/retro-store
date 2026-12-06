package com.santiifm.milou

import com.santiifm.milou.store.StoreActivity
import dagger.hilt.android.AndroidEntryPoint

/**
 * Milou r: the app is Retro Store. The launcher component stays `.MainActivity`, the one launchers and Cocoon keep for
 * the app, and it opens the store ([StoreActivity]). Upstream's screens stay in the sources, unreachable.
 */
@AndroidEntryPoint
class MainActivity : StoreActivity()
