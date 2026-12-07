package com.santiifm.milou.store.meta

import com.santiifm.milou.store.abandonware.AbandonwareCatalog
import android.content.Context
import android.util.Log
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.core.media.MediaRecord
import com.santiifm.milou.core.platform.PlatformCatalog
import com.santiifm.milou.data.local.dao.ConsoleDao
import com.santiifm.milou.data.local.entity.joinBars
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.MediaMeta
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: the store games' facts and media from the LaunchBox Games Database (genres, year, developer, publisher,
 * players, overview, a video, screenshots, a title screen and a box front), through the media index that
 * `.github/workflows/media-index.yml` publishes weekly on the `media-data` branch: one file per library platform
 * ([MediaIndexFile]), about 0.1 to 1.4 MB each.
 *
 * [ensure] fetches a console's file the first time the store needs it (a shelf or a game page of that console
 * appears), keeps it in `files/media-index/`, and asks again a week later with its ETag (an unchanged file is a 304).
 * A fetch that fails, or brings something that isn't the platform's index, keeps the last file. The file's games are
 * matched to the console's store games ([MediaIndexFile.find]: overrides, then the exact key, then the loose one) and
 * imported into `game_meta`, again whenever the file or the console's store games change, so shelves and search can
 * join them. Titles the file finds as one game are one store game ([com.santiifm.milou.store.catalog.SameGames]): an
 * import that finds two store games of one game (a new file, or the first) has the console built again ([rebuild]),
 * which groups them by this file, and imports what that built.
 */
@Singleton
class MediaRepository internal constructor(
    private val dir: File,
    private val dao: GameMetaDao,
    /** A console's name (consoles it doesn't know by id are matched to a platform by name). */
    private val consoleName: suspend (consoleId: String) -> String?,
    /** Where the platforms' files are: [BASE_URL]. */
    private val baseUrl: String,
    private val now: () -> Long,
    /** Builds a console's store games again ([StoreGamesBuilder.rebuild]); false when that failed. */
    private val rebuild: suspend (consoleId: String) -> Boolean = { false },
) {
    @Inject constructor(
        @ApplicationContext context: Context, dao: GameMetaDao, consoles: ConsoleDao, builder: dagger.Lazy<StoreGamesBuilder>,
    ) : this(
        File(context.filesDir, DIR), dao, { consoles.getConsoleById(it)?.name }, BASE_URL, System::currentTimeMillis,
        { builder.get().rebuild(it) },
    )

    private val locks = ConcurrentHashMap<String, Mutex>()
    /** The consoles built again for an index file (its SHA-256) that grouped their games otherwise: once each. */
    private val regrouped: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()
    /** When each platform's last fetch failed, so a console without network isn't asked about at every shelf. */
    private val failedAt = ConcurrentHashMap<String, Long>()

    /**
     * Makes sure [consoleId]'s store games have their facts and media in `game_meta`: fetches the console's index
     * file if it has none or its file was checked more than [REFRESH_MS] ago (not again for [RETRY_MS] after a fetch
     * failed), and imports it if the file or the console's store games changed since the last import. True when the
     * console's games are imported, from a fresh file or the last one; false when there is nothing to import (its
     * platform has no index, or none was ever fetched).
     */
    suspend fun ensure(consoleId: String): Boolean = withContext(Dispatchers.IO) {
        val platform = platformOf(consoleId) ?: return@withContext false
        locks.computeIfAbsent(platform) { Mutex() }.withLock {
            refresh(platform)
            import(consoleId, platform)
        }
    }

    /**
     * [consoleId]'s index file as last fetched, without its games ([MediaIndexFile.idOf] only), or null when it has
     * none or it can't be read. Never fetches: the store's build reads it ([StoreGamesBuilder]).
     */
    suspend fun lastIndex(consoleId: String): MediaIndexFile? = withContext(Dispatchers.IO) {
        val file = indexFile(platformOf(consoleId) ?: return@withContext null)
        if (!file.isFile) return@withContext null
        try {
            file.inputStream().buffered().use { MediaIndexFile.readGz(it, withGames = false) }
        } catch (e: IOException) {
            Log.w(TAG, "The media index of $consoleId can't be read for its build: ${e.message}")
            null
        }
    }

    /** A game's facts and media, or null when the index has no game for it (or [ensure] hasn't imported it yet). */
    suspend fun meta(key: GameKey): MediaMeta? = dao.meta(key.consoleId, key.titleKey)?.toMeta()

    /** [meta], and again whenever an import changes it. */
    fun observe(key: GameKey): Flow<MediaMeta?> = dao.observeMeta(key.consoleId, key.titleKey).map { it?.toMeta() }

    /** The library platform whose index a console's games are in, or null when it has none. */
    internal suspend fun platformOf(consoleId: String): String? {
        if (consoleId in AbandonwareCatalog.editions) return null
        // The console's own identity, not a folder the user mapped it to.
        val platform = PlatformCatalog.forConsole(consoleId, consoleName(consoleId)) ?: return null
        return platform.id.takeIf { PlatformCatalog.launchBoxNames(platform).isNotEmpty() }
    }

    internal fun indexFile(platform: String) = File(dir, "$platform.json.gz")

    private fun stateFile(platform: String) = File(dir, "$platform.state")

    private fun refresh(platform: String) {
        val file = indexFile(platform)
        val state = readState(platform)?.takeIf { file.isFile }
        val t = now()
        if (state != null && state.reads >= READS && t - state.checkedAt in 0 until REFRESH_MS) return
        failedAt[platform]?.let { if (t - it in 0 until RETRY_MS) return }
        try {
            fetch(platform, file, state)
            failedAt.remove(platform)
        } catch (e: IOException) {
            failedAt[platform] = t
            Log.w(TAG, "Fetching the media index of $platform failed (${if (state != null) "kept the last one" else "none yet"}): ${e.message}")
        }
    }

    private fun fetch(platform: String, file: File, known: IndexState?) {
        val connection = URL(baseUrl + file.name).openConnection() as HttpURLConnection
        val part = File(dir, "${file.name}.part")
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept-Encoding", "identity") // the file is gzip already
            known?.etag?.let { connection.setRequestProperty("If-None-Match", it) }
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    if (known == null) throw IOException("304 for a file never fetched")
                    writeState(platform, known.copy(checkedAt = now()))
                }
                HttpURLConnection.HTTP_OK -> {
                    dir.mkdirs()
                    val sha256 = connection.inputStream.use { copy(it, part) }
                    // An error page, a cut-off file or a newer format than this app reads never replaces the last one.
                    val index = part.inputStream().buffered().use { MediaIndexFile.readGz(it) }
                    if (index.platform != platform) throw IOException("got the index of ${index.platform}")
                    move(part, file)
                    writeState(platform, IndexState(connection.getHeaderField("ETag"), sha256, now()))
                    Log.i(TAG, "Fetched the media index of $platform: ${file.length()} bytes, ${index.games.size} games")
                }
                else -> throw IOException("HTTP $code")
            }
        } finally {
            connection.disconnect()
            part.delete()
        }
    }

    /** Copies [input] into [to], at most [MAX_BYTES], and returns its SHA-256. */
    private fun copy(input: InputStream, to: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        to.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) throw IOException("more than $MAX_BYTES bytes")
                digest.update(buffer, 0, n)
                out.write(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun import(consoleId: String, platform: String): Boolean {
        val file = indexFile(platform)
        val state = readState(platform)
        if (!file.isFile || state == null) return false
        // Read before the titles: if the games are built again meanwhile, the next ensure imports again.
        val builtAt = dao.storeBuiltAt(consoleId) ?: 0L
        val last = dao.importOf(consoleId)
        // A device can already have the new file from a weekly refresh under an older reader.
        val fingerprint = "${state.sha256}:$READS"
        if (last != null && last.platformId == platform && last.indexSha256 == fingerprint && last.storeBuiltAt == builtAt) {
            return true
        }
        val index = try {
            file.inputStream().buffered().use { MediaIndexFile.readGz(it) }
        } catch (e: IOException) {
            // Damaged on disk: dropped, so the next ensure fetches it again.
            Log.w(TAG, "The media index of $platform can't be read, dropped: ${e.message}")
            file.delete()
            stateFile(platform).delete()
            return false
        }
        val titles = dao.storeTitles(consoleId)
        val rows = titles.mapNotNull { t -> index.find(t.title)?.toEntity(consoleId, t.titleKey) }
        if (rows.size != rows.distinctBy { it.lbId }.size && regrouped.add(consoleId to state.sha256)) {
            // Store games of one LaunchBox game, built before this file was there: built again, grouped by it.
            Log.i(TAG, "Building $consoleId again: the media index of $platform has games it lists twice")
            if (rebuild(consoleId)) return import(consoleId, platform)
        }
        dao.replaceConsole(
            consoleId, rows,
            GameMetaImportEntity(consoleId, platform, fingerprint, builtAt, index.imageBase, rows.size, now()),
        )
        Log.i(TAG, "Matched ${rows.size} of $consoleId's ${titles.size} games in the media index of $platform")
        return true
    }

    private fun MediaRecord.toEntity(consoleId: String, titleKey: String) = GameMetaEntity(
        consoleId = consoleId, titleKey = titleKey, lbId = id, genres = joinBars(genres), year = year,
        developer = developer, publisher = publisher, players = players, overview = overview, videoId = videoId,
        shots = joinBars(shots), titleShot = titleShot, box = box, ratings = ratings, poster = poster,
    )

    /**
     * What is known of a platform's file: its ETag, its SHA-256, when the server was last asked about it, and what the
     * app that asked read of it ([READS]).
     */
    private data class IndexState(val etag: String?, val sha256: String, val checkedAt: Long, val reads: Int = READS)

    private fun readState(platform: String): IndexState? {
        val file = stateFile(platform)
        if (!file.isFile) return null
        return try {
            val p = Properties().apply { file.inputStream().use { load(it) } }
            IndexState(
                p.getProperty("etag"), p.getProperty("sha256") ?: return null, p.getProperty("checkedAt")?.toLong() ?: return null,
                p.getProperty("reads")?.toIntOrNull() ?: 1,
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun writeState(platform: String, state: IndexState) {
        val p = Properties()
        state.etag?.let { p.setProperty("etag", it) }
        p.setProperty("sha256", state.sha256)
        p.setProperty("checkedAt", state.checkedAt.toString())
        p.setProperty("reads", READS.toString())
        val temp = File(dir, "$platform.state.tmp")
        temp.outputStream().use { p.store(it, null) }
        move(temp, stateFile(platform))
    }

    private fun move(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        private const val TAG = "MediaRepository"

        /** The `media-data` branch, where the weekly workflow publishes the platforms' files. */
        const val BASE_URL = "https://raw.githubusercontent.com/rakkateichou/retro-store/media-data/"

        /** Under the app's files: the platforms' index files, and what is known of each. */
        const val DIR = "media-index"

        /** A file is asked about again (with its ETag) after a week: the index is built weekly. */
        const val REFRESH_MS = 7L * 24 * 60 * 60 * 1000

        /**
         * Recheck cached indexes on upgrade. Revision 2 added posters, 3 added edition years, and 4 picks up
         * reconstructed front covers and the short Switch title for Ace Angler.
         */
        const val READS = 4

        /** After a failed fetch, the platform isn't asked about again for this long. */
        const val RETRY_MS = 15L * 60 * 1000

        /** The largest platform's file is about 1.4 MB; anything this big is something else. */
        const val MAX_BYTES = 32L * 1024 * 1024

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val USER_AGENT = "Retro-Store"
    }
}
