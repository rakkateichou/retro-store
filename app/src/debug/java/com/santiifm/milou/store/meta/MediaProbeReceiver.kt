package com.santiifm.milou.store.meta

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.MediaMeta
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Milou r, dev build only: runs [MediaRepository.ensure] for a console, as the store will when it first shows it, and
 * logs what came of it (tag MediaProbe). Nothing in the app calls the media index before the store's pages do, so
 * this is how it is tried on the device:
 *
 *   adb shell "am broadcast -n io.github.rakkateichou.retrostore.dev/com.santiifm.milou.store.meta.MediaProbeReceiver
 *     --es console playstation_portable --es title 'Ridge Racer'"
 *
 * `title` (optional) is a store game's title (`store_games.title`); its facts are logged, and its video is checked
 * ([VideoCheck], one oEmbed request).
 */
class MediaProbeReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun mediaRepository(): MediaRepository
        fun gameMetaDao(): GameMetaDao
        fun videoCheck(): VideoCheck
    }

    override fun onReceive(context: Context, intent: Intent) {
        val console = intent.getStringExtra("console") ?: return Unit.also { Log.w(TAG, "no console given (--es console <id>)") }
        val title = intent.getStringExtra("title")
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(TIMEOUT_MS) {
                    MediaProbe.run(
                        console, title,
                        ensure = deps.mediaRepository()::ensure,
                        games = { deps.gameMetaDao().storeTitles(it).size },
                        imported = deps.gameMetaDao()::importOf,
                        meta = deps.mediaRepository()::meta,
                        playable = deps.videoCheck()::playable,
                    ).forEach { Log.i(TAG, it) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "probe of $console failed: $e", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "MediaProbe"
        /** A broadcast's work must end within a minute. */
        const val TIMEOUT_MS = 50_000L
    }
}

/** What [MediaProbeReceiver] logs. */
internal object MediaProbe {
    suspend fun run(
        console: String,
        title: String?,
        ensure: suspend (String) -> Boolean,
        games: suspend (String) -> Int,
        imported: suspend (String) -> GameMetaImportEntity?,
        meta: suspend (GameKey) -> MediaMeta?,
        playable: suspend (String) -> Boolean,
    ): List<String> = buildList {
        val ok = ensure(console)
        val import = imported(console)
        if (!ok || import == null) {
            add("$console: no media index (none for its platform, or not fetched; see MediaRepository's log)")
            return@buildList
        }
        add("$console: ${import.matched} of ${games(console)} games matched in ${import.platformId}.json.gz (sha256 ${import.indexSha256.take(12)})")
        if (title == null) return@buildList
        val m = meta(GameKey(console, VersionGrouper.titleKey(title)))
        if (m == null) {
            add("\"$title\": no facts (no store game of that title, or the index has no game for it)")
            return@buildList
        }
        add("\"$title\": LaunchBox ${m.launchBoxId}, ${m.genres.joinToString("/").ifEmpty { "no genre" }}, ${m.year ?: "no year"}, " +
            "${m.developer ?: "no developer"} / ${m.publisher ?: "no publisher"}, ${m.players ?: "?"} players")
        add("\"$title\": ${m.shots.size} gameplay shots, title screen ${m.titleShot != null}, box ${m.box != null}, overview ${m.overview?.length ?: 0} chars")
        m.shots.firstOrNull()?.let { add("\"$title\": first shot $it") }
        add("\"$title\": video " + (m.videoId?.let { "$it, ${if (playable(it)) "playable" else "not offered"}" } ?: "none"))
    }
}
