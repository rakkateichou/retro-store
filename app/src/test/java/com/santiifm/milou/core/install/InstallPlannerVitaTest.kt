package com.santiifm.milou.core.install

import com.santiifm.milou.core.platform.PlatformCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PS Vita games are installed by Vita3K into its own storage, never copied or extracted into `ROMs/psvita`: Cocoon takes
 * every file in that folder for a game (its platform regex accepts any name not starting with a dot), and only its
 * `.dpt` stubs launch (research/vita.md §2.3-2.4).
 */
class InstallPlannerVitaTest {
    private val vita = PlatformCatalog.PSVITA

    @Test
    fun `a PKG goes to the emulator and nothing into the library`() {
        val plan = InstallPlanner.plan(vita, "Gravity Rush (USA).pkg")

        assertEquals(InstallPlan.EmulatorInstall("psvita", "Gravity Rush (USA).pkg"), plan)
        assertEquals(emptyList<String>(), plan.paths)
    }

    @Test
    fun `no file of the PS Vita is ever copied, extracted or listed`() {
        val files = listOf(
            "Gravity Rush (USA).pkg" to emptyList(),
            "WipEout 2048 (USA).vpk" to emptyList(),
            "Game (USA).zip" to listOf(ArchiveEntry("Game (USA).vpk", 900)),
            "Game (Europe).7z" to listOf(ArchiveEntry("app/eboot.bin", 9), ArchiveEntry("app/sce_sys/param.sfo", 1)),
            "Game (USA).m3u" to emptyList(),
            "Game (USA) (Disc 1).pkg" to emptyList(),
            "[BIOS] PS Vita Firmware (World).bin" to emptyList(),
            "scph1001.bin" to emptyList(),
            "sub/folder/Game (Japan).pkg" to emptyList(),
        )
        for ((name, entries) in files) {
            for (keepZip in listOf(true, false)) for (layout in DiscLayout.entries) {
                val plan = InstallPlanner.plan(vita, name, entries, keepZip, layout)
                assertTrue("$name keepZip=$keepZip $layout: $plan", plan is InstallPlan.EmulatorInstall)
                assertEquals(name, emptyList<String>(), plan.paths)
            }
        }
    }

    @Test
    fun `the console from the PS Vita list gets the emulator install`() {
        val platform = PlatformCatalog.forConsole("sony_playstation_vita", "Playstation Vita")
        assertEquals(
            InstallPlan.EmulatorInstall("psvita", "Persona 4 Golden (USA).pkg"),
            InstallPlanner.plan(platform, "Persona 4 Golden (USA).pkg"),
        )
    }

    @Test
    fun `the other PlayStations are installed into their folders as before`() {
        assertEquals(InstallPlan.Copy("psp/Game (USA).iso"), InstallPlanner.plan(PlatformCatalog.PSP, "Game (USA).iso"))
        assertEquals(InstallPlan.Copy("bios/scph1001.bin"), InstallPlanner.plan(PlatformCatalog.PSX, "scph1001.bin"))
    }
}
