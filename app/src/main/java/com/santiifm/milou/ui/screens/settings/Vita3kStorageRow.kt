package com.santiifm.milou.ui.screens.settings

/** What the Vita3K storage row says and offers. */
internal data class Vita3kRowState(val text: String, val button: String?)

/**
 * Milou r: the grant on Vita3K ZX's storage ([com.santiifm.milou.data.library.VitaGrant]), which the PS Vita installs
 * and removals need: what its row in the store's Settings > Access says and offers.
 */
internal fun vita3kRowState(installed: Boolean, granted: Boolean, problem: String?): Vita3kRowState = when {
    !installed -> Vita3kRowState("PS Vita games install into Vita3K ZX, which isn't installed.", null)
    granted -> Vita3kRowState(
        "Retro Store installs PS Vita games into Vita3K and removes them from there. Saves always stay.", "Change",
    )
    else -> Vita3kRowState(
        (problem?.let { "$it\n" } ?: "") + "Allow it to install PS Vita games into Vita3K, and remove them. " +
            "Pick \"Vita3K\" in the list that opens, then \"Use this folder\".",
        "Allow",
    )
}
