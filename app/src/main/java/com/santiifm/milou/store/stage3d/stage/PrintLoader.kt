package com.santiifm.milou.store.stage3d.stage

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.santiifm.milou.store.meta.CoverColors
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.CoverTones
import com.santiifm.milou.store.stage3d.KitObject3d
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.PrintKey
import com.santiifm.milou.store.stage3d.PrintLayout
import com.santiifm.milou.store.stage3d.PrintShop
import com.santiifm.milou.store.stage3d.Store3dCore
import com.santiifm.milou.store.stage3d.Tones
import com.santiifm.milou.store.stage3d.kit.BackFacts
import com.santiifm.milou.store.ui.theme.CoverSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** In-game screenshots of a game, for its page's backdrop (the media index's; none when it has none). */
fun interface ShotSource {
    suspend fun shots(item: StoreItem): List<String>
}

/** A game's poster, or its advertising flyer of the time, for the store's walls (the media index's; null: none). */
fun interface PosterSource {
    suspend fun poster(item: StoreItem): String?
}

/**
 * The 3D stage's prints (main thread): box art through the app's cover repository and image loader, the cover's
 * colours (the process's [CoverTones], which the bottom screen's turntable shares and the next session reads, so
 * later objects of a game are built in them), and the kit's prints drawn off the main thread and put on the objects
 * ([ObjectPrints.load]).
 */
class PrintLoader(
    private val context: Context,
    private val core: Store3dCore,
    private val covers: CoverSource,
    private val tones: CoverTones,
    private val scope: CoroutineScope,
    private val facts: (StoreItem) -> GameMeta,
    private val openingCovers: OpeningCovers?,
) {
    // A few arts in flight or just loaded: the drawn prints are pooled, the art itself is the image loader's to cache.
    private val arts = object : LinkedHashMap<String, Deferred<Bitmap?>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Deferred<Bitmap?>>) = size > ARTS
    }
    fun tonesOf(item: StoreItem): Tones = tones.tones(item.id, item.parts.full, item.consoleId, item.coverName)

    /** The box art of [item], at most [maxPx] long (null: none to be had). */
    fun art(item: StoreItem, maxPx: Int = PrintLayout.artPx(0)): Deferred<Bitmap?> = arts.getOrPut("${item.id}@$maxPx") {
        // Off the main thread from the start: the scope's dispatcher runs a coroutine at once, and matching the cover's
        // name and scaling a memory-cached art down to [maxPx] then took 5-25 ms of the frame a shelf was built in.
        scope.async(Dispatchers.Default) {
            try {
                val url = covers.url(item.consoleId, item.coverName) ?: return@async null
                PrintShop.loadArt(context, url, maxPx)?.also { bmp ->
                    if (tones.colorsOf(item.consoleId, item.coverName) == null) {
                        withContext(Dispatchers.Default) { tones.learn(item.consoleId, item.coverName) { CoverColors.of(bmp) } }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    /** Any picture (a screenshot) through the image loader, at most [maxPx] long; null when it can't be had. */
    suspend fun image(url: String, maxPx: Int): Bitmap? = try {
        PrintShop.loadArt(context, url, maxPx)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun load(obj: KitObject3d, item: StoreItem, keys: List<PrintKey>) {
        val noteFacts = if (keys.any { it.kind == PrintKind.LID }) {
            val meta = facts(item)
            BackFacts(item.parts.full, genre = meta.genre, year = meta.year?.toIntOrNull())
        } else null
        val prints = if (noteFacts == null) keys else keys.map { ObjectPrints.withNoteFacts(it, noteFacts) }
        ObjectPrints.load(core, obj, prints) { missing, show ->
            scope.launch {
                // As large as the prints' tier needs: a big-tier print is the turntable's too, whichever screen draws it.
                val needsArt = missing.any { it.kind != PrintKind.SPINE && it.kind != PrintKind.CART_FACE && it.kind != PrintKind.HINGE }
                val art = if (needsArt) art(item, PrintLayout.artPx(missing.maxOfOrNull { it.tier } ?: 0)).await() else null
                val drawn = withContext(Dispatchers.Default) {
                    ObjectPrints.draw(missing, art, item.parts.full, obj.format, tonesOf(item), obj.w, obj.h, obj.d, obj.px,
                        obj.mz, noteFacts = noteFacts)
                }
                if (obj.destroyed) drawn.values.forEach { it.recycle() }
                else show(drawn).forEach { Log.w(TAG, "${item.id}: no print for ${it.kind} (tier ${it.tier})") }
            }
        }
    }

    /**
     * Makes [obj] (a game on [tier]'s prints) load its front now, and its full set or grey copies when it first
     * needs them.
     */
    fun attach(obj: KitObject3d, item: StoreItem, tier: Int) {
        obj.onNeedFull = { load(obj, item, ObjectPrints.keys(item.id, obj.format, tier, full = true, grey = obj.wantsGrey)) }
        obj.onNeedGrey = { load(obj, item, ObjectPrints.greyKeys(item.id, obj.format, tier, full = obj.full)) }
        val keys = ObjectPrints.keys(item.id, obj.format, tier, full = obj.full, grey = obj.wantsGrey)
        val prepared = if (tier == 0) openingCovers?.front(item, obj.px, obj.format) else null
        if (prepared == null) {
            load(obj, item, keys)
            return
        }
        val key = OpeningCovers.frontKey(item, obj.format)
        ObjectPrints.load(core, obj, listOf(key), recycle = false) { _, show ->
            scope.launch {
                val front = prepared.await()
                if (!obj.destroyed) {
                    if (front == null) load(obj, item, listOf(key)) else show(mapOf(key to front))
                }
            }
        }
        load(obj, item, keys - key)
    }

    fun prefetch(item: StoreItem, px: Float) {
        if (openingCovers?.front(item, px) == null && OpeningCovers.frontKey(item, ObjectFormat.of(item.consoleId)) !in core.prints) art(item)
    }

    private companion object {
        const val TAG = "Store3d"
        const val ARTS = 24
    }
}
