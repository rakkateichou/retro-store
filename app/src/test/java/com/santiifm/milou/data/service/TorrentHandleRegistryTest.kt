package com.santiifm.milou.data.service

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The screens' view models get the registry (through DownloadService) on the main thread. Making libtorrent's
 * SessionManager loads its native library, so the registry makes it on first use, which is on the session keeper's
 * thread. This JVM has no libtorrent library: making the session here would throw.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TorrentHandleRegistryTest {
    @Test
    fun `making the registry doesn't make the session`() {
        val registry = TorrentHandleRegistry(RuntimeEnvironment.getApplication()) { error("no fetch here") }

        assertNull(registry.getCachedHandle("magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"))
    }

    @Test
    fun `a big set's metadata is allowed, past libtorrent4j's 2 MB`() {
        // The Wii set's (3847 games) is over 2 MB: under libtorrent4j's limit its metadata never came in.
        assertTrue(com.santiifm.milou.util.TorrentConstants.MAX_METADATA_BYTES >= 32 * 1024 * 1024)
    }
}
