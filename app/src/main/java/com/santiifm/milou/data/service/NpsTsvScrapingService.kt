package com.santiifm.milou.data.service

import android.util.Log
import com.santiifm.milou.core.psn.NoPayStationTsvParser
import com.santiifm.milou.core.psn.NpsList
import com.santiifm.milou.core.psn.NpsSkip
import com.santiifm.milou.data.local.dao.PsnContentDao
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.PsnContentEntity
import com.santiifm.milou.data.local.entity.PsnDlcEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.local.entity.withRomInfo
import com.santiifm.milou.data.model.Console
import com.santiifm.milou.data.model.UrlEntry
import com.santiifm.milou.util.FileParsingUtils
import com.santiifm.milou.util.ScrapingConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: a console's catalog from a NoPayStation list (PS Vita, `PSV_GAMES.tsv`), the TSV counterpart of upstream's
 * directory-listing and torrent scrapers ([DatabaseScrapingService.scrapeManufacturer] sends `.tsv` links here).
 *
 * Each title of the list ([NoPayStationTsvParser]) becomes a catalog file, "<Name> (<Region>).pkg", downloaded over
 * HTTP from its PKG link, with the same name columns and tags as the other scrapers give theirs. What installing it
 * needs (title id, content id, zRIF licence, SHA-256) goes into `psn_content`, in the same transaction.
 *
 * Then the DLC: NoPayStation's DLC list beside the games' (`PSV_DLCS.tsv` for `PSV_GAMES.tsv`, [dlcListOf]), read the
 * same way ([NoPayStationTsvParser.parseDlc]), replaces the console's `psn_dlc` rows. A DLC list that can't be read
 * leaves the games as they are and the DLC rows as they were: it is logged, not a failed scrape.
 *
 * zRIFs are never logged and never put in a URL: the log line is counts, error messages name columns or the list's
 * link, and the titles' and rows' own toString() leave the licence out.
 */
@Singleton
class NpsTsvScrapingService internal constructor(
    private val dao: PsnContentDao,
    private val open: (url: String) -> HttpURLConnection,
    private val attempts: Int,
    private val retryDelayMs: Long,
) {
    @Inject constructor(dao: PsnContentDao) :
        this(dao, ::connect, ScrapingConstants.MAX_RETRIES, ScrapingConstants.RETRY_DELAY_MS)

    /** Reads the list at [urlEntry] into [console]'s catalog. Returns the files and tags inserted, as the others do. */
    suspend fun scrapeAndInsert(urlEntry: UrlEntry, console: Console): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val list = fetch(urlEntry.url)
        val contentTag = FileParsingUtils.normalizeTag(urlEntry.contentType.name)
        val files = list.titles.map { title ->
            DownloadableFileEntity(
                name = "",
                fileName = catalogFileName(title.fileName),
                consoleId = console.id,
                downloadUrl = title.pkgUrl,
                fileSize = title.fileSize,
                fileExtension = "pkg",
            ).withRomInfo(urlEntry.contentType.name)
        }
        val tags = files.map { (FileParsingUtils.extractNameAndTags(it.leafName).second + contentTag).distinct() }
        val content = list.titles.map {
            PsnContentEntity(
                fileId = 0, titleId = it.titleId, contentId = it.contentId, zrif = it.zrif, sha256 = it.sha256,
                requiredFw = it.requiredFw, appVersion = it.appVersion,
            )
        }
        dao.insertCatalog(files, tags, content)
        Log.i(TAG, "${console.name}: ${files.size} titles from the NoPayStation list${skippedSummary(list.skipped)}")
        dlcListOf(urlEntry.url)?.let { scrapeDlc(it, console) }
        Pair(files.size, tags.sumOf { it.size })
    }

    /** The DLC list at [url] in place of [console]'s DLC; logged when it can't be read. */
    private suspend fun scrapeDlc(url: String, console: Console) {
        try {
            val list = fetch(url) { NoPayStationTsvParser.parseDlc(it) }
            dao.replaceDlc(
                console.id,
                list.dlcs.map {
                    PsnDlcEntity(console.id, it.contentId, it.titleId, it.name, it.pkgUrl, it.fileSize, it.sha256, it.zrif)
                },
            )
            Log.i(TAG, "${console.name}: ${list.dlcs.size} DLC from the NoPayStation DLC list${skippedSummary(list.skipped)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "${console.name}: no DLC from $url: ${e.message}")
        }
    }

    /**
     * The list, read as it streams in; a failed connection is tried again, a list that isn't one is not, nor one the
     * server doesn't have (404).
     */
    private suspend fun fetch(url: String): NpsList = fetch(url) { NoPayStationTsvParser.parse(it) }

    private suspend fun <T> fetch(url: String, parse: (Reader) -> T): T {
        var failures = 0
        while (true) {
            try {
                val connection = open(url)
                try {
                    val code = connection.responseCode
                    if (code == HttpURLConnection.HTTP_NOT_FOUND) throw FileNotFoundException("HTTP $code from $url")
                    if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code from $url")
                    return connection.inputStream.bufferedReader(Charsets.UTF_8).use { parse(it) }
                } finally {
                    connection.disconnect()
                }
            } catch (e: IOException) {
                if (e is FileNotFoundException || ++failures >= attempts) throw e
                delay(retryDelayMs * failures)
            }
        }
    }

    private fun skippedSummary(skipped: List<NpsSkip>): String {
        if (skipped.isEmpty()) return ""
        val counts = skipped.groupingBy { it.reason }.eachCount()
        return "; left out: " + NpsSkip.Reason.entries.filter { it in counts }.joinToString { "${counts.getValue(it)} ${REASONS.getValue(it)}" }
    }

    companion object {
        private const val TAG = "NpsTsvScraping"

        private val REASONS = mapOf(
            NpsSkip.Reason.NO_PKG to "without a PKG",
            NpsSkip.Reason.NO_ZRIF to "without a licence",
            NpsSkip.Reason.BAD_TITLE_ID to "with an odd title id",
            NpsSkip.Reason.BAD_CONTENT_ID to "with an odd content id",
            NpsSkip.Reason.DUPLICATE to "repeated",
        )

        /** Whether [url] is a list this scraper reads: an http(s) link whose path ends in `.tsv`. */
        fun handles(url: String): Boolean {
            val uri = try { URI(url.trim()) } catch (_: Exception) { return false }
            val scheme = uri.scheme?.lowercase() ?: return false
            return (scheme == "http" || scheme == "https") && uri.path.orEmpty().lowercase().endsWith(".tsv")
        }

        /**
         * The DLC list beside the games' list at [gamesUrl]: NoPayStation's `PSV_DLCS.tsv` for its `PSV_GAMES.tsv`;
         * null for any other list.
         */
        fun dlcListOf(gamesUrl: String): String? {
            val uri = try { URI(gamesUrl.trim()) } catch (_: Exception) { return null }
            val path = uri.rawPath ?: return null
            if (!path.endsWith("/$GAMES_LIST", ignoreCase = true)) return null
            return URI(uri.scheme, uri.rawAuthority, path.dropLast(GAMES_LIST.length) + DLC_LIST, null, null).toString()
        }

        private const val GAMES_LIST = "PSV_GAMES.tsv"
        private const val DLC_LIST = "PSV_DLCS.tsv"

        /**
         * The catalog's file name for a title's [name]. HTTP catalog files keep the link's URL-encoded name, and
         * [leafName] decodes any name with a '%' in it, so a '%' of the name itself is written as "%25".
         */
        fun catalogFileName(name: String): String = name.replace("%", "%25")

        /** Opens [url] for the list (the app's own connection; tests use it with fewer attempts). */
        internal fun connect(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", ScrapingConstants.USER_AGENT)
            connectTimeout = ScrapingConstants.CONNECTION_TIMEOUT_MS.toInt()
            readTimeout = ScrapingConstants.CONNECTION_TIMEOUT_MS.toInt()
        }
    }
}
