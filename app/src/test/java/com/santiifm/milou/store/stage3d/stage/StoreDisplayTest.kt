package com.santiifm.milou.store.stage3d.stage

import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.StoreDisplay
import com.santiifm.milou.store.stage3d.CaseRig
import com.santiifm.milou.store.stage3d.KitFormats
import com.santiifm.milou.store.stage3d.ObjAppearance
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.RigPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StoreDisplayTest {
    @Test
    fun `turned cases and carts rest on the plank and fit within their slots`() {
        for (format in KitFormats.ALL) {
            val rig = CaseRig(format, format.fit(SceneLayout.OBJ_W, SceneLayout.OBJ_H))
            val w = rig.w
            val h = rig.h
            val d = rig.d
            repeat(64) { i ->
                val id = "${format.key}/$i"
                val rest = StoreDisplay.pose(id, w, h, d)
                val look = ObjLook(shelfYaw = rest.yaw, lean = rest.lean, lift = rest.lift)
                assertFalse("browsing should only load the front prints", ObjAppearance.needsFull(look))
                rig.set(look, 0L, instant = true)
                val pose = RigPose().also { rig.sample(0L, it) }
                val m = PageLayout.poseMatrix(pose)
                var lowest = Float.POSITIVE_INFINITY
                for (x in listOf(-w / 2, w / 2)) for (y in listOf(-h / 2, h / 2)) for (z in listOf(-d / 2, d / 2)) {
                    val corner = m.apply(x, y, z)
                    lowest = minOf(lowest, h / 2 + corner[1])
                    assertTrue("$id over shelf edge", abs(rest.z + corner[2]) < StoreDisplay.DEPTH / 2)
                    assertTrue("$id reaches its neighbour", abs(corner[0]) <= w / 2 + 7f)
                }
                assertEquals("$id floor contact", 0f, lowest, 0.001f)
            }
        }
    }
}
