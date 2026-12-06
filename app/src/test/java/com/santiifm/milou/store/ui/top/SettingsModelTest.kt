package com.santiifm.milou.store.ui.top

import com.santiifm.milou.store.state.SettingsRow
import com.santiifm.milou.store.state.SettingsValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The downloads' rows of the settings page: what they say. */
class SettingsModelTest {
    @Test
    fun `the speed limit reads in KB or MB a second, or no limit`() {
        assertEquals("No limit", SettingsModel.speedText(Float.POSITIVE_INFINITY))
        assertEquals("No limit", SettingsModel.speedText(0f))
        assertEquals("512 KB/s", SettingsModel.speedText(512f))
        assertEquals("1 MB/s", SettingsModel.speedText(1024f))
        assertEquals("2.5 MB/s", SettingsModel.speedText(2560f))
        assertEquals("20 MB/s", SettingsModel.speedText(20480f))
    }

    @Test
    fun `the download folder is named by its path, and asks for a pick while there is none`() {
        val none = SettingsModel.row(SettingsRow.DownloadFolder, SettingsValues(libraryMode = false))
        assertEquals("No folder picked", none.value)
        assertEquals(SettingMark.ATTENTION, none.mark)

        val picked = SettingsModel.row(
            SettingsRow.DownloadFolder,
            SettingsValues(downloadFolder = "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FGames"),
        )
        assertEquals("Download/Games", picked.value)
        assertNull(picked.mark)
        assertEquals("3", SettingsModel.row(SettingsRow.Concurrent, SettingsValues()).value)
    }
}
