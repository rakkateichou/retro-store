package com.santiifm.milou.store.boot

/**
 * Retro Store: the library is looked at again each time the store comes back to the front (a game copied in by hand
 * meanwhile, all files access granted in the system's settings), as the old app's screens did. Not on the start that
 * runs the process's start-up work: its own scan comes first.
 *
 * The store's activity calls [started] in onStart and [resumed] in onResume.
 */
internal class FrontScan(private val work: StartupWork) {
    /** Whether this start ran the start-up work, until the resume after it. */
    private var startedWork = false

    /** The activity starts: the process's start-up work starts with it, the first time ([StartupWork.start]). */
    fun started() {
        startedWork = !work.hasStarted
        work.start()
    }

    /** The activity is in front: whether to scan the library now. */
    fun resumed(): Boolean {
        val scan = !startedWork
        startedWork = false
        return scan
    }
}
