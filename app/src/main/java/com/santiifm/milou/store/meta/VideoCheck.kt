package com.santiifm.milou.store.meta

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: whether a game's video (a YouTube id from the media index, [com.santiifm.milou.store.model.MediaMeta.videoId])
 * can be offered. About 6 to 9 % of LaunchBox's videos are deleted, private or not embeddable, and the IFrame player
 * only says so once it is open (research/media.md §5.2), so the store asks YouTube's oEmbed endpoint first: one small
 * request when a game page opens.
 *
 * Only on a validated network: without one the video couldn't play anyway, and a captive portal would answer
 * anything. A video found playable is believed for [TTL_MS]; one found gone (by oEmbed, or by the player:
 * [markDead]) is never offered again. An answer that says neither (a server error, no connection) offers nothing
 * this time and is asked again next time.
 */
@Singleton
class VideoCheck internal constructor(
    private val dao: GameMetaDao,
    private val networkValidated: () -> Boolean,
    /** [OEMBED_URL]. */
    private val oembedUrl: String,
    private val now: () -> Long,
) {
    @Inject constructor(@ApplicationContext context: Context, dao: GameMetaDao) : this(
        dao, { validatedNetwork(context) }, OEMBED_URL, System::currentTimeMillis,
    )

    /** Whether to show [videoId]'s tile now. */
    suspend fun playable(videoId: String): Boolean = withContext(Dispatchers.IO) {
        if (!networkValidated()) return@withContext false
        if (videoId.startsWith(com.santiifm.milou.store.steam.SteamPage.TRAILERS)) return@withContext true
        if (!ID.matches(videoId)) return@withContext false
        dao.videoCheck(videoId)?.let { known ->
            if (!known.playable) return@withContext false
            if (now() - known.checkedAt in 0 until TTL_MS) return@withContext true
        }
        when (val code = ask(videoId)) {
            HttpURLConnection.HTTP_OK -> true.also { dao.putVideoCheck(VideoCheckEntity(videoId, true, now())) }
            in GONE -> false.also { dao.putVideoCheck(VideoCheckEntity(videoId, false, now())) }
            else -> false.also { Log.w(TAG, "No answer about video $videoId (${code ?: "no connection"})") }
        }
    }

    /** The player found [videoId] gone (not found, or not playable embedded): it is never offered again. */
    suspend fun markDead(videoId: String) = withContext(Dispatchers.IO) {
        dao.putVideoCheck(VideoCheckEntity(videoId, false, now()))
    }

    /** oEmbed's status for [videoId], or null without an answer. */
    private fun ask(videoId: String): Int? {
        val watch = URLEncoder.encode("https://www.youtube.com/watch?v=$videoId", "UTF-8")
        return try {
            val connection = URL("$oembedUrl?format=json&url=$watch").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            null
        }
    }

    companion object {
        private const val TAG = "VideoCheck"

        const val OEMBED_URL = "https://www.youtube.com/oembed"

        /** A playable video is checked again after 30 days. */
        const val TTL_MS = 30L * 24 * 60 * 60 * 1000

        /** oEmbed's answers for a video that won't play embedded: deleted (404), private (403), embedding off (401). */
        val GONE = setOf(400, 401, 403, 404, 410)

        private const val TIMEOUT_MS = 10_000

        private val ID = Regex("""[A-Za-z0-9_-]{11}""")

        /** Whether the active network reaches the internet (Android has checked it; needs ACCESS_NETWORK_STATE). */
        fun validatedNetwork(context: Context): Boolean = try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm?.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        } catch (e: SecurityException) {
            false
        }
    }
}
