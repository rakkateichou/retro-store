package com.santiifm.milou.store.effects

import com.santiifm.milou.store.state.DiscLayout
import com.santiifm.milou.store.state.RemovalAsk
import com.santiifm.milou.store.steam.SteamFilter
import com.santiifm.milou.store.state.SettingsEffect
import com.santiifm.milou.store.state.SettingsInput
import com.santiifm.milou.store.state.SettingsRow
import com.santiifm.milou.store.state.SettingsValues
import com.santiifm.milou.store.state.StoreInput
import com.santiifm.milou.store.state.SystemFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsControllerTest {
    /** A settings backend that records what it was asked. */
    private class FakeSettings : SettingsBackend {
        override val values = MutableStateFlow(SettingsValues(loaded = true))
        val calls = ArrayList<String>()
        var removeFails: String? = null
        override fun setMusicOn(on: Boolean) { calls += "music $on" }
        override fun setMusicVolume(step: Int) { calls += "volume $step" }
        override fun setBottomScreen(on: Boolean) { calls += "bottom $on" }
        override suspend fun setLibraryMode(on: Boolean) { calls += "library $on" }
        override fun setSteamFilter(filter: SteamFilter, on: Boolean) { calls += "steam $filter $on" }
        override suspend fun setKeepZip(on: Boolean) { calls += "zip $on" }
        override suspend fun setDiscLayout(layout: DiscLayout) { calls += "discs $layout" }
        override suspend fun setConcurrentDownloads(count: Int) { calls += "concurrent $count" }
        override suspend fun setSpeedLimit(kbs: Float) { calls += "speed $kbs" }
        override suspend fun takeDownloadTree(uri: String) { calls += "download tree $uri" }
        override suspend fun setFolder(consoleId: String, folder: String) { calls += "folder $consoleId=$folder" }
        override suspend fun takeTree(uri: String, root: String?) { calls += "tree $uri $root" }
        var vitaRefusal: String? = null
        override suspend fun takeVita3kTree(uri: String): String? { calls += "vita3k $uri"; return vitaRefusal }
        override suspend fun check() { calls += "check" }
        override fun refresh(consoleIds: List<String>) { calls += "refresh $consoleIds" }
        override suspend fun planRemoval(file: SystemFile) = RemovalAsk(listOf(file.paths.first() to file.size), emptyList())
        override suspend fun remove(file: SystemFile): String? { calls += "remove ${file.key}"; return removeFails }
    }

    private val backend = FakeSettings()
    private val inputs = ArrayList<StoreInput>()
    private val bios = SystemFile("sony_playstation", "PlayStation", "[BIOS] PS1 (USA).zip", "[BIOS] PS1", listOf("bios/scph1001.bin"), 512L)

    private fun TestScope.controller(): SettingsController =
        SettingsController(backend, backgroundScope) { inputs += it }.also { it.start(); runCurrent() }

    @Test
    fun `the settings come in at the start and after every change`() = runTest {
        controller()
        assertEquals(listOf<StoreInput>(SettingsInput.Loaded(SettingsValues(loaded = true))), inputs)
        backend.values.value = SettingsValues(loaded = true, musicVolume = 3)
        runCurrent()
        assertEquals(SettingsInput.Loaded(SettingsValues(loaded = true, musicVolume = 3)), inputs.last())
    }

    @Test
    fun `the store's own switches are written at once, the library's in the background`() = runTest {
        val c = controller()
        c.run(SettingsEffect.MusicVolume(4))
        c.run(SettingsEffect.MusicOn(false))
        c.run(SettingsEffect.BottomScreen(false))
        assertEquals("before anything else runs: the music hears it at once", listOf("volume 4", "music false", "bottom false"), backend.calls)

        c.run(SettingsEffect.KeepZip(false))
        c.run(SettingsEffect.Discs(DiscLayout.FLAT))
        c.run(SettingsEffect.LibraryMode(false))
        c.run(SettingsEffect.Tree("content://t", "primary:ROMs", "/storage/emulated/0/ROMs"))
        c.run(SettingsEffect.Check)
        c.run(SettingsEffect.Refresh(listOf("a", "b")))
        c.run(SettingsEffect.Concurrent(2))
        c.run(SettingsEffect.SpeedLimit(512f))
        c.run(SettingsEffect.DownloadTree("content://d"))
        runCurrent()
        assertEquals(
            listOf(
                "volume 4", "music false", "bottom false", "refresh [a, b]",
                "zip false", "discs FLAT", "library false", "tree content://t /storage/emulated/0/ROMs", "check",
                "concurrent 2", "speed 512.0", "download tree content://d",
            ),
            backend.calls,
        )
    }

    @Test
    fun `a console's folder is written once the steps through the choices rest`() = runTest {
        val c = controller()
        c.run(SettingsEffect.Folder("gba", "gb"))
        advanceTimeBy(SettingsController.FOLDER_SETTLE_MS / 2)
        c.run(SettingsEffect.Folder("gba", "lynx"))
        c.run(SettingsEffect.Folder("psx", "Mine"))
        advanceTimeBy(SettingsController.FOLDER_SETTLE_MS / 2)
        runCurrent()
        assertEquals(emptyList<String>(), backend.calls)
        advanceTimeBy(SettingsController.FOLDER_SETTLE_MS)
        runCurrent()
        assertEquals("one scan per console, of the folder it rests on", listOf("folder gba=lynx", "folder psx=Mine"), backend.calls)
        assertEquals(
            "the page hears each folder written, the one it rests on only",
            listOf<StoreInput>(SettingsInput.FolderSet("gba", "lynx"), SettingsInput.FolderSet("psx", "Mine")),
            inputs.filterIsInstance<SettingsInput.FolderSet>(),
        )
    }

    @Test
    fun `a removal's plan comes back, and a removal that didn't go says why on its row`() = runTest {
        val c = controller()
        c.run(SettingsEffect.PlanRemoval(bios))
        runCurrent()
        assertEquals(SettingsInput.RemovalPlanned(bios, RemovalAsk(listOf("bios/scph1001.bin" to 512L), emptyList())), inputs.last())

        c.run(SettingsEffect.Remove(bios))
        runCurrent()
        assertEquals(listOf("remove ${bios.key}"), backend.calls)
        assertEquals("nothing to say when it went", SettingsInput.RemovalPlanned::class, inputs.last()::class)

        backend.removeFails = "No access to all files"
        c.run(SettingsEffect.Remove(bios))
        runCurrent()
        assertEquals(SettingsInput.Notice(SettingsRow.Bios(bios).key, "No access to all files"), inputs.last())
    }

    @Test
    fun `Vita3K's storage picked is handed to the backend, and a refusal says why on its row`() = runTest {
        val c = controller()
        inputs.clear()
        c.run(SettingsEffect.Vita3kTree("content://vita/tree/VitaRoot"))
        runCurrent()
        assertEquals(listOf("vita3k content://vita/tree/VitaRoot"), backend.calls)
        assertEquals("nothing to say when it is kept: the values bring the grant", emptyList<StoreInput>(), inputs)

        backend.vitaRefusal = "That isn't Vita3K's storage"
        c.run(SettingsEffect.Vita3kTree("content://vita/tree/VitaRoot%3Aux0"))
        runCurrent()
        assertEquals(listOf<StoreInput>(SettingsInput.Notice(SettingsRow.Vita3k.key, "That isn't Vita3K's storage")), inputs)
    }
}
