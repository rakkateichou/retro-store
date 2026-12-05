package com.santiifm.milou.data.library

import android.content.pm.PackageInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Whether Cocoon is installed, for its line in a removal's confirmation; Android 11+ hides it without `<queries>`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CocoonTest {
    @Test
    fun `seen only when installed`() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(Cocoon.isInstalled(app))

        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = Cocoon.PACKAGE })

        assertTrue(Cocoon.isInstalled(app))
    }

    @Test
    fun `the manifest asks to see it`() {
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(manifest)
        val queried = doc.getElementsByTagName("queries").let { queries ->
            (0 until queries.length).flatMap { i ->
                val packages = (queries.item(i) as org.w3c.dom.Element).getElementsByTagName("package")
                (0 until packages.length).map { (packages.item(it) as org.w3c.dom.Element).getAttributeNS("http://schemas.android.com/apk/res/android", "name") }
            }
        }
        assertTrue(queried.toString(), Cocoon.PACKAGE in queried)
    }
}
