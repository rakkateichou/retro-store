package com.santiifm.milou.store.model

import com.santiifm.milou.store.stage3d.kit.FloppyHardware
import org.junit.Assert.*
import org.junit.Test

class PcMediaTest {
    @Test fun `the year is a fallback for unlabeled early PC releases`() {
        assertTrue(PcMedia.floppy("Lemmings", GameMeta(year = "1991")))
        assertTrue(PcMedia.floppy("System Shock", GameMeta(year = "1994")))
        assertFalse(PcMedia.floppy("Blur", GameMeta(year = "2010")))
        assertFalse(PcMedia.floppy("Myst", GameMeta(year = "1993")))
        assertFalse(PcMedia.floppy("System Shock CD-ROM", GameMeta(year = "1994")))
        assertTrue(PcMedia.floppy("Floppy Edition", GameMeta(year = "1996")))
        assertFalse(PcMedia.floppy("Lemmings", GameMeta(year = "1991", floppy = false)))
        assertNull(PcMedia.label("CD and floppy editions"))
    }

    @Test fun `the model contains front and back metalwork within the shell perimeter`() {
        val mesh = FloppyHardware.mesh(1f, 3.3f)
        assertTrue(mesh.vertexCount > 50)
        assertTrue(mesh.boundsMin()[2] < -1.65f && mesh.boundsMax()[2] > 1.65f)
        assertTrue(mesh.boundsMax()[1] <= 47.1f && mesh.boundsMax()[0] <= 45f)
        assertTrue(mesh.tangents().all(Float::isFinite))
    }
}
