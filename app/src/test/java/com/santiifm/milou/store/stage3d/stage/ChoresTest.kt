package com.santiifm.milou.store.stage3d.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoresTest {
    private var now = 0L
    private val done = mutableListOf<String>()
    private val builds = ArrayDeque<String>()
    private val gone = ArrayDeque<String>()

    // A build takes 4 ms, a destroy 1 ms; 6 ms a turn.
    private fun turn() = Chores.run(builds, gone, 6_000_000L, { now },
        build = { done += "build $it"; now += 4_000_000L },
        destroy = { done += "destroy $it"; now += 1_000_000L })

    @Test
    fun `what came into view is built before what went is destroyed, a few a turn`() {
        builds.addAll(listOf("a", "b", "c"))
        gone.addAll((1..8).map { "$it" })
        assertTrue(turn())
        assertEquals(listOf("build a", "build b"), done)
        done.clear()
        assertTrue(turn())
        assertEquals("the last build, then destroys while the turn lasts", listOf("build c", "destroy 1", "destroy 2"), done)
        done.clear()
        assertFalse("nothing left", turn())
        assertEquals((3..8).map { "destroy $it" }, done)
    }

    @Test
    fun `a build longer than the turn still moves the queue on`() {
        builds.addAll(listOf("slow", "next"))
        assertTrue(Chores.run(builds, gone, 6_000_000L, { now }, build = { done += it; now += 40_000_000L }, destroy = {}))
        assertEquals(listOf("slow"), done)
    }
}
