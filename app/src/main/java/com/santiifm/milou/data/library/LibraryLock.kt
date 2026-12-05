package com.santiifm.milou.data.library

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: one lock over what changes the library's files and their records. An install holds it from planning to the
 * record of what it wrote, and a removal from its last plan to its commit, so a removal never deletes half of what an
 * install is still writing, and an install that finishes during a removal is seen by the removal's second plan.
 */
@Singleton
class LibraryLock @Inject constructor() {
    private val mutex = Mutex()

    val isLocked: Boolean get() = mutex.isLocked

    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock { block() }
}
