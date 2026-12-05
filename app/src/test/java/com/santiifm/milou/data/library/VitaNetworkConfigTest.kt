package com.santiifm.milou.data.library

import com.santiifm.milou.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * PS Vita PKGs come over plain http from Sony's CDN: cleartext is allowed for those hosts only, nothing else (plan #26).
 * And the app may see the Vita3K builds (package visibility).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VitaNetworkConfigTest {
    private val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()

    @Test
    fun `cleartext only for Sony's PKG hosts, without their subdomains`() {
        val parser = RuntimeEnvironment.getApplication().resources.getXml(R.xml.network_security_config)
        val domains = mutableListOf<String>()
        val elements = mutableListOf<String>()
        var cleartext: String? = null
        var subdomains = mutableSetOf<String?>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                elements += parser.name
                when (parser.name) {
                    "domain-config" -> cleartext = parser.getAttributeValue(null, "cleartextTrafficPermitted")
                    "domain" -> {
                        subdomains += parser.getAttributeValue(null, "includeSubdomains")
                        parser.next()
                        domains += parser.text.trim()
                    }
                }
            }
        }

        assertEquals("one domain config, no base config", listOf("network-security-config", "domain-config", "domain", "domain", "domain"), elements)
        assertEquals("true", cleartext)
        assertEquals(setOf<String?>("false"), subdomains)
        assertEquals(listOf("zeus.dl.playstation.net", "ares.dl.playstation.net", "gs.ww.np.dl.playstation.net"), domains)
    }

    @Test
    fun `the manifest uses it, and lists the Vita3K builds`() {
        assertTrue(manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
        assertTrue(!manifest.contains("usesCleartextTraffic=\"true\""))
        for (pkg in listOf("org.vita3k.emulator.ikhoeyZX", "org.vita3k.emulator", "org.vita3kplus.emulator")) {
            assertTrue(pkg, manifest.contains("<package android:name=\"$pkg\" />"))
        }
    }
}
