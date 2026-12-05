package com.santiifm.milou.core.psn

import android.content.Intent

/** Milou r: Vita3K's Android apps and how to start them (research/vita.md 3.1). */
object Vita3k {
    /** ikhoeyZX's build, on the Thor: the only one with a DocumentsProvider, so the only one Retro Store installs into. */
    const val ZX = "org.vita3k.emulator.ikhoeyZX"
    const val OFFICIAL = "org.vita3k.emulator"
    const val PLUS = "org.vita3kplus.emulator"
    val PACKAGES = listOf(ZX, OFFICIAL, PLUS)

    /** The activity every build starts from, reading its argv from [EXTRA_ARGS]. */
    const val ACTIVITY = "org.vita3k.emulator.Emulator"
    const val EXTRA_ARGS = "AppStartParameters"

    /** The build that installs Retro Store's games, of those [installed]: ZX, or none (the others have no provider). */
    fun installer(installed: Collection<String>): String? = ZX.takeIf { it in installed }

    /** Vita3K's argv to install a PKG and quit without booting it: `--pkg <path> --zrif <zRIF>`. */
    fun installArgs(pkgPath: String, zrif: String): Array<String> = arrayOf("--pkg", pkgPath, "--zrif", zrif)

    /** Vita3K's argv to run an installed title, as Cocoon starts it. */
    fun runArgs(titleId: String): Array<String> = arrayOf("-r", titleId)

    /**
     * Starts [pkg]'s Vita3K to install the PKG at [pkgPath] (a path Vita3K can read: in its own storage) with the
     * licence [zrif], headless: Vita3K's main() installs and returns without booting the game. A plain start from the
     * application context: Vita3K's activity is singleInstance, which doesn't return results reliably. The intent
     * holds the zRIF: never log it.
     */
    fun installIntent(pkg: String, pkgPath: String, zrif: String): Intent = Intent(Intent.ACTION_MAIN)
        .setClassName(pkg, ACTIVITY)
        .putExtra(EXTRA_ARGS, installArgs(pkgPath, zrif))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
