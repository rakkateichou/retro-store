package com.santiifm.milou.store

import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.store.effects.StoreRemovals
import com.santiifm.milou.store.state.SettingsSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app is Retro Store: a text that sends the owner somewhere names the store's settings page (Start) and its
 * section, not the old app's screens (Sources, Settings > ROM library), which are gone.
 */
class SettingsPlacesTest {
    private val oldPlaces = listOf("in Sources", "Settings > ROM library")

    @Test
    fun `the PS Vita install's texts name the store's settings`() {
        assertTrue(StoreRemovals.VITA_GRANT_IN_STORE.endsWith("> ${SettingsSection.ACCESS.title}"))
        assertTrue(VitaInstaller.NEEDS_GRANT, VitaInstaller.NEEDS_GRANT.endsWith("in ${StoreRemovals.VITA_GRANT_IN_STORE}"))
        assertTrue(
            VitaInstaller.NO_LICENCE,
            VitaInstaller.NO_LICENCE.endsWith("in Settings (Start) > ${SettingsSection.CATALOG.title}"),
        )
    }

    /** The string literals of [file]'s code, outside comments and log lines. */
    private fun texts(file: File): List<String> {
        val code = file.readText().replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""//[^\n]*"""), "")
        return code.lines().filterNot { "Log." in it }.flatMap { line -> Regex(""""[^"]*"""").findAll(line).map { it.value } }
    }

    @Test
    fun `no text of the store or the data under it names the old screens`() {
        val roots = listOf("src/main/java/com/santiifm/milou/store", "src/main/java/com/santiifm/milou/data")
        val files = roots.flatMap { root -> File(root).walk().filter { it.extension == "kt" }.toList() }
        assertTrue("found the sources: ${files.size}", files.size > 100)
        val found = files.flatMap { f -> texts(f).filter { t -> oldPlaces.any { it in t } }.map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `the check sees a text and skips comments and logs`() {
        val probe = File.createTempFile("Probe", ".kt").apply {
            writeText(
                "// refresh it in Sources\nval a = \"refresh the catalog in Sources\"\n" +
                    "Log.i(TAG, \"Filled since in Sources\")\n/* \"Settings > ROM library\" */\n",
            )
            deleteOnExit()
        }
        assertEquals(listOf("\"refresh the catalog in Sources\""), texts(probe).filter { t -> oldPlaces.any { it in t } })
    }
}
