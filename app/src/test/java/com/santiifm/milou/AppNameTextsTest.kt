package com.santiifm.milou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app is called Retro Store: no text it shows calls it by the fork's name, Milou r (which the repository, the
 * releases and the code's comments keep).
 */
class AppNameTextsTest {
    /** The string literals of [file]'s code, outside comments and log lines. */
    private fun texts(file: File): List<String> {
        val code = file.readText().replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""//[^\n]*"""), "")
        return code.lines().filterNot { "Log." in it }.flatMap { line -> Regex(""""[^"]*"""").findAll(line).map { it.value } }
    }

    private fun named(text: String) = Regex("""\bMilou r\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    @Test
    fun `no text of the app calls it Milou r`() {
        val files = File("src/main/java").walk().filter { it.extension == "kt" }.toList()
        assertTrue("found the sources: ${files.size}", files.size > 200)
        val found = files.flatMap { f -> texts(f).filter(::named).map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun `the check sees the old name in a text, not in comments, logs or the user agent`() {
        val probe = File.createTempFile("Probe", ".kt").apply {
            writeText(
                "// Milou r: a fork's comment\nval a = \"Kept, it was there before Milou r installed over it\"\n" +
                    "Log.i(TAG, \"Milou r started\")\nval ua = \"Milou-r\"\n",
            )
            deleteOnExit()
        }
        assertEquals(listOf("\"Kept, it was there before Milou r installed over it\""), texts(probe).filter(::named))
    }
}
