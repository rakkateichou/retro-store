package com.santiifm.milou.store.steam

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.santiifm.milou.data.library.FrontendNotifier
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.SteamArtwork
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import com.santiifm.milou.store.StorePrefs
import com.santiifm.milou.store.catalog.StoreBuildEntity
import com.santiifm.milou.store.catalog.StoreGameEntity
import com.santiifm.milou.store.catalog.StoreGameKeyEntity
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.meta.GameMetaImportEntity
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class SteamGame(val appId: Int, val name: String, val installed: Boolean, val year: Int? = null)

@Singleton
class SteamLibrary @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: MilouDatabase,
    private val locator: LibraryLocator,
    private val notifier: FrontendNotifier,
    private val prefs: StorePrefs,
    private val artwork: SteamArtwork,
    private val storefront: SteamStorefront,
) {
    private val lock = Mutex()
    private var retryPagesAt = 0L

    private val listings by lazy {
        context.assets.open("steam/listings.bin").use { SteamListings(it.readBytes()) }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val granted = context.contentResolver.persistedUriPermissions.any { it.uri == URI && it.isReadPermission }
                val shared = if (granted) {
                    val cursor = context.contentResolver.query(URI, null, null, null, null) ?: return@withLock
                    cursor.use {
                        val id = it.getColumnIndexOrThrow("appId")
                        val name = it.getColumnIndexOrThrow("name")
                        val installed = it.getColumnIndexOrThrow("installed")
                        val releaseYear = it.getColumnIndex("releaseYear")
                        buildList {
                            while (it.moveToNext()) {
                                val appId = it.getInt(id)
                                val year = if (releaseYear >= 0 && !it.isNull(releaseYear)) it.getInt(releaseYear) else listings[appId]?.year
                                add(SteamGame(appId, it.getString(name), it.getInt(installed) != 0, year))
                            }
                        }
                    }
                } else emptyList()
                artwork.prefetch(shared.associate { it.appId to it.name })
                val filters = prefs.steamFilters.value
                val games = shared.filter { filters.show(it, listings[it.appId]?.flags ?: 0) }
                if (games.isEmpty() && db.consoleDao().getConsoleById(PLATFORM) == null) return@withLock
                if (games.isNotEmpty() && locator.libraryModeActive()) {
                    val root = locator.root()
                    val added = SteamShortcuts.sync(File(root, PLATFORM), games.filter { it.installed })
                    if (added.isNotEmpty()) notifier.libraryChanged(root, listOf(PLATFORM), added)
                }
                val existing = db.storeGamesDao().consolePage(PLATFORM, 0, -1)
                    .associate { it.game.titleKey to SteamGame(it.game.titleKey.toInt(), it.game.displayTitle, it.owned) }
                val metadata = db.gameMetaDao().rows(PLATFORM).associateBy { it.titleKey }
                val catalogChanged = games.size != existing.size || games.any {
                    val key = it.appId.toString()
                    existing[key]?.name != it.name || metadata[key]?.year != it.year
                }
                if (catalogChanged || (games.isNotEmpty() && db.gameMetaDao().importOf(PLATFORM) == null)) {
                    replace(games, metadata)
                } else if (games.any { existing[it.appId.toString()]?.installed != it.installed }) {
                    db.libraryDao().replaceConsole(PLATFORM, installedEntries(games))
                }
                if (games.isNotEmpty()) refreshPages(games)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SteamLibrary", "Could not refresh GameNative library", e)
            }
        }
    }

    private fun installedEntries(games: List<SteamGame>) = games.filter { it.installed }.map {
        LibraryEntryEntity(PLATFORM, it.appId.toString(), "gamenative://run?appid=${it.appId}&gamesource=STEAM", 0, 0)
    }

    /** Keep the last successful store pages usable offline, including while new pages are being fetched. */
    private suspend fun refreshPages(games: List<SteamGame>) {
        val meta = db.gameMetaDao()
        val record = meta.importOf(PLATFORM) ?: return
        val now = System.currentTimeMillis()
        if (now < retryPagesAt) return
        if (record.indexSha256 == PAGE_DATA && now - record.importedAt in 0 until PAGE_TTL) return
        try {
            val saved = meta.rows(PLATFORM).associateBy { it.titleKey }
            val olderPages = mutableListOf<GameMetaEntity>()
            for (batch in games.chunked(50)) {
                val items = storefront.items(batch.map { it.appId }, SteamPage.fields)
                val rows = batch.mapNotNull { game ->
                    val previous = saved[game.appId.toString()]
                    val page = items[game.appId]?.let { SteamPage.read(game, it) }
                    val merged = page?.copy(overview = page.overview ?: previous?.overview,
                        shots = page.shots.ifBlank { previous?.shots.orEmpty() },
                        videoId = page.videoId ?: previous?.videoId,
                        trailerThumbnail = page.trailerThumbnail ?: previous?.trailerThumbnail) ?: previous
                    if (merged != null && (merged.overview == null || merged.shots.isEmpty() || merged.videoId == null)) {
                        olderPages += merged
                    }
                    merged?.takeIf { it != previous }
                }
                if (rows.isNotEmpty()) meta.insertMeta(rows)
            }
            for (batch in olderPages.chunked(10)) {
                val rows = batch.mapNotNull { page ->
                    storefront.details(page.titleKey.toInt())?.let { SteamPage.supplement(page, it) }?.takeIf { it != page }
                }
                if (rows.isNotEmpty()) meta.insertMeta(rows)
            }
            meta.putImport(record.copy(indexSha256 = PAGE_DATA, importedAt = now))
        } catch (e: IOException) {
            retryPagesAt = System.currentTimeMillis() + 5 * 60_000L
            Log.i("SteamLibrary", "Steam store pages will refresh on the next sync", e)
        }
    }

    private suspend fun replace(games: List<SteamGame>, metadata: Map<String, GameMetaEntity>) = db.withTransaction {
        val consoles = db.consoleDao()
        val library = db.libraryDao()
        library.clearConsole(PLATFORM)
        consoles.deleteConsoleById(PLATFORM)
        if (games.isEmpty()) return@withTransaction
        consoles.insertConsole(ConsoleEntity(PLATFORM, "Steam", "valve", "[]"))
        // Imported IDs use a separate range from the ROM catalog's auto-incrementing file IDs.
        val files = games.map { game ->
            val id = game.appId.toString()
            DownloadableFileEntity(id = -game.appId.toLong(), name = game.name, fileName = "$id.steamappid",
                consoleId = PLATFORM, downloadUrl = "", fileExtension = "steamappid",
                nameKey = id, title = game.name, displayTitle = game.name)
        }
        db.downloadableFileDao().insertFiles(files)
        val rows = files.map {
            StoreGameEntity(PLATFORM, it.nameKey, it.title, it.displayTitle, it.id, "", 0, 0, 1, 1, 0, false)
        }
        val keys = files.map { StoreGameKeyEntity(PLATFORM, it.nameKey, it.nameKey) }
        val builtAt = System.currentTimeMillis()
        db.storeGamesDao().replaceConsole(PLATFORM, rows, keys,
            StoreBuildEntity(PLATFORM, files.size, files.maxOf { it.id }, StoreGamesBuilder.RULES, builtAt))
        val pages = games.map { game ->
            metadata[game.appId.toString()]?.let { return@map it.copy(year = game.year) }
            GameMetaEntity(consoleId = PLATFORM, titleKey = game.appId.toString(), lbId = 0, genres = "", year = game.year,
                developer = null, publisher = null, players = null, overview = null, videoId = null,
                shots = "", titleShot = null, box = null)
        }
        val meta = db.gameMetaDao()
        meta.insertMeta(pages)
        meta.putImport(GameMetaImportEntity(PLATFORM, PLATFORM, "steam", builtAt, "", pages.size, builtAt))
        library.insertEntries(installedEntries(games))
        Log.i("SteamLibrary", "Imported ${games.size} Steam games (${games.count { it.installed }} installed)")
    }

    companion object {
        private const val PAGE_DATA = "steam-pages-v2"
        private const val PAGE_TTL = 14L * 24 * 60 * 60 * 1000
        const val PLATFORM = "steam"
        const val PACKAGE = "app.gamenative"
        val URI: Uri = Uri.parse("content://app.gamenative.steam-library/games")
        fun accessIntent() = Intent().setClassName(PACKAGE, "app.gamenative.sync.SteamLibraryAccessActivity")
        fun installIntent(id: Int) = Intent("app.gamenative.INSTALL_STEAM_GAME").setPackage(PACKAGE).putExtra("app_id", id)
    }
}

@AndroidEntryPoint
class SteamLibraryReceiver : BroadcastReceiver() {
    @Inject lateinit var library: SteamLibrary
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "app.gamenative.STEAM_LIBRARY_CHANGED") return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { library.refresh() } finally { pending.finish() } }
    }
}
