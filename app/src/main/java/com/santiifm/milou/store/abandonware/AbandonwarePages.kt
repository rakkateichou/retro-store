package com.santiifm.milou.store.abandonware

import android.content.Context
import android.util.Log
import android.util.AtomicFile
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.santiifm.milou.data.local.entity.splitBars
import com.santiifm.milou.data.local.entity.joinBars
import com.santiifm.milou.store.meta.GameMetaDao
import com.santiifm.milou.store.model.GameKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@androidx.annotation.Keep
data class ClassicDownload(val title: String, val url: String, val size: Long)
@androidx.annotation.Keep
data class ClassicPage(val description: String?, val genres: List<String>, val developer: String?, val publisher: String?,
    val year: Int?, val shots: List<String>, val video: String?, val downloads: List<ClassicDownload>)

@Singleton
class AbandonwarePages @Inject constructor(@param:ApplicationContext private val context: Context, private val dao: GameMetaDao) {
    private val client = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
    private val locks = Array(12) { Mutex() }
    private val gson = Gson()
    private val checked = java.util.concurrent.ConcurrentHashMap<GameKey, Long>()

    /** The current game's page, consulted on demand. Downloads are requested only after an explicit file choice. */
    suspend fun page(key: GameKey): ClassicPage? = withContext(Dispatchers.IO) {
        val platform = AbandonwareCatalog.editions[key.consoleId] ?: return@withContext null
        if (!SLUG.matches(key.titleKey)) return@withContext null
        locks[Math.floorMod(key.hashCode(), locks.size)].withLock {
            val dir = File(context.cacheDir, "abandonware-pages/${key.consoleId}")
            val file = File(dir, key.titleKey + ".json")
            val saved = if (file.isFile) try { gson.fromJson(file.readText(), ClassicPage::class.java) } catch (_: Exception) { null } else null
            val now = System.currentTimeMillis()
            val fresh = saved != null && now - file.lastModified() in 0 until TTL
            if (fresh && checked.containsKey(key)) return@withLock saved
            var result = saved
            if (!fresh && now >= (checked[key] ?: 0L)) {
                try {
                    val url = AbandonwareCatalog.page(key.titleKey)
                    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("My Abandonware returned ${response.code}")
                        val body = response.body ?: throw IOException("Empty game page")
                        val parsed = parse(Jsoup.parse(body.byteStream(), null, url), platform)
                        result = parsed
                        dir.mkdirs()
                        val output = AtomicFile(file)
                        val stream = output.startWrite()
                        try {
                            stream.write(gson.toJson(parsed).toByteArray(Charsets.UTF_8))
                            output.finishWrite(stream)
                        } catch (e: IOException) { output.failWrite(stream); throw e }
                    }
                } catch (e: IOException) {
                    checked[key] = now + 120_000
                    Log.i("Abandonware", "Could not refresh ${key.titleKey}: ${e.message}")
                }
            }
            result?.let { details ->
                val old = dao.meta(key.consoleId, key.titleKey)?.meta ?: return@let
                val next = old.copy(overview = old.overview ?: details.description,
                    developer = old.developer ?: details.developer, publisher = old.publisher ?: details.publisher,
                    genres = joinBars((splitBars(old.genres) + details.genres).distinctBy { it.lowercase() }), year = old.year ?: details.year,
                    videoId = old.videoId ?: details.video,
                    box = if (old.box == null || old.box.startsWith(AbandonwareCatalog.HOST + "/media/screenshots/"))
                        details.shots.firstOrNull() ?: old.box else old.box,
                    shots = if (details.shots.isEmpty()) old.shots else joinBars(details.shots))
                if (next != old) dao.insertMeta(listOf(next))
                if (file.isFile && now - file.lastModified() in 0 until TTL) checked[key] = file.lastModified() + TTL
            }
            result
        }
    }

    suspend fun extension(file: ClassicDownload): String? = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(file.url).head().build()).execute().use { response ->
            if (!response.isSuccessful || response.header("Content-Type").orEmpty().contains("text/html")) return@use null
            val filename = response.header("Content-Disposition")?.let { FILENAME.find(it)?.groupValues?.get(1) }
            val extension = (filename ?: response.request.url.pathSegments.last()).substringAfterLast('.', "").trim().lowercase()
            extension.takeIf { it in setOf("zip", "7z", "rar", "iso", "exe", "msi", "img", "bin", "gz") }
        }
    }

    companion object {
        private val FILENAME = Regex("""filename="?([^";]+)""", RegexOption.IGNORE_CASE)
        private val SLUG = Regex("[a-z0-9-]+")
        private const val TTL = 14L * 24 * 60 * 60 * 1000

        internal fun parse(doc: Document, platform: String): ClassicPage {
            val data = doc.select("script[type=application/ld+json]").asSequence().mapNotNull {
                runCatching { JsonParser.parseString(it.data()).asJsonObject }.getOrNull()
            }.firstOrNull { it.get("@type")?.asString == "VideoGame" } ?: throw IOException("Missing game metadata")
            val files = doc.getElementById("downloads_" + platform.lowercase())?.select(".game-downloads__platform").orEmpty().mapNotNull { row ->
                val link = row.selectFirst("a.game-downloads__platform-download[href^=/download/]") ?: return@mapNotNull null
                val label = row.selectFirst(".game-downloads__platform-title")?.text().orEmpty().ifBlank { "Game file" }
                val language = row.selectFirst(".game-downloads__platform-text:has(img[alt])")?.text()
                ClassicDownload(listOfNotNull(label, language?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    AbandonwareCatalog.HOST + link.attr("href"), link.attr("data-file-size").toLongOrNull() ?: 0)
            }
            val script = doc.select("script").firstOrNull { "const platformGalleries =" in it.data() }
            val gallery = script?.let {
                runCatching {
                    val json = it.data().substringAfter("const platformGalleries =").trimStart()
                    val reader = JsonReader(StringReader(json))
                    JsonParser.parseReader(reader).asJsonObject.getAsJsonObject(platform)?.getAsJsonArray("items")
                }.getOrNull()
            }
            val urls = gallery?.mapNotNull { it.asJsonObject.get("src")?.asString }.orEmpty().ifEmpty {
                doc.select(".game-screenshots__gallery-thumbnail").filter { link ->
                    link.selectFirst("img")?.attr("alt")?.contains(" $platform Screenshot", ignoreCase = true) == true
                }.map { it.attr("href") }
            }.filter { it.startsWith("/media/") }.distinct().take(6).map { AbandonwareCatalog.HOST + it }
            fun values(name: String) = data.get(name)?.let { if (it.isJsonArray) it.asJsonArray.toList() else listOf(it) }.orEmpty()
            fun maker(name: String) = values(name).mapNotNull {
                if (it.isJsonObject) it.asJsonObject.get("name")?.asString else it.takeIf { v -> v.isJsonPrimitive }?.asString
            }.joinToString(", ").ifBlank { null }
            val video = doc.select(".game-intro__description iframe[src], .game-intro__description a[href]").asSequence()
                .mapNotNull { YOUTUBE.find(it.attr("src").ifBlank { it.attr("href") })?.groupValues?.get(1) }.firstOrNull()
            fun textValue(name: String) = data.get(name)?.takeIf { it.isJsonPrimitive }?.asString
            val primary = textValue("operatingSystem").equals(platform, ignoreCase = true)
            val themes = doc.select(".game-metadatas__line .game-metadatas__label").filter { it.text() == "Theme" }
                .flatMap { it.nextElementSibling()?.select("a").orEmpty() }.map { it.text() }
                .filterNot { it.equals("Licensed Title", true) }.take(3)
            val genres = values("genre").mapNotNull { it.takeIf { v -> v.isJsonPrimitive }?.asString } + themes
            val description = textValue("description")?.takeIf { it.isNotBlank() }
                ?: doc.selectFirst(".game-intro__description p")?.text()?.take(700)
            val edition = doc.select(".game-metadatas__accordion").firstOrNull {
                it.selectFirst(".game-metadatas__accordion-header .game-metadatas__label")?.text().equals(platform, true)
            }
            fun field(label: String): String? = edition?.select(".game-metadatas__line .game-metadatas__label")
                ?.firstOrNull { it.text().equals(label, true) }?.nextElementSibling()?.text()?.takeIf { it.isNotBlank() }
            return ClassicPage(description, genres.distinct(),
                field("Developer") ?: if (primary) maker("author") else null, field("Publisher") ?: if (primary) maker("publisher") else null,
                field("Year")?.take(4)?.toIntOrNull() ?: if (primary) textValue("datePublished")?.take(4)?.toIntOrNull() else null, urls, video, files)
        }
        private val YOUTUBE = Regex("""(?:youtube(?:-nocookie)?\.com/(?:embed/|watch\?v=)|youtu\.be/)([A-Za-z0-9_-]{11})""")
    }
}
