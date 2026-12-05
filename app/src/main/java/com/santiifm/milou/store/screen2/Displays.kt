package com.santiifm.milou.store.screen2

import android.view.Display

/*
 * Milou r: which display a second-screen window goes on, as a plain function (no Android objects, so it is tested on
 * the JVM). The Display constants are compile-time constants.
 */

/** A display as [pickCompanionDisplay] sees it. [flags] and [state] are Display's. */
data class CandidateDisplay(val id: Int, val flags: Int, val state: Int)

/**
 * Display.FLAG_TRUSTED (hidden API): the system's own displays. Wi-Fi casts and displays apps make don't have it,
 * and on Android 10 nothing does, so the companion never shows there.
 */
const val FLAG_TRUSTED = 1 shl 7

/**
 * The display the companion goes on: a trusted presentation display that is on and isn't Milou r's own (on the
 * Thor, the bottom screen, display 4). The lowest id when there are several; null when there is none.
 */
fun pickCompanionDisplay(displays: List<CandidateDisplay>, ownDisplayId: Int): Int? =
    displays.filter {
        it.flags and Display.FLAG_PRESENTATION != 0 &&
            it.flags and Display.FLAG_PRIVATE == 0 &&
            it.flags and FLAG_TRUSTED != 0 &&
            it.state != Display.STATE_OFF &&
            it.id != ownDisplayId
    }.minOfOrNull { it.id }
