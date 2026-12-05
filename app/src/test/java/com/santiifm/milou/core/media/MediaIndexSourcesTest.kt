package com.santiifm.milou.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The media index builder (`tools/media-index`, a standalone build) compiles the app's `core/media` and
 * `PlatformCatalog.kt` without the rest of the app, with nothing but the JDK, Kotlin and Gson. An import of anything
 * else there would break the weekly index build long after the app's own build passed, so it fails here first.
 */
class MediaIndexSourcesTest {
    private val sources = File("src/main/java/com/santiifm/milou/core/media").listFiles { f -> f.extension == "kt" }!!
        .toList() + File("src/main/java/com/santiifm/milou/core/platform/PlatformCatalog.kt")
    private val allowed = listOf("java.", "kotlin.", "com.google.gson.", "com.santiifm.milou.core.media.")

    @Test
    fun `the files the builder compiles need nothing but the JDK, Kotlin and Gson`() {
        assertTrue(sources.map { it.name }.toString(), sources.size >= 3 && sources.all { it.isFile })
        for (file in sources) {
            val imports = file.readLines().filter { it.startsWith("import ") }.map { it.removePrefix("import ").trim() }
            assertEquals(file.name, emptyList<String>(), imports.filter { i -> allowed.none { i.startsWith(it) } })
            assertTrue(file.name, "android." !in file.readText())
        }
    }

    @Test
    fun `the builder's build compiles exactly those files`() {
        val build = File("../tools/media-index/build.gradle.kts").readText()
        assertTrue(build.contains("include(\"com/santiifm/milou/core/media/**\")"))
        assertTrue(build.contains("include(\"com/santiifm/milou/core/platform/PlatformCatalog.kt\")"))
        assertEquals(2, Regex("""include\(""").findAll(build).count())
    }
}
