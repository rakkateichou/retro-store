package com.santiifm.milou.data.library

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import android.content.Context
import android.os.Environment
import android.util.Log
import com.google.gson.JsonParser
import com.santiifm.milou.core.covers.ArtworkIndex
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
import java.util.zip.GZIPInputStream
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
    private val steam: SteamArtwork,
) {
    private val indexes = ConcurrentHashMap<String, ThumbnailIndex>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val urls = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    private val custom = ConcurrentHashMap<String, ArtworkIndex>()
    private val cocoon = ConcurrentHashMap<String, ArtworkIndex>()
    private val bundled = ConcurrentHashMap<String, ArtworkIndex>()

    // Milou r: the URLs worked out in earlier runs (CoverUrlCache), so a cold start needn't read every console's list.
    private val saved = CoverUrlCache(File(context.filesDir, CoverUrlCache.FILE), MAX_AGE_MS)
    private val dir get() = File(context.filesDir, "thumbnail-index").apply { mkdirs() }

    /**
     * The cover URL for a catalog file or store game ([baseName]: its name without extension), or null when there is
     * none. Custom local fronts take precedence over prior lookups and remote artwork.
     */
    suspend fun coverUrl(consoleId: String, baseName: String): String? {
        if (consoleId in AbandonwareCatalog.editions) {
            // The edition page may replace its listing thumbnail with verified full-size artwork.
            return meta.meta(consoleId, baseName)?.toMeta()?.box
        }
        if (consoleId == "steam") return baseName.toIntOrNull()?.takeIf { it > 0 }?.let { steam.url(it) }
        val key = "$consoleId/$baseName"
        urls[key]?.let { return it }
        if (!LibretroThumbnails.wantsCover(baseName)) return null
        val platform = locator.platformFor(consoleId)?.id
        return withContext(Dispatchers.IO) {
            val local = platform?.let { id ->
                custom.computeIfAbsent(id) { ArtworkIndex.local(customRoot(context)?.resolve(id)) }.find(baseName)
            }
            if (local != null) return@withContext local.also { urls[key] = it }
            saved[key]?.let { urls[key] = it; return@withContext it }

            val titleKey = VersionGrouper.titleKey(RomName.parse("$baseName.x").title)
            val titleId = if (platform == "psvita") meta.coverTitleId(consoleId, titleKey) else null
            // The Vita feed carries Sony's release ID, even when its storefront title differs from the box.
            if (platform == "psvita") {
                bundledUrl(platform, baseName, titleId)?.let { return@withContext remember(key, it) }
            }

            val libretro = libretro(consoleId, baseName)
            val confirmed = libretro?.takeIf { it.indexed }
            if (confirmed?.url != null && confirmed.fits) return@withContext remember(key, confirmed.url)
            val box = CoverPick.pick(confirmed?.url, false, meta.meta(consoleId, titleKey)?.toMeta()?.box)
            if (box != null) return@withContext remember(key, box)
            if (platform == "psp") {
                bundledUrl(platform, baseName, null)?.let { return@withContext remember(key, it) }
            }

            val icon = platform?.let { id -> cocoon.computeIfAbsent(id) {
                val folder = File(Environment.getExternalStorageDirectory(), "Cocoon/downloaded_media/$id/icon")
                ArtworkIndex.local(folder)
            }.find(baseName, titleId) }
            // Leave secondary artwork eligible for a box front when a media import finishes.
            val fallback = icon ?: if (platform == "switch") bundledUrl(platform, baseName, null) else null
            if (fallback != null && meta.importOf(consoleId) != null) urls[key] = fallback
            fallback ?: libretro?.url
        }
    }

    private fun remember(key: String, url: String): String {
        urls[key] = url
        saved.put(key, url)
        return url
    }

    private fun bundledUrl(platform: String, name: String, titleId: String?): String? {
        val index = bundled.computeIfAbsent(platform) {
            val entries = HashMap<String, String>()
            GZIPInputStream(context.assets.open("cover-index/$it.idx")).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val split = line.indexOf('\t')
                    entries[line.substring(0, split)] = line.substring(split + 1)
                }
            }
            ArtworkIndex(entries)
        }
        val art = index.find(name, titleId) ?: return null
        if (platform == "switch") return "https://img-eshop.cdn.nintendo.net/i/$art"
        val folder = if (platform == "psvita") "PSVita" else "PSP"
        return "https://raw.githubusercontent.com/Andiweli/HexFlow-Covers/main/Covers/$folder/$art.png"
    }

    /** Milou r: [coverUrl] when this run has worked it out already (null when it hasn't, or there is none): at once. */
    fun knownUrl(consoleId: String, baseName: String): String? = if (consoleId == "steam") baseName.toIntOrNull()?.let(steam::known)
        else urls["$consoleId/$baseName"]?.ifEmpty { null }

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
        @Suppress("DEPRECATION") // Android/media is user-accessible on the Thor.
        internal fun customRoot(context: Context): File? = context.externalMediaDirs.firstOrNull()?.resolve("covers")

        private const val TAG = "CoverRepository"
        private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
        private const val RETRY_AFTER_MS = 10L * 60 * 1000
    }
}
