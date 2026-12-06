package com.santiifm.milou.store.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings page's part of the reducer: Start, the sections and rows, the sliders and toggles, the pickers. */
class SettingsReducerTest {
    private val gba = ConsoleSetting("nintendo_gameboy_advance", "Game Boy Advance", "gba", overridden = false, builtIn = "gba")
    private val psx = ConsoleSetting("sony_playstation", "PlayStation", "psx", overridden = false, builtIn = "psx")
    private val bios = SystemFile(
        "sony_playstation", "PlayStation", "[BIOS] PS1 (USA).zip", "[BIOS] PS1", listOf("bios/scph1001.bin"), 524_288L,
    )
    private val values = SettingsValues(
        loaded = true,
        consoles = listOf(gba, psx),
        folderChoices = listOf("gb", "gba", "lynx", "psx"),
        systemFiles = listOf(bios),
        credits = Credits.SOURCES,
    )

    private var effects = emptyList<Effect>()

    private fun StoreState.on(input: StoreInput): StoreState = StoreReducer.reduce(this, input).also { effects = it.effects }.state

    private fun StoreState.press(vararg buttons: Button): StoreState = buttons.fold(this) { s, b -> s.on(StoreInput.Press(b)) }

    private fun StoreState.tap(t: TapTarget) = on(StoreInput.Tap(t))

    private fun opened(v: SettingsValues = values): StoreState =
        StoreFixtures.loaded().on(SettingsInput.Loaded(v)).press(Button.START)

    /** The settings page on [section], the cursor on the row [key]. */
    private fun at(section: SettingsSection, key: String, v: SettingsValues = values): StoreState {
        var s = opened(v)
        while (s.settings!!.section != section) s = s.press(Button.R1)
        val rows = SettingsRow.of(section, s.data.settings)
        repeat(rows.indexOfFirst { it.key == key }) { s = s.press(Button.DOWN) }
        assertEquals(key, s.settings!!.row(s.data.settings)?.key)
        return s
    }

    private val StoreState.v get() = data.settings

    @Test
    fun `Start opens the settings over the store, and B or Start closes them, the store as it was`() {
        val store = StoreFixtures.loaded().press(Button.DOWN, Button.RIGHT)
        val open = store.press(Button.START)
        assertNotNull(open.settings)
        assertEquals("the page reads the grants and the rest again", listOf<Effect>(SettingsEffect.Check), effects)
        assertEquals(SettingsSection.LIBRARY, open.settings!!.section)

        // The store's cursor doesn't move under the page.
        val moved = open.press(Button.RIGHT, Button.DOWN, Button.A, Button.Y, Button.X)
        assertEquals(store.store, moved.store)
        assertEquals(store.stack, moved.stack)
        assertEquals(store.tab, moved.tab)

        assertNull(moved.press(Button.B).settings)
        assertEquals(store.store, moved.press(Button.B).store)
        assertNull(moved.press(Button.START).settings)
    }

    @Test
    fun `Start on Search's keys still goes to the results, and typing never reaches the page`() {
        val search = StoreFixtures.loaded().press(Button.Y, Button.A)
            .on(StoreInput.SearchLoaded("", emptyList()))
        assertEquals(SearchZone.KEYS, (search.top as Page.SearchPage).zone)
        assertNull(search.press(Button.START).settings)

        val field = StoreFixtures.loaded().press(Button.Y)
        val open = field.press(Button.START)
        assertNotNull(open.settings)
        assertFalse("keys type into Search only while the page is closed", open.acceptsTyping)
        assertEquals(open, open.on(StoreInput.Typed('z')))
        assertEquals("z", (open.press(Button.B).on(StoreInput.Typed('z')).top as Page.SearchPage).query)
    }

    @Test
    fun `L1 and R1 go through the sections, round`() {
        val open = opened()
        assertEquals(SettingsSection.ACCESS, open.press(Button.R1).settings!!.section)
        assertEquals(SettingsSection.ABOUT, open.press(Button.L1).settings!!.section)
        assertEquals(SettingsSection.LIBRARY, open.press(*Array(SettingsSection.entries.size) { Button.R1 }).settings!!.section)
        assertEquals(SettingsSection.CATALOG, open.tap(SettingsTap.Section(SettingsSection.CATALOG)).settings!!.section)
    }

    @Test
    fun `the volume steps by one within 0 to 10, each step written`() {
        val volume = at(SettingsSection.SOUND, SettingsRow.Volume.key)
        assertEquals(7, volume.v.musicVolume)

        val up = volume.press(Button.RIGHT)
        assertEquals(8, up.v.musicVolume)
        assertEquals(listOf<Effect>(SettingsEffect.MusicVolume(8)), effects)

        val top = up.press(Button.RIGHT, Button.RIGHT, Button.RIGHT)
        assertEquals(10, top.v.musicVolume)
        top.press(Button.RIGHT)
        assertEquals("nothing past the top", emptyList<Effect>(), effects)

        val bottom = volume.press(*Array(9) { Button.LEFT })
        assertEquals(0, bottom.v.musicVolume)
        assertEquals("nothing below 0", emptyList<Effect>(), effects)

        // A tap on a notch steps to it.
        val tapped = volume.tap(SettingsTap.Step(SettingsRow.Volume.key, 3 - 7))
        assertEquals(3, tapped.v.musicVolume)
        assertEquals(listOf<Effect>(SettingsEffect.MusicVolume(3)), effects)
        assertEquals("A does nothing on the slider", volume, volume.press(Button.A))
    }

    @Test
    fun `A flips a switch, Right sets it on and Left off`() {
        val music = at(SettingsSection.SOUND, SettingsRow.Music.key)
        val off = music.press(Button.A)
        assertFalse(off.v.musicOn)
        assertEquals(listOf<Effect>(SettingsEffect.MusicOn(false)), effects)
        assertTrue(off.press(Button.A).v.musicOn)

        music.press(Button.RIGHT)
        assertEquals("already on", emptyList<Effect>(), effects)
        assertFalse(music.press(Button.LEFT).v.musicOn)
        assertEquals(listOf<Effect>(SettingsEffect.MusicOn(false)), effects)

        val screen = at(SettingsSection.SOUND, SettingsRow.BottomScreen.key).press(Button.A)
        assertFalse(screen.v.bottomScreen)
        assertEquals(listOf<Effect>(SettingsEffect.BottomScreen(false)), effects)

        val zip = at(SettingsSection.LIBRARY, SettingsRow.KeepZip.key).tap(SettingsTap.Row(SettingsRow.KeepZip.key))
        assertFalse(zip.v.keepZip)
        assertEquals(listOf<Effect>(SettingsEffect.KeepZip(false)), effects)

        val mode = at(SettingsSection.LIBRARY, SettingsRow.LibraryMode.key).press(Button.LEFT)
        assertFalse(mode.v.libraryMode)
        assertEquals(listOf<Effect>(SettingsEffect.LibraryMode(false)), effects)
    }

    @Test
    fun `the disc layout is a choice, stepped either way`() {
        val discs = at(SettingsSection.LIBRARY, SettingsRow.Discs.key)
        assertEquals(DiscLayout.FLAT, discs.press(Button.RIGHT).v.discLayout)
        assertEquals(listOf<Effect>(SettingsEffect.Discs(DiscLayout.FLAT)), effects)
        assertEquals(DiscLayout.SUBFOLDER, discs.press(Button.RIGHT, Button.RIGHT).v.discLayout)
        assertEquals(DiscLayout.FLAT, discs.press(Button.LEFT).v.discLayout)
        assertEquals(DiscLayout.FLAT, discs.press(Button.A).v.discLayout)
    }

    @Test
    fun `downloads at once step within 1 to 5, each step written`() {
        val row = at(SettingsSection.LIBRARY, SettingsRow.Concurrent.key)
        assertEquals(3, row.v.concurrentDownloads)
        assertEquals(4, row.press(Button.RIGHT).v.concurrentDownloads)
        assertEquals(listOf<Effect>(SettingsEffect.Concurrent(4)), effects)
        assertEquals(5, row.press(Button.RIGHT, Button.RIGHT, Button.RIGHT).v.concurrentDownloads)
        assertEquals("no step past the end", emptyList<Effect>(), effects)
        assertEquals(1, row.press(Button.LEFT, Button.LEFT, Button.LEFT).v.concurrentDownloads)
        assertEquals(emptyList<Effect>(), effects)
    }

    @Test
    fun `the speed limit steps through its choices either way, round`() {
        val row = at(SettingsSection.LIBRARY, SettingsRow.SpeedLimit.key)
        assertEquals(Float.POSITIVE_INFINITY, row.v.speedLimit)
        assertEquals(256f, row.press(Button.RIGHT).v.speedLimit)
        assertEquals(listOf<Effect>(SettingsEffect.SpeedLimit(256f)), effects)
        assertEquals(512f, row.press(Button.A, Button.A).v.speedLimit)
        assertEquals(20480f, row.press(Button.LEFT).v.speedLimit)
        assertEquals(Float.POSITIVE_INFINITY, row.press(Button.LEFT, Button.RIGHT).v.speedLimit)
        // A limit an older version set between the steps goes on from the next step up.
        val between = at(SettingsSection.LIBRARY, SettingsRow.SpeedLimit.key, values.copy(speedLimit = 300f))
        assertEquals(1024f, between.press(Button.RIGHT).v.speedLimit)
    }

    @Test
    fun `the download folder shows while downloads don't install into the library, and comes from the picker`() {
        val installing = values.copy(libraryMode = true, allFilesAccess = true)
        assertFalse(SettingsRow.DownloadFolder in SettingsRow.of(SettingsSection.LIBRARY, installing))
        assertTrue(SettingsRow.DownloadFolder in SettingsRow.of(SettingsSection.LIBRARY, installing.copy(libraryMode = false)))
        assertTrue(SettingsRow.DownloadFolder in SettingsRow.of(SettingsSection.LIBRARY, installing.copy(allFilesAccess = false)))

        val row = at(SettingsSection.LIBRARY, SettingsRow.DownloadFolder.key, values.copy(libraryMode = false)).press(Button.A)
        assertEquals(SettingsRow.DownloadFolder, row.settings!!.picking)
        assertEquals(listOf<Effect>(SettingsEffect.PickFolder(null)), effects)
        // Any provider's folder will do (Downloads, a card's): downloads write through its grant.
        val picked = row.on(SettingsInput.Picked("content://com.android.providers.downloads.documents/tree/raw%3A%2Fx", null))
        assertNull(picked.settings!!.picking)
        assertEquals("content://com.android.providers.downloads.documents/tree/raw%3A%2Fx", picked.v.downloadFolder)
        assertEquals(listOf<Effect>(SettingsEffect.DownloadTree("content://com.android.providers.downloads.documents/tree/raw%3A%2Fx")), effects)
    }

    @Test
    fun `a console's folder steps from its built-in folder through ES-DE's and back`() {
        val row = SettingsRow.Folder(gba.id).key
        val folder = at(SettingsSection.LIBRARY, row)

        val gb = folder.press(Button.RIGHT)
        assertEquals(ConsoleSetting(gba.id, gba.name, "gb", overridden = true, builtIn = "gba"), gb.v.console(gba.id))
        assertEquals(listOf<Effect>(SettingsEffect.Folder(gba.id, "gb")), effects)

        // Its own built-in folder isn't a choice of its own: gb, lynx, psx, then the built-in one again.
        assertEquals("lynx", gb.press(Button.RIGHT).v.console(gba.id)!!.folder)
        val back = gb.press(Button.RIGHT, Button.RIGHT, Button.RIGHT)
        assertEquals(gba, back.v.console(gba.id))
        assertEquals(listOf<Effect>(SettingsEffect.Folder(gba.id, "")), effects)
        assertEquals("psx", folder.press(Button.LEFT).v.console(gba.id)!!.folder)

        // A folder of the owner's own: the next step is the first choice again.
        val own = values.copy(consoles = listOf(gba.copy(folder = "Mine", overridden = true), psx))
        assertEquals("", (at(SettingsSection.LIBRARY, row, own).press(Button.RIGHT).let { effects.single() as SettingsEffect.Folder }).folder)
    }

    @Test
    fun `the library folder comes from the picker, which is also the folder frontends are told about`() {
        val root = at(SettingsSection.LIBRARY, SettingsRow.Root.key).press(Button.A)
        assertEquals(SettingsRow.Root, root.settings!!.picking)
        assertEquals("the picker opens at the library folder", listOf<Effect>(SettingsEffect.PickFolder("primary:ROMs")), effects)

        val picked = root.on(SettingsInput.Picked("content://tree/primary%3AGames%2FROMs", "primary:Games/ROMs"))
        assertNull(picked.settings!!.picking)
        assertEquals("/storage/emulated/0/Games/ROMs", picked.v.root)
        assertTrue(picked.v.treeGranted)
        assertEquals(
            listOf<Effect>(SettingsEffect.Tree("content://tree/primary%3AGames%2FROMs", "primary:Games/ROMs", "/storage/emulated/0/Games/ROMs")),
            effects,
        )

        val cancelled = root.on(SettingsInput.Picked(null, null))
        assertNull(cancelled.settings!!.picking)
        assertEquals(root.data, cancelled.data)
        assertEquals(emptyList<Effect>(), effects)

        val elsewhere = root.on(SettingsInput.Picked("content://x", "msf:12"))
        assertEquals(DEFAULT_ROOT, elsewhere.v.root)
        assertEquals("Pick a folder on the device's storage", elsewhere.settings!!.notice?.text)
        assertEquals(emptyList<Effect>(), effects)
    }

    @Test
    fun `the frontend refresh grant is any folder picked, and says when it isn't the library's`() {
        val tree = at(SettingsSection.ACCESS, SettingsRow.RomsTree.key).press(Button.A)
        val library = tree.on(SettingsInput.Picked("content://tree/primary%3AROMs", "primary:ROMs"))
        assertTrue(library.v.treeGranted)
        assertNull(library.settings!!.notice)
        assertEquals(listOf<Effect>(SettingsEffect.Tree("content://tree/primary%3AROMs", "primary:ROMs", root = null)), effects)

        val other = tree.on(SettingsInput.Picked("content://tree/primary%3ADownload", "primary:Download"))
        assertFalse(other.v.treeGranted)
        assertEquals(SettingsNotice(SettingsRow.RomsTree.key, "That isn't the library folder"), other.settings!!.notice)
        assertNull("the notice goes with the cursor", other.press(Button.UP).settings!!.notice)
    }

    @Test
    fun `a console's own folder is picked inside the library folder`() {
        val row = SettingsRow.Folder(psx.id)
        val pick = at(SettingsSection.LIBRARY, row.key).press(Button.A)
        assertEquals(row, pick.settings!!.picking)

        val mine = pick.on(SettingsInput.Picked("content://tree/x", "primary:ROMs/PS1 games"))
        assertEquals(ConsoleSetting(psx.id, psx.name, "PS1 games", overridden = true, builtIn = "psx"), mine.v.console(psx.id))
        assertEquals(listOf<Effect>(SettingsEffect.Folder(psx.id, "PS1 games")), effects)

        val builtIn = pick.on(SettingsInput.Picked("content://tree/x", "primary:ROMs/psx"))
        assertEquals(psx, builtIn.v.console(psx.id))
        assertEquals(listOf<Effect>(SettingsEffect.Folder(psx.id, "")), effects)

        val outside = pick.on(SettingsInput.Picked("content://tree/x", "primary:Download/psx"))
        assertEquals(psx, outside.v.console(psx.id))
        assertEquals("Pick a folder directly in the library folder", outside.settings!!.notice?.text)
    }

    @Test
    fun `all files access opens the system's page`() {
        at(SettingsSection.ACCESS, SettingsRow.AllFiles.key).press(Button.A)
        assertEquals(listOf<Effect>(SettingsEffect.AllFilesAccess), effects)
        opened().on(SettingsInput.Resumed)
        assertEquals("back in front, the grants are read again", listOf<Effect>(SettingsEffect.Check), effects)
        StoreFixtures.loaded().on(SettingsInput.Resumed)
        assertEquals("not while the page is closed", emptyList<Effect>(), effects)
    }

    @Test
    fun `Vita3K's storage is allowed from Access, the picker at Vita3K's, once Vita3K ZX is installed`() {
        assertEquals(
            listOf(SettingsRow.AllFiles, SettingsRow.RomsTree, SettingsRow.Vita3k),
            SettingsRow.of(SettingsSection.ACCESS, values),
        )
        // Without Vita3K ZX there is nothing to allow: A does nothing.
        val none = at(SettingsSection.ACCESS, SettingsRow.Vita3k.key).press(Button.A)
        assertEquals(emptyList<Effect>(), effects)
        assertNull(none.settings!!.picking)

        val zx = values.copy(vita3kInstalled = true)
        val pick = at(SettingsSection.ACCESS, SettingsRow.Vita3k.key, zx).press(Button.A)
        assertEquals(listOf<Effect>(SettingsEffect.PickVita3k), effects)
        assertEquals(SettingsRow.Vita3k, pick.settings!!.picking)

        // Vita3K's folder is its own provider's, not the storage's: the backend keeps the grant or says why not.
        val tree = "content://org.vita3k.emulator.ikhoeyZX.provider/tree/VitaRoot"
        val picked = pick.on(SettingsInput.Picked(tree, "VitaRoot"))
        assertEquals(listOf<Effect>(SettingsEffect.Vita3kTree(tree)), effects)
        assertNull(picked.settings!!.picking)
        assertNull(picked.settings!!.notice)
        val refused = picked.on(SettingsInput.Notice(SettingsRow.Vita3k.key, "That isn't Vita3K's storage"))
        assertEquals(SettingsNotice(SettingsRow.Vita3k.key, "That isn't Vita3K's storage"), refused.settings!!.notice)

        val cancelled = pick.on(SettingsInput.Picked(null, null))
        assertEquals(emptyList<Effect>(), effects)
        assertNull(cancelled.settings!!.picking)
    }

    @Test
    fun `Refresh catalog takes one console or every one, never one twice at once`() {
        val one = at(SettingsSection.CATALOG, SettingsRow.Refresh(psx.id).key).press(Button.A)
        assertEquals(listOf<Effect>(SettingsEffect.Refresh(listOf(psx.id))), effects)
        assertEquals(setOf(psx.id), one.v.refreshing)
        one.press(Button.A)
        assertEquals(emptyList<Effect>(), effects)

        one.press(*Array(2) { Button.UP }, Button.A)
        assertEquals("every console not under way already", listOf<Effect>(SettingsEffect.Refresh(listOf(gba.id))), effects)
    }

    @Test
    fun `a system file is removed with a second A, after its plan shows`() {
        val row = SettingsRow.Bios(bios).key
        val asked = at(SettingsSection.SYSTEM, row).press(Button.A)
        assertEquals(listOf<Effect>(SettingsEffect.PlanRemoval(bios)), effects)
        assertEquals(SystemRemoval(bios), asked.settings!!.removal)
        asked.press(Button.A)
        assertEquals("not before its plan is there", emptyList<Effect>(), effects)

        val plan = RemovalAsk(goes = listOf("bios/scph1001.bin" to 524_288L), stays = emptyList())
        val shown = asked.on(SettingsInput.RemovalPlanned(bios, plan))
        assertEquals(plan, shown.settings!!.removal?.plan)

        val removed = shown.press(Button.A)
        assertEquals(listOf<Effect>(SettingsEffect.Remove(bios)), effects)
        assertNull(removed.settings!!.removal)

        assertNull("B keeps it", shown.press(Button.B).settings!!.removal)
        assertNotNull("and stays on the page", shown.press(Button.B).settings)
        shown.tap(SettingsTap.ConfirmRemoval)
        assertEquals("the bottom screen's hold", listOf<Effect>(SettingsEffect.Remove(bios)), effects)

        val blocked = asked.on(SettingsInput.RemovalPlanned(bios, plan.copy(blocked = "It's being installed")))
        blocked.press(Button.A)
        assertEquals(emptyList<Effect>(), effects)
        blocked.tap(SettingsTap.ConfirmRemoval)
        assertEquals(emptyList<Effect>(), effects)

        val failed = removed.on(SettingsInput.Notice(row, "No access to all files"))
        assertEquals("No access to all files", failed.settings!!.notice?.text)
    }

    @Test
    fun `the cursor stays on its row when rows come before it`() {
        val psxFolder = at(SettingsSection.LIBRARY, SettingsRow.Folder(psx.id).key)
        val more = values.copy(consoles = listOf(ConsoleSetting("atari_lynx", "Atari Lynx", null, false, null), gba, psx))
        val loaded = psxFolder.on(SettingsInput.Loaded(more))
        assertEquals(SettingsRow.Folder(psx.id), loaded.settings!!.row(loaded.v))
        assertEquals(more, loaded.v)
    }

    @Test
    fun `a tap on a row puts the cursor there, also when the row's action changes nothing`() {
        val open = opened()
        val access = open.tap(SettingsTap.Section(SettingsSection.ACCESS))

        // All files access: the system's page, and the cursor on the row.
        val allFiles = access.tap(SettingsTap.Row(SettingsRow.AllFiles.key))
        assertEquals(listOf<Effect>(SettingsEffect.AllFilesAccess), effects)
        assertEquals(SettingsRow.AllFiles, allFiles.settings!!.row(allFiles.v))

        // Vita3K without Vita3K ZX: nothing to allow, but the cursor is there.
        val vita = access.tap(SettingsTap.Row(SettingsRow.Vita3k.key))
        assertEquals(emptyList<Effect>(), effects)
        assertEquals(SettingsRow.Vita3k, vita.settings!!.row(vita.v))

        // The volume tapped at the notch it's on, a credit in About.
        val sound = open.tap(SettingsTap.Section(SettingsSection.SOUND))
        val volume = sound.tap(SettingsTap.Step(SettingsRow.Volume.key, 0))
        assertEquals(emptyList<Effect>(), effects)
        assertEquals(SettingsRow.Volume, volume.settings!!.row(volume.v))
        val volumeRow = sound.tap(SettingsTap.Row(SettingsRow.Volume.key))
        assertEquals(SettingsRow.Volume, volumeRow.settings!!.row(volumeRow.v))

        val about = open.tap(SettingsTap.Section(SettingsSection.ABOUT)).tap(SettingsTap.Row(SettingsRow.About(2).key))
        assertEquals(SettingsRow.About(2), about.settings!!.row(about.v))
    }

    @Test
    fun `a folder set stays what it was set to while the preferences still read the one before`() {
        val gbaFolder = at(SettingsSection.LIBRARY, SettingsRow.Folder(gba.id).key)
        val gb = gbaFolder.press(Button.RIGHT)
        assertEquals(listOf<Effect>(SettingsEffect.Folder(gba.id, "gb")), effects)
        assertEquals(gba.copy(folder = "gb", overridden = true), gb.v.console(gba.id))

        // The folder is written once the steps rest: a change of something else is read before that.
        val before = gb.on(SettingsInput.Loaded(values.copy(musicVolume = 4)))
        assertEquals(4, before.v.musicVolume)
        assertEquals("not stepped back to the built-in folder", gba.copy(folder = "gb", overridden = true), before.v.console(gba.id))
        val next = before.press(Button.RIGHT)
        assertEquals("the next step goes on from the folder shown", listOf<Effect>(SettingsEffect.Folder(gba.id, "lynx")), effects)

        // Read back: the preferences' from now on.
        val written = values.copy(consoles = listOf(gba.copy(folder = "lynx", overridden = true), psx))
        val read = next.on(SettingsInput.Loaded(written))
        assertEquals(emptyMap<String, String>(), read.settings!!.folders)
        assertEquals(gba, read.on(SettingsInput.Loaded(values)).v.console(gba.id))

        // A write that failed (or was cleaned up into another name): the preferences say what it is.
        val failed = before.on(SettingsInput.FolderSet(gba.id, "gb")).on(SettingsInput.Loaded(values))
        assertEquals(gba, failed.v.console(gba.id))
        assertEquals("only the folder it was set to", mapOf(gba.id to "lynx"), next.on(SettingsInput.FolderSet(gba.id, "gb")).settings!!.folders)
    }

    @Test
    fun `the settings' data comes in whether or not the page is open`() {
        val closed = StoreFixtures.loaded().on(SettingsInput.Loaded(values))
        assertNull(closed.settings)
        assertEquals(values, closed.v)
        assertEquals(StoreFixtures.loaded().store, closed.store)
    }

    private companion object {
        const val DEFAULT_ROOT = "/storage/emulated/0/ROMs"
    }
}
