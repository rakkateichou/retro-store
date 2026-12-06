package com.santiifm.milou

import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * The app is "Retro Store", `io.github.rakkateichou.retrostore`, with the store's icon. The launcher component is
 * `.MainActivity` (the code's namespace stays `com.santiifm.milou`), and it is the store. Unit tests run against the
 * debug build's merged manifest (`io.github.rakkateichou.retrostore.dev`, "Retro Store dev").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestTest {
    private val context = RuntimeEnvironment.getApplication()
    private val pm = context.packageManager

    private fun activities() =
        pm.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty().toList()

    @Test
    fun `the app is called Retro Store`() {
        val strings = File("src/main/res/values/strings.xml").readText()
        assertTrue(strings.contains("""<string name="app_name">Retro Store</string>"""))
        assertEquals("Retro Store dev", context.applicationInfo.loadLabel(pm).toString())
    }

    @Test
    fun `the launcher opens MainActivity`() {
        val launch = pm.getLaunchIntentForPackage(context.packageName)!!
        assertEquals("com.santiifm.milou.MainActivity", launch.component!!.className)
    }

    @Test
    fun `the store's preview entry is gone`() {
        val names = activities().map { it.name }
        assertTrue(names.toString(), "com.santiifm.milou.MainActivity" in names)
        assertFalse(names.toString(), names.any { it.endsWith(".StoreActivity") })
    }

    @Test
    fun `MainActivity has the store's theme and stays the same activity when it moves between the screens`() {
        val main = activities().single { it.name == "com.santiifm.milou.MainActivity" }
        assertEquals(R.style.Theme_RetroStore, main.theme)
        val moves = ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
            ActivityInfo.CONFIG_SCREEN_LAYOUT or ActivityInfo.CONFIG_ORIENTATION
        assertEquals(moves, main.configChanges and moves)
    }

    @Test
    fun `the icon is the store's`() {
        assertEquals(R.mipmap.ic_launcher_retro, context.applicationInfo.icon)
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:roundIcon="@mipmap/ic_launcher_retro_round""""))
    }

    @Test
    fun `the app is its own package, not Milou's`() {
        val build = File("build.gradle.kts").readText()
        assertTrue(build.contains("""applicationId = "io.github.rakkateichou.retrostore""""))
        assertTrue(build.contains("""namespace = "com.santiifm.milou""""))
        assertEquals("io.github.rakkateichou.retrostore.dev", context.packageName)
    }

    /** versionName 1.0.N and versionCode N, N the release's number (CI's -PrBuild); a local build is 1.0.0, code 1. */
    @Test
    fun `the version is 1_0_N with code N`() {
        @Suppress("DEPRECATION")
        val info = pm.getPackageInfo(context.packageName, 0)
        val n = Regex("""1\.0\.(\d+)""").matchEntire(info.versionName!!)!!.groupValues[1].toInt()
        assertEquals(n.coerceAtLeast(1), info.versionCode)
    }
}
