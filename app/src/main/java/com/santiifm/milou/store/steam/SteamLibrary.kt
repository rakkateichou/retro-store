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
) {
    private val lock = Mutex()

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
                val years = db.gameMetaDao().years(PLATFORM).associate { it.titleKey to it.year }
                val catalogChanged = games.size != existing.size || games.any {
                    val key = it.appId.toString()
                    existing[key]?.name != it.name || years[key] != it.year
                }
                if (catalogChanged) {
                    replace(games)
                } else if (games.any { existing[it.appId.toString()]?.installed != it.installed }) {
                    db.libraryDao().replaceConsole(PLATFORM, installedEntries(games))
                }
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

    private suspend fun replace(games: List<SteamGame>) = db.withTransaction {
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
        val dated = games.mapNotNull { game ->
            val year = game.year ?: return@mapNotNull null
            GameMetaEntity(consoleId = PLATFORM, titleKey = game.appId.toString(), lbId = 0, genres = "", year = year,
                developer = null, publisher = null, players = null, overview = null, videoId = null,
                shots = "", titleShot = null, box = null)
        }
        val meta = db.gameMetaDao()
        if (dated.isNotEmpty()) {
            meta.insertMeta(dated)
            meta.putImport(GameMetaImportEntity(PLATFORM, PLATFORM, "steam", builtAt, "", dated.size, builtAt))
        }
        library.insertEntries(installedEntries(games))
        Log.i("SteamLibrary", "Imported ${games.size} Steam games (${games.count { it.installed }} installed)")
    }

    companion object {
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
