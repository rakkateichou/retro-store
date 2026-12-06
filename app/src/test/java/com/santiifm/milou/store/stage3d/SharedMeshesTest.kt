package com.santiifm.milou.store.stage3d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Objects of one shape share its meshes: made once, kept a while after the last user, then destroyed. */
class SharedMeshesTest {
    private val made = mutableListOf<String>()
    private val destroyed = mutableListOf<String>()
    private val meshes = SharedMeshes<String>(keepIdle = 2) { destroyed += it }

    private fun take(key: String) = meshes.take(key) { "mesh:$key".also { made += it } }

    @Test
    fun `the objects of a shape share one mesh, made once`() {
        val a = take("PS2:exterior")
        val b = take("PS2:exterior")
        assertSame(a, b)
        assertEquals(listOf("mesh:PS2:exterior"), made)
        meshes.release("PS2:exterior")
        meshes.release("PS2:exterior")
        assertEquals("kept for the next shelf of its format", emptyList<String>(), destroyed)
        take("PS2:exterior")
        assertEquals("not made again", 1, made.size)
    }

    @Test
    fun `past the ones kept, the mesh let go of longest ago is destroyed, never one in use`() {
        take("a"); take("b"); take("c"); take("d")
        meshes.release("a"); meshes.release("b")
        assertEquals(emptyList<String>(), destroyed)
        meshes.release("c")
        assertEquals(listOf("mesh:a"), destroyed)
        assertEquals(3, meshes.size)
        meshes.clear()
        assertEquals(setOf("mesh:a", "mesh:b", "mesh:c", "mesh:d"), destroyed.toSet())
        assertEquals(0, meshes.size)
    }
}
