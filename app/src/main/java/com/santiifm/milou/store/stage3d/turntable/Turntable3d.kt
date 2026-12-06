package com.santiifm.milou.store.stage3d.turntable

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.animation.ValueAnimator
import android.view.TextureView
import android.view.animation.PathInterpolator
import com.google.android.filament.EntityManager
import com.santiifm.milou.store.meta.CoverColors
import com.santiifm.milou.store.stage3d.CoverTones
import com.santiifm.milou.store.stage3d.KitObject3d
import com.santiifm.milou.store.stage3d.Mat4
import com.santiifm.milou.store.stage3d.ObjLook
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.Orient
import com.santiifm.milou.store.stage3d.PrintKey
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.PrintLayout
import com.santiifm.milou.store.stage3d.PrintShop
import com.santiifm.milou.store.stage3d.ScreenRenderer
import com.santiifm.milou.store.stage3d.StageSet
import com.santiifm.milou.store.stage3d.Store3dCore
import com.santiifm.milou.store.stage3d.Tones
import com.santiifm.milou.store.stage3d.turntable.TurntableRenderer.Companion.RES
import com.santiifm.milou.store.ui.theme.CoverSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The bottom screen's turntable in 3D (dir-d.css `.d-tt`): a dark platter and the game's object from the kit standing
 * on it, on a translucent [TextureView] (a normal view: it composites over the details panel and scales with it), on
 * the process's one Engine ([Store3dCore]) and its frame clock, shared with the top screen. The view is the
 * Presentation's, on the real bottom display.
 *
 * The scene is the mockup's turntable (212 x 234 dp, perspective 700 at 50% 24%, the object fitted into 148 x 160 dp
 * standing at 106, 197) drawn [RES] times larger: the stage, the platter and a parent node over the object all scale
 * by [RES] (a CSS stage scaled as a whole draws the same picture, larger), so the zoomed turntable is as sharp as the
 * rest of the screen and the kit's objects and prints stay as they are designed.
 *
 * The prints are the big tier: the front at once, every other side once the cursor rests on the game (the
 * turntable shows them all); a game that leaves takes its loads with it. Its colours are the process's cover colours
 * ([CoverTones]), the top screen's too. Main thread only.
 */
class Turntable3d private constructor(
    private val context: Context,
    private val core: Store3dCore,
    private val covers: CoverSource,
    private val tones: CoverTones,
) : TurntableRenderer {

    override val view = TextureView(context)
    private val screen = ScreenRenderer(core, core.clock, view, perspective = PERSPECTIVE * RES, originX = 0.5f, originY = ORIGIN_Y, translucent = true)
    private val set = StageSet(screen).light().platter(CX * RES, LINE * RES, PLATTER_R * RES, PLATTER_T * RES)
    private val tm = core.engine.transformManager
    private val scaled = EntityManager.get().create().also { tm.create(it, 0, Mat4().scale(RES, RES, RES).m) }
    private val scope = MainScope()
    private var shown: Shown? = null
    private var released = false

    /** The platter's size ([TurntableZoom.platterScale]), moving with the turntable's zoom. */
    private var platterScale = 1f
    private var platterTarget = 1f
    private var platterAnim: ValueAnimator? = null

    /** The game on the platter: its object, the look it was given, and the loads of its prints ([job]). */
    private inner class Shown(var game: TurntableGame, val obj: KitObject3d) {
        val job = Job(scope.coroutineContext[Job])
        var look: ObjLook? = null

        /** Prints being drawn now: a later load (the other sides after the front) doesn't draw them again. */
        val drawing = HashSet<PrintKey>()

        /** The box art (Coil's cached bitmap: never recycled) and the in-game screenshot for the back, when asked. */
        val art: Deferred<Bitmap?> = scope.async(job, CoroutineStart.LAZY) { coverUrl()?.let { PrintShop.loadArt(context, it, ART_PX) } }
        val shot: Deferred<Bitmap?> = scope.async(job, CoroutineStart.LAZY) { coverUrl()?.let(::shotUrl)?.let { PrintShop.loadArt(context, it, ART_PX) } }

        private suspend fun coverUrl(): String? = try {
            covers.url(game.consoleId, game.coverName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    override fun show(game: TurntableGame, turn: Float, instant: Boolean, reduced: Boolean, inspect: Orient?) {
        if (released) return
        val now = System.nanoTime()
        var s = shown
        if (s == null || s.game.id != game.id) {
            s?.let { drop(it) }
            s = make(game)
            shown = s
            s.obj.rig.reduced = reduced
            // dir-d.js syncTT: a game that comes onto the turntable swings in from -55°.
            if (!reduced && !instant) {
                s.obj.set(game.look(turn - SWING), now, instant = true)
                s.look = game.look(turn - SWING)
            }
        } else if (s.game != game) {
            val backBefore = TurntablePrints.back(s.game)
            s.game = game
            // New facts (the media index came in): the back is drawn again with them.
            if (TurntablePrints.back(game) != backBefore && s.obj.full) load(s, game, listOf(TurntablePrints.back(game)))
        }
        s.obj.rig.reduced = reduced
        val look = game.look(turn, inspect = inspect != null)
        if (look != s.look) {
            s.obj.set(look, now, instant = s.look == null || (instant && look.inspect == s.look?.inspect))
            s.look = look
        }
        platter(TurntableZoom.platterScale(inspect != null), reduced)
        // The finger's turn of the inspected medium: at once under the finger; back to none with motion.
        s.obj.orient(inspect ?: Orient.IDENTITY, now, instant = instant && inspect != null)
    }

    /** The platter to [target] in step with the view's zoom (dir-d.css `.d-tt`'s transition), or at once. */
    private fun platter(target: Float, reduced: Boolean) {
        if (target == platterTarget) return
        platterTarget = target
        platterAnim?.cancel()
        if (reduced) {
            platterScale = target
            set.scalePlatter(target)
            return
        }
        platterAnim = ValueAnimator.ofFloat(platterScale, target).apply {
            duration = TurntableZoom.MS.toLong()
            interpolator = PathInterpolator(0.2f, 0.8f, 0.25f, 1f)
            addUpdateListener {
                platterScale = it.animatedValue as Float
                if (!released) set.scalePlatter(platterScale)
            }
            start()
        }
    }

    private fun make(game: TurntableGame): Shown {
        val px = game.format.fit(FIT_W, FIT_H)
        // The medium built larger, so its prints stay sharp when it comes out large for an inspection.
        val o = KitObject3d.make(screen, game.id, game.title, game.format, px, tones.tones(game.id, game.title, game.consoleId, game.coverName), mz = MEDIUM_MZ)
        tm.setParent(tm.getInstance(o.root), tm.getInstance(scaled))
        o.placeAt(CX - o.w / 2, LINE + 1f, 0f)
        val s = Shown(game, o)
        o.onNeedFull = { load(s, s.game, TurntablePrints.keys(s.game, grey = o.wantsGrey)) }
        o.onNeedGrey = { load(s, s.game, TurntablePrints.greyKeys(s.game, full = o.full)) }
        load(s, game, TurntablePrints.keys(game, full = false))
        // The other sides once the cursor rests on the game (a turn before then asks for them itself): a held D-pad
        // doesn't fetch every passing game's back and screenshot.
        scope.launch(s.job) {
            delay(REST_MS)
            o.ensureFull()
        }
        return s
    }

    private fun drop(s: Shown) {
        s.job.cancel()
        s.obj.destroy()
    }

    /** Puts [keys] of [game] on the object: those the pool has at once, the rest once drawn (dropped if the game leaves). */
    private fun load(s: Shown, game: TurntableGame, keys: List<PrintKey>) {
        val o = s.obj
        ObjectPrints.load(core, o, keys.filterNot { it in s.drawing }) { missing, show ->
            s.drawing += missing
            scope.launch(s.job) {
                try {
                    draw(s, game, missing, show)
                } finally {
                    s.drawing -= missing.toSet()
                }
            }
        }
    }

    /** Draws [missing] off the main thread and shows them on the object (if it is still there). */
    private suspend fun draw(s: Shown, game: TurntableGame, missing: List<PrintKey>, show: (Map<PrintKey, Bitmap>) -> List<PrintKey>) {
        val o = s.obj
        val art = s.art.await()
        val shot = if (missing.any { it.kind == PrintKind.BACK }) s.shot.await() else null
        val drawn = withContext(Dispatchers.Default) {
            // The prints in the cover's own colours (the object's materials get them the next time it is made).
            val c = if (art != null) tones.learn(game.consoleId, game.coverName) { CoverColors.of(art) } else null
            val t = if (c != null) Tones.of(game.id, game.title, c.vivid, c.average) else o.tones
            ObjectPrints.draw(missing, art, game.title, game.format, t, o.w, o.h, o.d, o.px, o.mz, game.facts, shot)
        }
        if (o.destroyed) drawn.values.forEach { it.recycle() }
        else show(drawn).forEach { Log.w(TAG, "${game.id}: no print for ${it.kind} (tier ${it.tier})") }
    }

    override fun release() {
        if (released) return
        released = true
        platterAnim?.cancel()
        scope.cancel()
        shown?.obj?.destroy()
        shown = null
        tm.destroy(scaled)
        EntityManager.get().destroy(scaled)
        set.destroy()
        screen.destroy()
        Store3dCore.release()
    }

    /** Makes the 3D turntable; [create] throws when Filament can't start (the host shows the box art then). */
    class Factory(private val covers: CoverSource) : TurntableRenderer.Factory {
        override fun create(context: Context): TurntableRenderer {
            val tones = CoverTones.of(context)
            val core = Store3dCore.acquire()
            return try {
                Turntable3d(context, core, covers, tones)
            } catch (e: Throwable) {
                Store3dCore.release()
                throw e
            }
        }
    }

    companion object {
        private const val TAG = "Turntable3d"

        /** dir-d.css `.d-tt`: perspective 700 at 50% 24%. */
        const val PERSPECTIVE = 700f
        const val ORIGIN_Y = 0.24f

        /** dir-d.css `.d-tt-set`: the object stands at (106, 197); `.d-tt-plat`: the platter, 180 dp across. */
        const val CX = 106f
        const val LINE = 197f
        const val PLATTER_R = 90f
        const val PLATTER_T = 5f

        /** dir-d.js `dims(g, 'tt')`: the object fits 148 x 160 dp. */
        const val FIT_W = 148f
        const val FIT_H = 160f

        /** How much larger the medium is built: about the largest an inspection shows it ([com.santiifm.milou.store.stage3d.CaseRig.inspectScale]). */
        const val MEDIUM_MZ = 2f

        /** dir-d.js syncTT's swing in: from rotateY(-55deg). */
        const val SWING = 55f

        /** How long the cursor rests on a game before the sides it doesn't show yet are drawn. */
        const val REST_MS = 400L

        /** The box art and the screenshot as large as the big tier's prints use them. */
        val ART_PX = PrintLayout.artPx(TurntablePrints.TIER)

        /** libretro's in-game screenshot of the box art at [coverUrl] (the same name; none when it has no such file). */
        fun shotUrl(coverUrl: String): String? =
            if ("/Named_Boxarts/" in coverUrl) coverUrl.replace("/Named_Boxarts/", "/Named_Snaps/") else null
    }
}
