package com.santiifm.milou.store.stage3d.stage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import com.santiifm.milou.data.library.CoverRepository
import com.santiifm.milou.store.catalog.GameCatalog
import com.santiifm.milou.store.meta.CoverColors
import com.santiifm.milou.store.model.Game
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import com.santiifm.milou.store.meta.MediaStoreMeta
import com.santiifm.milou.store.model.ObjectFormat
import com.santiifm.milou.store.model.StoreItem
import com.santiifm.milou.store.stage.SceneLayout
import com.santiifm.milou.store.stage.ShelfTracks
import com.santiifm.milou.store.stage.SizeMode
import com.santiifm.milou.store.stage3d.CoverTones
import com.santiifm.milou.store.stage3d.KitFormat
import com.santiifm.milou.store.stage3d.ObjectKind
import com.santiifm.milou.store.stage3d.ObjectPrints
import com.santiifm.milou.store.stage3d.PrintKey
import com.santiifm.milou.store.stage3d.PrintKind
import com.santiifm.milou.store.stage3d.PrintLayout
import com.santiifm.milou.store.stage3d.PrintShop
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.random.Random

/** The front prints on the first screenful. The catalog still decides which games are actually displayed. */
class OpeningCovers internal constructor(
    private val context: Context,
    private val coverUrl: suspend (String, String) -> String?,
    private val discover: suspend (Long) -> List<Game>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val metadata: suspend (Collection<GameKey>) -> Map<GameKey, GameMeta> = { emptyMap() },
) {
    @Inject constructor(@ApplicationContext context: Context, covers: CoverRepository, catalog: GameCatalog, media: MediaStoreMeta) :
        this(context, covers::coverUrl, { catalog.discover(it) }, metadata = media::meta)

    private val prefs = context.getSharedPreferences("opening-covers", Context.MODE_PRIVATE)
    val seed = prefs.getLong("seed", Random.nextLong())
    internal val nextSeed = Random.nextLong()
    private val previous = prefs.getStringSet("fronts", emptySet()).orEmpty().take(MAX_FRONTS)
    private val ready = ConcurrentHashMap<String, Deferred<Bitmap?>>()
    private val tones = CoverTones.of(context)
    private val disk get() = SingletonImageLoader.get(context).diskCache
    // Read on IO at first disk access. Replacing a custom cover invalidates prints prepared on an earlier visit.
    private val customStamp by lazy {
        CoverRepository.customRoot(context)?.takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }
            ?.sortedBy { it.path }?.fold(0L) { stamp, file ->
                31 * stamp + file.path.hashCode() + file.length() + file.lastModified()
            } ?: 0L
    }

    private fun diskKey(key: String) = if (customStamp == 0L) key else "$key|$customStamp"

    fun start(scope: CoroutineScope) {
        prefs.edit().putLong("seed", nextSeed).apply()
        // Decode in parallel with Room's catalog queries and Filament startup. No disk access on the render thread.
        for (key in previous) ready[key] = scope.async(io) { read(key) }
    }

    fun front(item: StoreItem, px: Float, format: KitFormat = ObjectFormat.of(item.consoleId)): Deferred<Bitmap?>? = ready[key(item, px, format)]

    /** Start the Featured row even on the first launch after an upgrade, as soon as its games are known. */
    fun featured(scope: CoroutineScope, games: List<Game>) {
        for (item in visible(games)) {
            val px = SceneLayout.pxFor(item.consoleId, SizeMode.MIX)
            val key = key(item, px)
            if (ready.size < MAX_FRONTS) {
                ready.computeIfAbsent(key) { scope.async(io) { read(key) ?: draw(item, px) } }
            }
        }
    }

    suspend fun prepareNext(featured: List<Game>) = withContext(io) {
        val items = (visible(featured) + visible(discover(nextSeed))).distinctBy { it.id }
        val facts = metadata(items.map { it.game.key })
        val formats = items.associateWith { ObjectFormat.of(it, facts[it.game.key] ?: GameMeta.NONE) }
        val keys = formats.mapValues { (item, f) -> key(item, SceneLayout.pxFor(f, SizeMode.MIX), f) }
        if (prefs.getLong("seed", 0) == nextSeed) prefs.edit().putStringSet("fronts", keys.values.toSet()).apply()
        val slots = Semaphore(3)
        for ((item, key) in keys) launch {
            slots.withPermit {
                if (!onDisk(key)) {
                    val shared = ready[key]?.await()
                    val f = formats.getValue(item)
                    val bmp = shared ?: draw(item, SceneLayout.pxFor(f, SizeMode.MIX), f) ?: return@withPermit
                    try {
                        write(key, bmp)
                    } finally {
                        if (shared == null) bmp.recycle()
                    }
                }
            }
        }
    }

    private fun onDisk(key: String): Boolean = snapshot(key)?.use { true } ?: false
    private fun read(key: String): Bitmap? = try {
        snapshot(key)?.use { BitmapFactory.decodeFile(it.data.toString()) }
    } catch (e: IOException) {
        null
    }

    private fun snapshot(key: String): DiskCache.Snapshot? {
        val entry = disk?.openSnapshot(diskKey(key)) ?: return null
        if (System.currentTimeMillis() - entry.data.toFile().lastModified() < MAX_AGE_MS) return entry
        entry.close()
        return null
    }

    private fun write(key: String, bmp: Bitmap) {
        val editor = disk?.openEditor(diskKey(key)) ?: return
        try {
            editor.data.toFile().outputStream().buffered().use {
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Could not encode cover")
            }
            editor.commit()
        } catch (e: IOException) {
            editor.abort()
            Log.w("OpeningCovers", "Could not cache an opening cover", e)
        }
    }

    private suspend fun draw(item: StoreItem, px: Float, format: KitFormat = ObjectFormat.of(item.consoleId)): Bitmap? {
        try {
            val url = coverUrl(item.consoleId, item.coverName) ?: return null
            val art = PrintShop.loadArt(context, url, PrintLayout.artPx(0)) ?: return null
            tones.learn(item.consoleId, item.coverName) { CoverColors.of(art) }
            val front = frontKey(item, format)
            return ObjectPrints.draw(listOf(front), art, item.parts.full, format,
                tones.tones(item.id, item.parts.full, item.consoleId, item.coverName),
                format.w * px, format.h * px, maxOf(2.5f, format.d * px), px)[front]
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("OpeningCovers", "Could not prepare an opening cover", e)
            return null
        }
    }

    companion object {
        private const val MAX_FRONTS = 32
        private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000

        internal fun frontKey(item: StoreItem, format: KitFormat) =
            PrintKey(item.id, if (format.kind == ObjectKind.CART) PrintKind.LABEL else PrintKind.COVER, 0, if (format.kind == ObjectKind.BOX) format.key else "")

        internal fun key(item: StoreItem, px: Float, format: KitFormat = ObjectFormat.of(item.consoleId)): String {
            val version = when {
                format.kind == ObjectKind.BOX -> 3
                item.consoleId == "steam" || item.consoleId == "gamegear" || item.consoleId.startsWith("abandonware_") -> 2
                else -> 1
            }
            return "shelf-front-v$version|$px|${item.id}|${item.coverName}|${item.parts.full}"
        }

        internal fun visible(games: List<Game>): List<StoreItem.OfGame> {
            val items = games.take(MAX_FRONTS / 2).map(StoreItem::OfGame)
            val slots = ShelfTracks.slots(items, SizeMode.MIX)
            return items.filterIndexed { i, _ -> SceneLayout.PX + slots[i].x < SceneLayout.W }
        }
    }
}
