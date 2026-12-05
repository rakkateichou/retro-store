package com.santiifm.milou.store.effects

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Asks for each console's facts ([StoreBackend.ensureMeta]) once per store session, when its games first show, one
 * console at a time: the consoles of the Store tab's shelves in shelf order, and the console of the game under the
 * cursor or of a page that opens ahead of them. Whether anything is fetched is the media index's own rule (a week
 * between checks, a quarter of an hour after a failure); a console asked for once isn't asked again until the store
 * opens again.
 */
class ConsoleMetaQueue(private val scope: CoroutineScope, private val ensure: suspend (consoleId: String) -> Unit) {
    private val lock = Any()
    private val asked = HashSet<String>()
    private val waiting = ArrayDeque<String>()
    private var draining = false

    /** Consoles whose shelves show, in shelf order: after the ones already waiting. */
    fun inTurn(consoleIds: List<String>) = add { for (id in consoleIds) if (id !in waiting) waiting.addLast(id) }

    /** The console of what the cursor is on or of a page that opened: next. */
    fun first(consoleId: String) = add {
        waiting.remove(consoleId)
        waiting.addFirst(consoleId)
    }

    private fun add(change: () -> Unit) {
        val start = synchronized(lock) {
            change()
            waiting.removeAll { it in asked }
            if (draining || waiting.isEmpty()) false else true.also { draining = true }
        }
        if (start) scope.launch { drain() }
    }

    private suspend fun drain() {
        while (true) {
            val next = synchronized(lock) {
                waiting.removeFirstOrNull().also { if (it == null) draining = false else asked += it }
            } ?: return
            ensure(next)
        }
    }
}
