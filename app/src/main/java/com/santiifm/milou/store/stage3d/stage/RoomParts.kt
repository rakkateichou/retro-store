package com.santiifm.milou.store.stage3d.stage

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.santiifm.milou.R
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.StoreDisplay
import com.santiifm.milou.store.stage3d.GpuMesh
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.MeshData
import com.santiifm.milou.store.stage3d.PrintShop
import com.santiifm.milou.store.stage3d.StageSet
import com.santiifm.milou.store.stage3d.Store3dCore
import com.santiifm.milou.store.stage3d.TexturePool
import com.santiifm.milou.store.stage3d.V3
import com.santiifm.milou.store.stage3d.linearRgba
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the room's parts share (main thread): one unit quad mesh for every flat print, the furniture's meshes and
 * materials (a plank of each size, a back panel of each height), and the pool of the flat prints' textures.
 */
class RoomKit(val core: Store3dCore, private val resources: Resources) {
    val engine = core.engine
    val tm = engine.transformManager
    val rm = engine.renderableManager
    private val em = EntityManager.get()

    /** A 1 x 1 quad from (0, 0) right and down (CSS): scaled to each print's size. */
    private val unit: GpuMesh = GpuMesh.upload(engine, MeshData().apply {
        quad(0, V3(0f, 0f, 0f), V3(1f, 0f, 0f), V3(1f, -1f, 0f), V3(0f, -1f, 0f))
    })

    /** The flat prints' textures by what they show: a label drawn once is shared until the pool needs the room. */
    val prints = TexturePool<String, Texture>(UI_BUDGET, destroy = { engine.destroyTexture(it) })

    private val meshes = HashMap<String, GpuMesh>()
    private val plankMi: MaterialInstance = core.material(Store3dCore.Finish.PLASTIC, null)
    private val backMi: MaterialInstance = core.material(Store3dCore.Finish.MATTE_PRINT, null)
    private val finishes = mutableMapOf<Int, Pair<MaterialInstance, Texture>>()

    private fun finish(drawable: Int): MaterialInstance = finishes.getOrPut(drawable) {
        val texture = PrintShop.upload(core, BitmapFactory.decodeResource(resources, drawable), recycle = true)
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT).apply { anisotropy = 8f }
        core.material(Store3dCore.Finish.MATTE_PRINT, texture).apply {
            setParameter("baseColorMap", texture, sampler)
        } to texture
    }.first

    fun wallpaper(parent: Int, display: Boolean): Int {
        val mesh = meshes.getOrPut("wall:$display") { GpuMesh.upload(engine, LibraryFurniture.wallpaper(display)) }
        return furniture(parent, Mat4(), mesh, finish(R.drawable.library_wallpaper), shadows = false)
    }

    private val brass = lazy { core.material(Store3dCore.Finish.PLASTIC, null, linearRgba(0xffa6814b.toInt())) }

    fun downloadStand(parent: Int, line: Float): Int {
        val radius = SceneLayout.DOWNLOAD_RADIUS
        val mesh = meshes.getOrPut("download-stand") {
            GpuMesh.upload(engine, MeshData().apply { disc(radius, .02f, 7f, 96, intArrayOf(0, 1, 1)) })
        }
        val at = StageSet.platterAt(SceneLayout.W / 2, line, 7f).scale(1f, .48f, 1f)
        return furniture(parent, at, mesh, finish(R.drawable.library_oak), shadows = true, trim = brass.value)
    }

    fun oakShelf(parent: Int, at: Mat4, width: Float, depth: Float, lip: Float): Int {
        val mesh = meshes.getOrPut("oak:$width:$depth:$lip") { GpuMesh.upload(engine, LibraryFurniture.shelf(width, depth, lip)) }
        return furniture(parent, at, mesh, finish(R.drawable.library_oak), shadows = true, trim = backMi)
    }

    /** A node under [parent] (0: none) at [at]. */
    fun node(parent: Int, at: Mat4 = Mat4()): Int {
        val e = em.create()
        if (parent == 0) tm.create(e, 0, at.m) else tm.create(e, tm.getInstance(parent), at.m)
        return e
    }

    fun setTransform(e: Int, m: Mat4) = tm.setTransform(tm.getInstance(e), m.m)

    /** A pool of light fixed to the bay. Games scroll through it while the wall and wood stay lit. */
    fun shelfLamp(parent: Int, line: Float, lamp: StoreDisplay.Lamp): Int {
        val e = node(parent, Mat4().translate(lamp.x * SceneLayout.W, -line + 150f, 116f))
        val rgb = linearRgba(lamp.tint)
        LightManager.Builder(LightManager.Type.POINT)
            .color(rgb[0], rgb[1], rgb[2])
            .intensity(5_000_000_000f) // World distances are in shelf dp, including the inverse-square falloff.
            .falloff(315f)
            .build(engine, e)
        return e
    }

    fun destroyNode(e: Int, scene: Scene?) {
        scene?.removeEntity(e)
        if (rm.hasComponent(e)) rm.destroy(e)
        if (tm.hasComponent(e)) tm.destroy(e)
        em.destroy(e)
    }

    /** A plank (StageSet.plankMesh) under [parent], its top's middle at [at]; receives the objects' shadows. */
    fun plank(parent: Int, at: Mat4, width: Float, depth: Float, lip: Float): Int {
        val mesh = meshes.getOrPut("plank:$width:$depth:$lip") { GpuMesh.upload(engine, StageSet.plankMesh(width, depth, lip)) }
        return furniture(parent, at, mesh, plankMi, shadows = true)
    }

    /**
     * Milou r: a bookend on a Library plank (StageSet.bookendMesh), painted [BOOKEND_TONES] [tone]: its plate's bottom
     * left at [at], [h] dp tall; receives the games' shadows.
     */
    fun bookend(parent: Int, at: Mat4, h: Float, tone: Int): Int {
        val paint = BOOKEND_TONES[Math.floorMod(tone, BOOKEND_TONES.size)]
        val mesh = meshes.getOrPut("bookend:$h:$paint") { GpuMesh.upload(engine, StageSet.bookendMesh(h, paint)) }
        return furniture(parent, at, mesh, plankMi, shadows = true)
    }

    /** A bay's back panel (StageSet.backMesh) under [parent], its top left at [at]. */
    fun back(parent: Int, at: Mat4, width: Float, height: Float, shop: Boolean): Int {
        val mesh = meshes.getOrPut("back:$width:$height:$shop") { GpuMesh.upload(engine, StageSet.backMesh(width, height, shop)) }
        return furniture(parent, at, mesh, backMi, shadows = false)
    }

    private fun furniture(parent: Int, at: Mat4, mesh: GpuMesh, mi: MaterialInstance, shadows: Boolean, trim: MaterialInstance = mi): Int {
        val e = node(parent, at)
        mesh.renderable(engine, e, mapOf(0 to mi, 1 to trim), blended = false, shadows = false)
        rm.setReceiveShadows(rm.getInstance(e), shadows)
        return e
    }

    /** A flat print's quad entity under [parent], with its own material instance (a white texture until it has one). */
    fun quad(parent: Int, rgba: FloatArray, priority: Int, depthCulling: Boolean): Pair<Int, MaterialInstance> {
        val e = node(parent)
        val mi = core.material(Store3dCore.Finish.UNLIT_FADE, core.white, rgba)
        if (!depthCulling) mi.setDepthCulling(false)
        mi.setDepthWrite(false)
        unit.renderable(engine, e, mapOf(0 to mi), blended = true, shadows = false)
        rm.setPriority(rm.getInstance(e), priority)
        return e to mi
    }

    /** Uploads a drawn print (recycled once it is on the GPU) and its size in bytes, for [prints]. */
    fun upload(bmp: Bitmap): Pair<Texture, Long> {
        val bytes = TexturePool.bytesOf(bmp.width, bmp.height)
        return PrintShop.upload(core, bmp, recycle = true) to bytes
    }

    fun destroy() {
        prints.clear()
        meshes.values.forEach { it.destroy(engine) }
        meshes.clear()
        unit.destroy(engine)
        engine.destroyMaterialInstance(plankMi)
        engine.destroyMaterialInstance(backMi)
        if (brass.isInitialized()) engine.destroyMaterialInstance(brass.value)
        for ((material, texture) in finishes.values) {
            engine.destroyMaterialInstance(material)
            engine.destroyTexture(texture)
        }
        finishes.clear()
    }

    companion object {
        const val UI_BUDGET = 48L * 1024 * 1024

        /** A bookend's paint: steel, brick red, teal, mustard. */
        val BOOKEND_TONES = intArrayOf(0xFF8E949C.toInt(), 0xFFA8432F.toInt(), 0xFF2F7385.toInt(), 0xFFC4922F.toInt())
    }
}

/**
 * One flat print standing in the room: a quad on [RoomKit]'s unit mesh, under [parent], unlit and blended, its
 * texture from the kit's pool by key. [tint] multiplies it (linear RGB; [Unfilm.GAIN] shows it as drawn).
 */
class Quad(
    private val kit: RoomKit,
    parent: Int,
    private var scene: Scene,
    priority: Int = 6,
    depthCulling: Boolean = true,
    private var tint: FloatArray = floatArrayOf(Unfilm.GAIN, Unfilm.GAIN, Unfilm.GAIN, 1f),
) {
    val entity: Int
    private val mi: MaterialInstance
    private var key: String? = null
    private val m = Mat4()
    var shown = true
        private set
    private var alpha = 1f

    /** Its size in dp, from its texture (or as set). */
    var w = 0f
        private set
    var h = 0f
        private set

    /** Shows nothing until it has a print or a colour (not the white it starts with). */
    private var ready = false
    private var dead = false

    /** The print [printAsync] draws now, and what to do once it is shown. */
    private var drawing: String? = null
    private var onShown: ((Quad) -> Unit)? = null

    init {
        val (e, mat) = kit.quad(parent, floatArrayOf(0f, 0f, 0f, 0f), priority, depthCulling)
        entity = e
        mi = mat
        scene.addEntity(e)
    }

    private fun apply(k: Float = dimK) {
        if (ready) mi.setParameter("baseColorFactor", tint[0] * k, tint[1] * k, tint[2] * k, tint[3] * alpha)
    }

    /** Shows the print [key], drawing it with [draw] if the pool doesn't have it; its size is the bitmap's / [scale]. */
    fun print(key: String, scale: Float, draw: () -> Bitmap) {
        if (key == this.key) return
        var bw = 0
        var bh = 0
        val tex = kit.prints.acquire(key) {
            val bmp = draw()
            bw = bmp.width; bh = bmp.height
            kit.upload(bmp)
        }
        if (bw == 0) { bw = tex.getWidth(0); bh = tex.getHeight(0) }
        this.key?.let { kit.prints.release(it) }
        this.key = key
        w = bw / scale
        h = bh / scale
        mi.setParameter("baseColorMap", tex, kit.core.printSampler)
        tint = PRINT_TINT
        ready = true
        apply()
        kit.prints.trim()
    }

    /**
     * Shows the print [key] as [print] does, but a print the pool doesn't have is drawn on [Dispatchers.Default] (text
     * layout, its shadow and [Unfilm] are milliseconds a print, too many for the turn of a key press): the print shown
     * until then stays. [shown] runs on the main thread once [key] is shown (at once when the pool has it), with the
     * quad's new size; a newer key, a plain colour or the quad's end drop a drawing under way.
     */
    fun printAsync(key: String, scale: Float, scope: CoroutineScope, draw: () -> Bitmap, shown: (Quad) -> Unit) {
        if (key == this.key || key in kit.prints) {
            drawing = null
            onShown = null
            print(key, scale) { error("pooled") }
            shown(this)
            return
        }
        onShown = shown
        if (key == drawing) return
        drawing = key
        scope.launch {
            val bmp = withContext(Dispatchers.Default) { draw() }
            if (dead || drawing != key) {
                bmp.recycle()
                return@launch
            }
            val then = onShown
            drawing = null
            onShown = null
            if (key in kit.prints) bmp.recycle() // another quad drew it meanwhile
            print(key, scale) { bmp }
            then?.invoke(this@Quad)
        }
    }

    /** Whether the pool has the print [key] now (an async drawer then needn't draw it). */
    fun has(key: String) = key == this.key || key in kit.prints

    /** A plain colour (linear RGBA factor): no print. */
    fun plain(rgba: FloatArray) {
        drawing = null
        onShown = null
        key?.let { kit.prints.release(it) }
        key = null
        tint = rgba
        mi.setParameter("baseColorMap", kit.core.white, kit.core.printSampler)
        ready = true
        apply()
    }

    fun opacity(a: Float) {
        if (a == alpha) return
        alpha = a
        apply(dimK)
    }

    private var dimK = 1f

    /** Darkens it toward black ([k] 1: as it is). */
    fun dim(k: Float) {
        if (k == dimK) return
        dimK = k
        apply(k)
    }

    /** Its top left at ([x], [y]) CSS dp in its parent, [z] toward the viewer, [w] x [h] dp (0: its print's size). */
    fun place(x: Float, y: Float, z: Float = 0f, w: Float = 0f, h: Float = 0f) {
        if (w > 0f) this.w = w
        if (h > 0f) this.h = h
        kit.setTransform(entity, m.identity().translate(x, -y, z).scale(this.w, this.h, 1f))
    }

    fun show(on: Boolean) {
        if (on == shown) return
        shown = on
        if (on) scene.addEntity(entity) else scene.removeEntity(entity)
    }

    fun destroy() {
        dead = true
        drawing = null
        onShown = null
        key?.let { kit.prints.release(it) }
        key = null
        kit.destroyNode(entity, scene)
        kit.engine.destroyMaterialInstance(mi)
    }
}

/** What a flat print is multiplied by: shown as drawn ([Unfilm]). */
private val PRINT_TINT = floatArrayOf(Unfilm.GAIN, Unfilm.GAIN, Unfilm.GAIN, 1f)

/** dir-d.css `outline: 3px solid var(--focus); outline-offset: 3px`: four thin quads round a rectangle. */
class FocusRing(kit: RoomKit, parent: Int, scene: Scene, private val x: Float, private val y: Float, private val w: Float, private val h: Float, z: Float = 0.5f) {
    private val sides = List(4) { Quad(kit, parent, scene, priority = 6).also { it.plain(Unfilm.factor(0xFFFFFFFF.toInt())) } }

    init {
        val o = 3f
        val t = 3f
        val l = x - o - t
        val tp = y - o - t
        val ow = w + 2 * (o + t)
        val oh = h + 2 * (o + t)
        sides[0].place(l, tp, z, ow, t)
        sides[1].place(l, tp + oh - t, z, ow, t)
        sides[2].place(l, tp + t, z, t, oh - 2 * t)
        sides[3].place(l + ow - t, tp + t, z, t, oh - 2 * t)
    }

    fun opacity(a: Float) = sides.forEach { it.opacity(a) }

    fun show(on: Boolean) = sides.forEach { it.show(on) }

    fun destroy() = sides.forEach { it.destroy() }
}
