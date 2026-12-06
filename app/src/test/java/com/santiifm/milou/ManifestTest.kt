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
 * The switch release: the app is called "Retro Store", with the store's icon, and installs over the current release
 * (same package; the build files keep `com.santiifm.milou`). The launcher component stays `.MainActivity`, which
 * launchers and Cocoon keep for the app, and it is the store; the store's preview entry is gone. Unit tests run
 * against the debug build's merged manifest (`com.santiifm.milou.dev`, "Retro Store dev").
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
    fun `the release keeps the installed app's package`() {
        val build = File("build.gradle.kts").readText()
        assertTrue(build.contains("""applicationId = "com.santiifm.milou""""))
        assertEquals("com.santiifm.milou.dev", context.packageName)
    }
}
