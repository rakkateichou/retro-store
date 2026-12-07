package com.santiifm.milou.store.stage3d.kit

import com.santiifm.milou.store.stage3d.MeshData
import com.santiifm.milou.store.stage3d.V3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sign

/** The stamped shutter and drive hub, modelled in millimetres in tools/floppy-model/build.py. */
internal object FloppyHardware {
    private val triangles: FloatArray by lazy {
        val bytes = checkNotNull(javaClass.getResourceAsStream("/models/floppy-hardware.stl")).use { it.readBytes() }
        val stl = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        stl.position(80)
        val count = stl.int
        require(count in 1..8192 && bytes.size == 84 + 50 * count)
        FloatArray(count * 9).also { vertices ->
            repeat(count) { i ->
                stl.position(stl.position() + 12)
                for (j in 0..8) vertices[i * 9 + j] = stl.float
                stl.short
            }
        }
    }

    fun mesh(scale: Float, thickness: Float): MeshData = MeshData().apply {
        fun vertex(i: Int): V3 {
            val z = triangles[i + 2]
            val depth = if (abs(z) >= 1.65f) sign(z) * (thickness / 2 + (abs(z) - 1.65f) * scale)
                else z * thickness / 3.3f
            return V3(triangles[i] * scale, triangles[i + 1] * scale, depth)
        }
        for (i in triangles.indices step 9) triangle(0, vertex(i), vertex(i + 3), vertex(i + 6))
    }
}
