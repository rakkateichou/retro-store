package com.santiifm.milou.data.library

import android.content.Context
import android.content.pm.PackageManager

/**
 * Milou r: Cocoon (the Thor's frontend). It can't be told that a game went: it keeps listing a removed game until
 * "Rescan games" in its settings, so a removal's confirmation says so when Cocoon is installed (research `removal`,
 * section 5). Seeing it needs the manifest's `<queries>`.
 */
object Cocoon {
    const val PACKAGE = "rip.moth.cocoonshell"

    /** The confirmation's line, when Cocoon is installed. */
    const val REMOVAL_NOTE = "Cocoon keeps listing it until you run Rescan games there."

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
