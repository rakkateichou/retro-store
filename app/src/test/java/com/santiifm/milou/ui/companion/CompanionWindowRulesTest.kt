package com.santiifm.milou.ui.companion

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The companion runs in a window on the second screen whose context isn't the activity. These calls would throw
 * there (they look for the activity), open a focusable window on the bottom screen, or start something there that
 * takes the focus from the top. Comments may name them. The same goes for the Retro Store's bottom screen, which
 * shares the window plumbing (store/screen2).
 */
class CompanionWindowRulesTest {
    private val banned = listOf(
        "hiltViewModel(", "viewModel(", "AlertDialog", "Dialog(", "Popup(", "DropdownMenu", "TextField(",
        "ModalBottomSheet", "TooltipBox", "BackHandler", "LocalActivity", "as Activity", "as ComponentActivity",
        "startActivity(", "LocalUriHandler",
    )

    /** The window glue needs the activity itself, as a parameter; nothing else mentions it. */
    private val activityAllowedIn = setOf("CompanionHost.kt", "CompanionPresentation.kt", "CompanionAttach.kt")

    /** Each directory checked, with how many sources it has at least (so a moved directory doesn't pass empty). */
    private val dirs = mapOf(
        "src/main/java/com/santiifm/milou/ui/companion" to 6,
        "src/main/java/com/santiifm/milou/store/screen2" to 6,
        "src/main/java/com/santiifm/milou/store/ui/bottom" to 3,
    )

    private fun code(file: File): String = file.readText()
        .replace(Regex("""/\*[\s\S]*?\*/"""), "")
        .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun `the companion's code uses nothing that needs an activity or opens a window`() {
        val files = dirs.flatMap { (path, least) ->
            val dir = File(path)
            val found = dir.listFiles { f -> f.extension == "kt" }.orEmpty()
            assertTrue("found the sources in ${dir.absolutePath}", found.size >= least)
            found.toList()
        }
        val problems = files.flatMap { file ->
            val text = code(file)
            val found = banned.filter { it in text }.toMutableList()
            if (file.name !in activityAllowedIn && "ComponentActivity" in text) found += "ComponentActivity"
            found.map { "${file.name}: $it" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `the check sees a banned call`() {
        val probe = File.createTempFile("Probe", ".kt").apply {
            writeText("// hiltViewModel( in a comment is fine\nfun x() { val vm = hiltViewModel() }\n")
            deleteOnExit()
        }
        assertTrue(banned.any { it in code(probe) })
        probe.writeText("/* AlertDialog( */ fun y() = Unit // DropdownMenu\n")
        assertTrue(banned.none { it in code(probe) })
    }
}
