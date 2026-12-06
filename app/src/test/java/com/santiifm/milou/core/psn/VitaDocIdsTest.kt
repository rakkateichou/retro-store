package com.santiifm.milou.core.psn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where things are in Vita3K ZX's storage, as its DocumentsProvider names them (research/vita.md 2.1). */
class VitaDocIdsTest {
    @Test
    fun `a document id is the root and the path under files-vita`() {
        assertEquals("VitaRoot:ux0/app/PCSA00011", VitaDocIds.docId("ux0/app/PCSA00011"))
        assertEquals("VitaRoot:retrostore-inbox", VitaDocIds.docId("/retrostore-inbox/"))
        assertEquals("ux0/app/PCSA00011", VitaDocIds.pathOf("VitaRoot:ux0/app/PCSA00011"))
        assertEquals("", VitaDocIds.pathOf("VitaRoot"))
        assertNull(VitaDocIds.pathOf("primary:Android/data"))
    }

    @Test
    fun `only the root itself is the grant`() {
        assertTrue(VitaDocIds.isRootTree("VitaRoot"))
        assertTrue(VitaDocIds.isRootTree("VitaRoot:"))
        assertFalse(VitaDocIds.isRootTree("VitaRoot:ux0"))
        assertFalse(VitaDocIds.isRootTree("primary:"))
    }

    @Test
    fun `Vita3K reads the inbox PKG from its own storage`() {
        assertEquals(
            "retrostore-inbox/UP9000-PCSA00011_00-PDUSAP1648614961.pkg",
            VitaDocIds.inboxPkg("UP9000-PCSA00011_00-PDUSAP1648614961"),
        )
        assertEquals("retrostore-inbox/___x.pkg", VitaDocIds.inboxPkg("../x"))
        assertEquals(
            "/storage/emulated/0/Android/data/org.vita3k.emulator.ikhoeyZX/files/vita/retrostore-inbox/A.pkg",
            VitaDocIds.absolutePath("/storage/emulated/0/", "retrostore-inbox/A.pkg"),
        )
    }

    @Test
    fun `a title's app, patch, add-ons and licences may be removed, nothing else`() {
        assertEquals(
            listOf("ux0/app/PCSA00011", "ux0/patch/PCSA00011", "ux0/addcont/PCSA00011", "ux0/license/PCSA00011"),
            VitaDocIds.removable("PCSA00011"),
        )
        VitaDocIds.removable("PCSA00011").forEach { assertTrue(it, VitaDocIds.isRemovable(it)) }
        for (path in listOf(
            "ux0/user/00/savedata/PCSA00011", "ux0/user", "ux0/app", "ux0/app/", "ux0/app/PCSA00011/sce_sys",
            "ux0/app/PCSA00011/../../user", "ux0/app/../user/00", "ux0", "", "retrostore-inbox", "ux0/app/pcsa00011",
            "ux0/license", "ux0/license/PCSA00011/x.rif",
        )) assertFalse(path, VitaDocIds.isRemovable(path))
    }

    @Test
    fun `paths are only made for title ids`() {
        assertEquals("ux0/app/PCSA00011/sce_sys/param.sfo", VitaDocIds.paramSfo("PCSA00011"))
        assertEquals("ux0/app/PCSA00011/eboot.bin", VitaDocIds.eboot("PCSA00011"))
        assertThrows(IllegalArgumentException::class.java) { VitaDocIds.app("../../user") }
        assertThrows(IllegalArgumentException::class.java) { VitaDocIds.removable("") }
    }
}
