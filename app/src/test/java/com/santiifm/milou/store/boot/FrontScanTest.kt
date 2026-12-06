package com.santiifm.milou.store.boot

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The store looks at the library again whenever it comes back to the front, as the old app's screens did (a game copied
 * in by hand meanwhile shows as installed), but not right after the start-up work, which scans it first.
 */
class FrontScanTest {
    private val ran = mutableListOf<String>()
    private val work = StartupWork(
        CoroutineScope(Dispatchers.Unconfined),
        listOf(StartupWork.Step("library scan") { ran += "library scan" }),
    )

    @Test
    fun `the first start of the process leaves the scan to the start-up work`() {
        val front = FrontScan(work)
        front.started()

        assertTrue(work.hasStarted)
        assertEquals(listOf("library scan"), ran)
        assertFalse("the start-up work has just scanned", front.resumed())
    }

    @Test
    fun `coming back to the front scans the library`() {
        val front = FrontScan(work)
        front.started()
        front.resumed()

        front.started() // back from Home, Cocoon or another app
        assertTrue(front.resumed())
        assertTrue("from a pause only (the system's settings over the store, a dialog)", front.resumed())
        assertEquals("the start-up work ran once", listOf("library scan"), ran)
    }

    @Test
    fun `a new activity of a running process scans when it comes to the front`() {
        FrontScan(work).started() // the process's first activity

        val recreated = FrontScan(work)
        recreated.started()
        assertTrue(recreated.resumed())
    }
}
