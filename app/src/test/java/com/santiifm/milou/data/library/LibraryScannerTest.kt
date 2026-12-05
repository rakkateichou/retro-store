package com.santiifm.milou.data.library

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The scanner with its database: what a scan writes, and the change counter the screens follow. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryScannerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val kit by lazy { LibraryTestKit(RuntimeEnvironment.getApplication(), tmp.root) }

    @After
    fun tearDown() = kit.close()

    @Test
    fun `every change is a change, however close together`() {
        val start = kit.scanner.changes.value
        repeat(1_000) { kit.scanner.markChanged() }
        assertEquals("two bumps in one millisecond used to be one", start + 1_000, kit.scanner.changes.value)
    }

    @Test
    fun `a console's scan keeps only its game files in the library`() = runBlocking {
        kit.consoles(NDS)
        kit.file("nds/WarioWare - D.I.Y. (USA).nds")
        kit.file("nds/WarioWare - D.I.Y. (USA).sav")
        kit.file("nds/WarioWare - D.I.Y. (USA).ml1")
        val before = kit.scanner.changes.value

        kit.scanner.scanConsole(NDS)

        assertEquals(
            listOf("WarioWare - D.I.Y. (USA).nds"),
            kit.db.libraryDao().entriesFor(NDS, "warioware - d.i.y. (usa)").map { java.io.File(it.path).name },
        )
        assertEquals(1, kit.db.libraryDao().entryCount())
        assertEquals(before + 1, kit.scanner.changes.value)
    }

    private companion object {
        const val NDS = "nintendo_nintendo_ds"
    }
}
