package com.santiifm.milou.core.install

import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.data.library.DiskFileOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The removal plan of a PS Vita game: whatever the remover gathered, only an app's, patch's or add-ons' folder goes. */
class VitaRemovalPlanTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun plan(platform: com.santiifm.milou.core.platform.Platform, folders: List<VitaFolder>?) = RemovalPlanner.plan(
        RemovalInput(
            RemovalScope.Title("sony_playstation_vita", "Gravity Rush"), "Gravity Rush", tmp.root, platform, null,
            vitaFolders = folders,
        ),
        DiskFileOps,
    )

    @Test
    fun `never the saves, nor anything but a title's app, patch and add-ons`() {
        val plan = plan(
            PlatformCatalog.PSVITA,
            listOf(
                VitaFolder("ux0/user/00/savedata/PCSA00011", 1), VitaFolder("ux0/app/PCSA00011", 2),
                VitaFolder("ux0/app/PCSA00011/../../user", 3), VitaFolder("ux0/app/PCSA00011", 2), VitaFolder("ux0/app", 4),
                VitaFolder("ux0/addcont/PCSA00011", 5),
            ),
        )

        assertEquals(listOf("ux0/app/PCSA00011", "ux0/addcont/PCSA00011"), plan.vitaFolders.map { it.path })
        assertEquals(7L, plan.bytes)
        assertFalse(plan.appDataStays)
        assertFalse("its folders are something to remove", plan.isEmpty)
    }

    @Test
    fun `without the grant the game stays in Vita3K`() {
        val plan = plan(PlatformCatalog.PSVITA, null)

        assertTrue(plan.appDataStays)
        assertTrue(plan.vitaFolders.isEmpty())
    }

    @Test
    fun `another console's removal has no Vita3K folders`() {
        val plan = plan(PlatformCatalog.PSP, listOf(VitaFolder("ux0/app/PCSA00011", 2)))

        assertTrue(plan.vitaFolders.isEmpty())
        assertFalse(plan.appDataStays)
    }

    @Test
    fun `a plan with other Vita3K folders isn't the one confirmed`() {
        val one = plan(PlatformCatalog.PSVITA, listOf(VitaFolder("ux0/app/PCSA00011", 2)))
        val two = plan(PlatformCatalog.PSVITA, listOf(VitaFolder("ux0/app/PCSA00011", 2), VitaFolder("ux0/patch/PCSA00011", 2)))

        assertFalse(one.sameAs(two))
        assertTrue(one.sameAs(plan(PlatformCatalog.PSVITA, listOf(VitaFolder("ux0/app/PCSA00011", 9)))))
    }
}
