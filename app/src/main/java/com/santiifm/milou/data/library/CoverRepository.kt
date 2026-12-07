package com.santiifm.milou.data.library

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import com.santiifm.milou.core.covers.CoverPick
import com.santiifm.milou.core.covers.CoverUrlCache
import com.santiifm.milou.core.covers.LibretroThumbnails
import com.santiifm.milou.core.covers.ThumbnailIndex
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.meta.GameMetaDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Box art from libretro-thumbnails (no account or key needed), and the media index's LaunchBox box front where
 * libretro has none for a game, or only one from another part of the world.
 *
 * For each system it keeps the list of thumbnail names (two GitHub API calls, cached on disk for two weeks), so a
 * game whose exact No-Intro name has no box still gets the closest one (same title, best matching region) and the
 * grid doesn't ask for images that don't exist. Without the list (offline, rate limited) it tries the exact name.
 * The images themselves are cached by Coil, LaunchBox's with libretro's. Every cover in the app and the store (the
 * browse grid, the store's 2D parts, the shelf, page and turntable prints) comes from [coverUrl].
 */
@Singleton
class CoverRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val locator: LibraryLocator,
    private val meta: GameMetaDao,
) {
    private val indexes = ConcurrentHashMap<String, ThumbnailIndex>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val urls = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    // Milou r: the URLs worked out in earlier runs (CoverUrlCache), so a cold start needn't read every console's list.
    private val saved = CoverUrlCache(File(context.filesDir, CoverUrlCache.FILE), MAX_AGE_MS)
    private val dir get() = File(context.filesDir, "thumbnail-index").apply { mkdirs() }

    /**
     * The cover URL for a catalog file or store game ([baseName]: its name without extension), or null when there is
     * none: libretro's box when its region suits the game, else the media index's box front, else libretro's anyway.
     */
    suspend fun coverUrl(consoleId: String, baseName: String): String? {
        val key = "$consoleId/$baseName"
        urls[key]?.let { return it.ifEmpty { null } }
        if (!saved.loaded) withContext(Dispatchers.IO) { saved.load() }
        saved[key]?.let { urls[key] = it; return it }
        if (!LibretroThumbnails.wantsCover(baseName)) return null
        val libretro = libretro(consoleId, baseName)
        if (libretro?.url != null && libretro.fits) {
            urls[key] = libretro.url
            // A name only guessed (no list to check it against) is asked again next run.
            if (libretro.indexed) withContext(Dispatchers.IO) { saved.put(key, libretro.url) }
            return libretro.url
        }
        // Asked again until the console's media index is imported: the store imports it as its shelves show up.
        val imported = meta.importOf(consoleId) != null
        val box = if (imported) boxOf(consoleId, baseName) else null
        val url = CoverPick.pick(libretro?.url, libretro?.fits == true, box)
        // Remember misses only when the lists were there to say so.
        if (imported && (libretro == null || libretro.indexed)) {
            if (url != null) {
                urls[key] = url
                withContext(Dispatchers.IO) { saved.put(key, url) }
            } else if (libretro != null) urls[key] = ""
        }
        return url
    }

    /** Milou r: [coverUrl] when this run has worked it out already (null when it hasn't, or there is none): at once. */
    fun knownUrl(consoleId: String, baseName: String): String? = urls["$consoleId/$baseName"]?.ifEmpty { null }

    /** libretro's box art URL for [baseName] alone, whatever its region (its snap and title screen share its name). */
    suspend fun libretroUrl(consoleId: String, baseName: String): String? =
        if (LibretroThumbnails.wantsCover(baseName)) libretro(consoleId, baseName)?.url else null

    private class Libretro(val url: String?, val fits: Boolean, val indexed: Boolean)

    private suspend fun libretro(consoleId: String, baseName: String): Libretro? {
        val system = locator.platformFor(consoleId)?.libretroSystem ?: return null
        val index = index(system)
        val name = if (index != null) LibretroThumbnails.bestMatch(baseName, index) else LibretroThumbnails.thumbnailName(baseName)
        val fits = index == null || name == null || LibretroThumbnails.regionFits(baseName, name)
        return Libretro(name?.let { LibretroThumbnails.githubUrl(system, it) }, fits, index != null)
    }

    /** The media index's box front of the game [baseName] is a version of (store games are keyed by title). */
    private suspend fun boxOf(consoleId: String, baseName: String): String? {
        val titleKey = VersionGrouper.titleKey(RomName.parse("$baseName.x").title)
        return meta.meta(consoleId, titleKey)?.toMeta()?.box
    }

    private suspend fun index(system: String): ThumbnailIndex? {
        indexes[system]?.let { return it }
        val lock = locks.getOrPut(system) { Mutex() }
        return lock.withLock {
            indexes[system]?.let { return@withLock it }
            withContext(Dispatchers.IO) { loadIndex(system) }?.also { indexes[system] = it }
        }
    }

    private fun loadIndex(system: String): ThumbnailIndex? {
        val file = File(dir, LibretroThumbnails.repoName(system) + ".txt")
        val cached = file.takeIf { it.exists() }?.readLines()?.filter { it.isNotEmpty() }
        if (cached != null && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS) return ThumbnailIndex(cached)

        val lastFail = failedAt[system] ?: 0L
        if (System.currentTimeMillis() - lastFail > RETRY_AFTER_MS) {
            try {
                val names = fetchNames(system)
                file.writeText(names.joinToString("\n"))
                Log.i(TAG, "Thumbnail list for $system: ${names.size} box arts")
                return ThumbnailIndex(names)
            } catch (e: Exception) {
                failedAt[system] = System.currentTimeMillis()
                Log.w(TAG, "Could not load the thumbnail list for $system: ${e.message}")
            }
        }
        return cached?.let { ThumbnailIndex(it) }
    }

    private fun fetchNames(system: String): List<String> {
        val root = JsonParser.parseString(get(LibretroThumbnails.treeApiUrl(system))).asJsonObject
        val boxarts = root.getAsJsonArray("tree").map { it.asJsonObject }
            .firstOrNull { it.get("path")?.asString == "Named_Boxarts" }
            ?: throw IllegalStateException("No Named_Boxarts folder")
        val sha = boxarts.get("sha").asString
        val tree = JsonParser.parseString(get(LibretroThumbnails.treeApiUrl(system, sha))).asJsonObject
        return tree.getAsJsonArray("tree").mapNotNull { e ->
            e.asJsonObject.get("path")?.asString?.takeIf { it.endsWith(".png", ignoreCase = true) }?.dropLast(4)
        }
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Retro-Store")
            val code = conn.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code for $url")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val TAG = "CoverRepository"
        private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
        private const val RETRY_AFTER_MS = 10L * 60 * 1000
    }
}
