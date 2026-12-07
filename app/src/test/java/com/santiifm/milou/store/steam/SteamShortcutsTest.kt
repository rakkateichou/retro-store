package com.santiifm.milou.store.steam

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SteamShortcutsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun preservesExistingShortcutsAndSeparatesGamesWithTheSameTitle() {
        val dir = temp.newFolder("steam")
        File(dir, "My Portal shortcut.steamappid").writeText("# Daijishou Player Template\n[steamappid] 400\n")
        val other = File(dir, "Twin.steamappid").apply { writeText("[steamappid] 100\n") }
        val installed = listOf(SteamGame(400, "Portal", true), SteamGame(200, "Twin", true))
        val created = SteamShortcuts.sync(dir, installed)
        assertEquals(listOf("Twin (200).steamappid"), created.map { it.name })
        assertEquals("[steamappid] 200\n", created.single().readText())
        assertEquals("[steamappid] 100\n", other.readText())
        assertEquals(emptyList<File>(), SteamShortcuts.sync(dir, installed))
    }
}
