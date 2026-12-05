package com.santiifm.milou.data.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The speed limit as one budget for every HTTP download, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class HttpSpeedBudgetTest {
    private fun TestScope.budget() = HttpSpeedBudget(nanoTime = { currentTime * 1_000_000 })

    /** Reads [bytes] in chunks as a download does; returns when (virtual ms) it ended. */
    private suspend fun TestScope.download(budget: HttpSpeedBudget, bytes: Int, chunk: Int = 8192): Long {
        var left = bytes
        while (left > 0) {
            val n = minOf(chunk, left)
            budget.take(n)
            left -= n
        }
        return currentTime
    }

    @Test
    fun `two downloads at once share the limit`() = runTest {
        val budget = budget().apply { setLimit(100_000) }
        val ends = mutableListOf<Long>()
        launch { ends += download(budget, 100_000) }
        launch { ends += download(budget, 100_000) }
        testScheduler.advanceUntilIdle()

        // 200,000 bytes at 100,000 a second: 2 s, less the first chunks. Each holding itself to the limit, both ended
        // after 1 s.
        assertEquals(2, ends.size)
        assertTrue("ended at ${ends.max()} ms", ends.max() in 1_800L..2_100L)
        assertTrue("they took turns: the first ended at ${ends.min()} ms", ends.min() >= 1_700L)
    }

    @Test
    fun `one download alone gets the whole limit`() = runTest {
        val budget = budget().apply { setLimit(100_000) }
        val end = download(budget, 200_000)
        assertTrue("ended at $end ms", end in 1_850L..2_050L)
    }

    @Test
    fun `no limit doesn't wait`() = runTest {
        val budget = budget()
        assertEquals(0L, download(budget, 10_000_000))
        budget.setLimit(0)
        assertEquals(0L, download(budget, 10_000_000))
    }

    @Test
    fun `a limit lifted while a download waits lets it go on at once`() = runTest {
        val budget = budget().apply { setLimit(1_000) } // 1,000 bytes a second: a chunk of 8,192 owes 8 s
        var end = -1L
        launch { end = download(budget, 3 * 8192) }
        delay(1_000)
        budget.setLimit(0)
        testScheduler.advanceUntilIdle()

        // It waited for its second chunk; held to the limit it started with, it would have ended after 16 s.
        assertEquals(1_000L, end)
    }

    @Test
    fun `a limit set during a download holds the rest of it`() = runTest {
        val budget = budget()
        var end = -1L
        launch {
            download(budget, 1_000_000) // no limit yet
            delay(10)
            end = download(budget, 100_000)
        }
        delay(5)
        budget.setLimit(50_000)
        testScheduler.advanceUntilIdle()

        assertTrue("the rest ended at $end ms", end in 1_850L..2_100L)
    }

    @Test
    fun `a lower limit applies at once to a download that waits`() = runTest {
        val budget = budget().apply { setLimit(100_000) }
        var end = -1L
        launch { end = download(budget, 200_000) }
        delay(500)
        budget.setLimit(10_000)
        testScheduler.advanceUntilIdle()

        // Seven chunks (57,344 bytes) went in the first half second; the rest, but for its last chunk, at 10,000 bytes a
        // second: 13.9 s more. At the old limit it ended after 2 s.
        assertTrue("ended at $end ms", end in 14_000L..15_000L)
    }
}
