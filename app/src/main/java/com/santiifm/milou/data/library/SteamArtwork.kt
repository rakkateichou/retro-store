package com.santiifm.milou.data.library

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.santiifm.milou.core.covers.CoverUrlCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Valve publishes the current artwork paths, including their content hashes, in GetItems. */
@Singleton
class SteamArtwork @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val cache by lazy {
        CoverUrlCache(File(context.externalCacheDir ?: context.cacheDir, "steam-covers-2.tsv"), 14L * 24 * 60 * 60 * 1000)
    }
    private val urls = ConcurrentHashMap<Int, String>()
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()
    private val unavailable = mutableMapOf<Int, Long>()
    private var retryAfter = 0L
    @Volatile private var titles: Map<Int, String> = emptyMap()

    fun known(id: Int): String? = urls[id]

    fun prefetch(games: Map<Int, String>) {
        titles = games
        if (games.isNotEmpty()) scope.launch { resolve(games.keys.toList()) }
    }

    suspend fun url(id: Int): String = known(id) ?: withContext(Dispatchers.IO) {
        resolve(listOf(id))
        known(id) ?: legacy(id)
    }

    private suspend fun resolve(ids: List<Int>) {
        for (batch in ids.chunked(50)) {
            lock.withLock {
                val missing = batch.filter { id ->
                    if (urls.containsKey(id) || System.currentTimeMillis() < (unavailable[id] ?: 0L)) return@filter false
                    val cached = cache[id.toString()]
                    if (cached != null) urls[id] = cached
                    cached == null
                }
                if (missing.isEmpty() || System.currentTimeMillis() < retryAfter) return@withLock
                try {
                    val found = fetch(missing)
                    for (id in missing) {
                        val image = found[id] ?: olderCover(id, found)
                        if (image == null) {
                            if (id in titles) unavailable[id] = System.currentTimeMillis() + 60 * 60_000
                            continue
                        }
                        urls[id] = image
                        cache.put(id.toString(), image)
                    }
                } catch (e: IOException) {
                    retryAfter = System.currentTimeMillis() + 60_000
                    Log.i("SteamArtwork", "Could not refresh Steam artwork: ${e.message}")
                }
            }
        }
    }

    private fun olderCover(id: Int, batch: Map<Int, String>): String? {
        val folder = legacy(id).substringBeforeLast('/')
        for (name in listOf("library_600x900_2x.jpg", "library_600x900.jpg", "header.jpg", "capsule_616x353.jpg")) {
            val url = "$folder/$name"
            client.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                if (response.isSuccessful && response.header("Content-Type").orEmpty().startsWith("image/")) return url
                if (response.code == 429 || response.code >= 500) throw IOException("Steam CDN returned HTTP ${response.code}")
            }
        }
        val parent = parentOf(id, titles) ?: return null
        return batch[parent] ?: known(parent) ?: cache[parent.toString()] ?: fetch(listOf(parent))[parent]
    }

    private fun fetch(ids: List<Int>): Map<Int, String> {
        val input = mapOf("ids" to ids.map { mapOf("appid" to it) },
            "context" to mapOf("language" to "english", "country_code" to "US"),
            "data_request" to mapOf("include_assets" to true))
        val url = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/".toHttpUrl().newBuilder()
            .addQueryParameter("input_json", Gson().toJson(input)).build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Steam returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty Steam response")
            return try {
                val items = JsonParser.parseReader(body.charStream()).asJsonObject.getAsJsonObject("response")
                    ?.getAsJsonArray("store_items") ?: throw IOException("Missing Steam items")
                items.mapNotNull { element ->
                    val item = element.asJsonObject
                    val id = item.get("id")?.asInt ?: return@mapNotNull null
                    val assets = item.getAsJsonObject("assets") ?: return@mapNotNull null
                    coverUrl(assets)?.let { id to it }
                }.toMap()
            } catch (e: RuntimeException) {
                throw IOException("Invalid Steam artwork response", e)
            }
        }
    }

    companion object {
        private const val CDN = "https://shared.fastly.steamstatic.com/store_item_assets/"

        private val TEST_EDITION = Regex("""\b(beta|demo|playtest|public test|test server)$""", RegexOption.IGNORE_CASE)

        /** A test build can have no artwork of its own. Only reuse a named base game in this same Steam library. */
        internal fun parentOf(id: Int, games: Map<Int, String>): Int? {
            val title = games[id]?.trim() ?: return null
            if (!TEST_EDITION.containsMatchIn(title)) return null
            return games.entries.filter { (other, base) ->
                if (id == other || base.isBlank() || !title.startsWith(base, ignoreCase = true)) return@filter false
                val suffix = title.drop(base.length)
                suffix.startsWith(": ") || suffix.startsWith(" - ") || TEST_EDITION.matches(suffix.trim())
            }.maxByOrNull { it.value.length }?.key
        }

        internal fun legacy(id: Int) = "${CDN}steam/apps/$id/library_600x900_2x.jpg"

        internal fun coverUrl(assets: JsonObject): String? {
            val template = assets.get("asset_url_format")?.asString ?: return null
            val marker = "${'$'}{FILENAME}"
            if (!template.startsWith("steam/") || marker !in template) return null
            val file = listOf("library_capsule_2x", "library_capsule", "hero_capsule", "header", "main_capsule", "small_capsule")
                .firstNotNullOfOrNull { key -> assets.get(key)?.asString?.takeIf(String::isNotBlank) } ?: return null
            return CDN + template.replace(marker, file)
        }
    }
}
