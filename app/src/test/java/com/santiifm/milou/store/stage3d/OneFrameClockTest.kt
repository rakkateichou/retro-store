package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The store's two screens draw from one frame clock, the core's ([Store3dCore.clock]): the top screen's stage and the
 * bottom screen's turntable tick in the same Choreographer callback, and nothing but the core stops it (a screen that
 * stopped it would stall the other's frames); the stage is held on it while something covers it. Filament never
 * loads in JVM tests, so this reads the sources.
 */
class OneFrameClockTest {
    private val root = File("src/main/java/com/santiifm/milou/store")

    private fun filesMatching(re: Regex): List<String> = root.walk()
        .filter { it.isFile && it.extension == "kt" }
        .filter { f -> f.readLines().any { line -> re.containsMatchIn(line.substringBefore("//")) } }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .sorted()
        .toList()

    @Test
    fun `only the core makes a frame clock`() {
        assertEquals(listOf("stage3d/Store3dCore.kt"), filesMatching(Regex("""(?<!class )\bFrameClock\(""")))
    }

    @Test
    fun `only the core stops its clock`() {
        assertEquals(listOf("stage3d/Store3dCore.kt"), filesMatching(Regex("""\bclock\.stop\(\)""")))
    }

    @Test
    fun `every screen renderer of the store is on the core's clock`() {
        val renderers = Regex("""\bScreenRenderer\(([^,]+),\s*([^,)]+)""")
        val made = root.walk().filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> renderers.findAll(f.readText()).map { f.name to it.groupValues[2].trim() } }
            .filterNot { (file, _) -> file == "ScreenRenderer.kt" }
            .toList()
        assertEquals(listOf("FilamentStage.kt", "Turntable3d.kt"), made.map { it.first }.sorted())
        made.forEach { (file, clock) -> assertEquals(file, "core.clock", clock) }
    }

    @Test
    fun `the top screen's stage holds its frames while its scene is covered, and while the store is stopped`() {
        val stage = root.resolve("stage3d/stage/FilamentStage.kt").readText()
        // The screen's hold follows StageHold (StageRulesTest), which hears the scene's cover and the lifecycle.
        assertTrue(Regex("""\bhold\.attach\(s::hold\)""").containsMatchIn(stage))
        assertTrue(Regex("""\bhold\.covered = scene\.covered\b""").containsMatchIn(stage))
        assertTrue(Regex("""\bhost\.started\(lifecycle\.currentState\.isAtLeast\(Lifecycle\.State\.STARTED\)\)""").containsMatchIn(stage))
    }
}
