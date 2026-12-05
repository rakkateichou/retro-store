package com.santiifm.milou.data.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Milou r: the speed limit setting as one budget every running HTTP download draws from, so the setting is the app's
 * HTTP download speed however many run at once (libtorrent's session limit does the same for the torrents). Each
 * download used to hold itself to the whole limit, so two PS Vita PKGs at "1000 KB/s" took 2000 KB/s between them.
 *
 * Each chunk a download reads takes the next slot of time the limit gives it ([take]): the first chunk goes at once,
 * the next waits until the slots before it have passed. Downloads that read at once so take turns, in the order they
 * asked, and a download that was idle may catch up by at most [burstSeconds] of the limit.
 *
 * A change of the limit ([setLimit]) applies at once: downloads waiting for their slot wake up and take one under the
 * new limit (none: they go on at once), and the slots taken under the old one are forgotten.
 */
class HttpSpeedBudget(
    private val nanoTime: () -> Long = System::nanoTime,
    burstSeconds: Double = BURST_SECONDS,
) {
    private val burstNs = (burstSeconds * NANOS).toLong()
    private val lock = Any()
    /** Bytes per second, 0 for no limit. */
    private var rate = 0L
    /** When the slots taken so far have passed. */
    private var nextFree = nanoTime()
    /** Bumped by [setLimit], to wake the downloads that wait. */
    private val changes = MutableStateFlow(0L)

    /** The limit in bytes per second ([SpeedLimit.httpBytesPerSecond]); 0 or less is none. */
    fun setLimit(bytesPerSecond: Long) {
        synchronized(lock) {
            if (bytesPerSecond.coerceAtLeast(0) == rate) return
            rate = bytesPerSecond.coerceAtLeast(0)
            nextFree = nanoTime()
        }
        changes.update { it + 1 }
    }

    /** Takes the next slot for [bytes] and waits until it comes. Returns at once without a limit. */
    suspend fun take(bytes: Int) {
        while (true) {
            val seen = changes.value
            val waitNs = synchronized(lock) {
                val rate = rate
                if (rate <= 0) return
                val now = nanoTime()
                val start = maxOf(nextFree, now - burstNs)
                nextFree = start + bytes * NANOS_L / rate
                start - now
            }
            if (waitNs <= 0) return
            // Woken early by a new limit: the slot is taken again under it.
            withTimeoutOrNull((waitNs + 999_999) / 1_000_000) { changes.first { it != seen } } ?: return
        }
    }

    companion object {
        /** The most a download that was idle may catch up, in seconds of the limit. */
        const val BURST_SECONDS = 0.25
        private const val NANOS = 1_000_000_000.0
        private const val NANOS_L = 1_000_000_000L
    }
}
