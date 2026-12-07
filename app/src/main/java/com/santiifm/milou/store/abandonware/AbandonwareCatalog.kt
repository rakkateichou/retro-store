package com.santiifm.milou.store.abandonware

import com.santiifm.milou.core.install.InstallPlanner
import com.santiifm.milou.core.naming.RomName
import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.santiifm.milou.core.media.MediaIndexFile
import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.ManufacturerEntity
import com.santiifm.milou.data.local.entity.joinBars
import com.santiifm.milou.store.catalog.StoreBuildEntity
import com.santiifm.milou.store.catalog.StoreGameEntity
import com.santiifm.milou.store.catalog.StoreGameKeyEntity
import com.santiifm.milou.store.catalog.StoreGamesBuilder
import com.santiifm.milou.store.meta.GameMetaEntity
import com.santiifm.milou.store.meta.GameMetaImportEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AbandonwareCatalog @Inject constructor(@param:ApplicationContext private val context: Context, private val db: MilouDatabase) {
    private val lock = Mutex()

    suspend fun ensure() = withContext(Dispatchers.IO) {
        lock.withLock {
            for ((console, name) in editions) {
                if (db.gameMetaDao().importOf(console)?.indexSha256 == REVISION) continue
                try { import(console, name) } catch (e: IOException) { Log.w("Abandonware", "Could not load $name", e) }
            }
        }
    }

    private suspend fun import(console: String, name: String) {
        val platform = console.substringAfter('_')
        val prefix = "abandonware/$platform"
        val media = context.assets.open("$prefix-media.idx").use { MediaIndexFile.readGz(it) }
        val listing = GZIPInputStream(context.assets.open("$prefix.idx")).bufferedReader().use { JsonParser.parseReader(it).asJsonArray }
        val files = ArrayList<DownloadableFileEntity>(listing.size())
        val rows = ArrayList<StoreGameEntity>(listing.size())
        val facts = ArrayList<GameMetaEntity>(listing.size())
        val duplicateNames = listing.groupingBy { InstallPlanner.safeName(it.asJsonArray[1].asString).lowercase() }
            .eachCount().filterValues { it > 1 }.keys
        for (entry in listing) {
            val a = entry.asJsonArray
            val slug = a[0].asString
            val title = a[1].asString
            val year = a[2].asString.toIntOrNull()
            val preview = a[3].asString.takeIf { it.startsWith("/media/") }?.let { HOST + it }
            val rank = a[4].asInt
            val id = -((1L shl 40) + slug.substringAfterLast('-').toLong(36) * 2 + if (platform == "dos") 0 else 1)
            val game = media.games[media.keys[slug]]
            fun image(file: String?) = file?.let { media.imageBase + it }
            val shots = game?.shots.orEmpty().mapNotNull(::image).ifEmpty { listOfNotNull(preview) }
            val safe = InstallPlanner.safeName(title)
            val basename = if (safe.lowercase() in duplicateNames) "$safe (${year ?: "Unknown"}-${slug.substringAfterLast('-')})" else safe
            files += DownloadableFileEntity(id = id, consoleId = console, name = title, nameKey = slug, title = title,
                displayTitle = title, fileName = "$basename.zip", fileExtension = "zip", downloadUrl = page(slug))
            rows += StoreGameEntity(console, slug, title, title, id, "", 0, 0, 1, 1, 0, false)
            facts += GameMetaEntity(console, slug, game?.id ?: 0, joinBars(game?.genres.orEmpty()), year ?: game?.year,
                game?.developer, game?.publisher, game?.players, game?.overview, game?.videoId, joinBars(shots),
                image(game?.titleShot), image(game?.box) ?: image(game?.poster) ?: image(game?.titleShot) ?: preview ?: shots.firstOrNull(), game?.ratings ?: if (rank > 0) 81 - rank else null,
                image(game?.poster))
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            val makes = db.manufacturerDao()
            if (makes.getManufacturerById("abandonware") == null) makes.insertManufacturer(ManufacturerEntity("abandonware", "My Abandonware"))
            db.consoleDao().insertConsolesIgnore(listOf(ConsoleEntity(console, "My Abandonware · $name", "abandonware", "[]")))
            val dao = db.downloadableFileDao()
            val choices = db.browseDao().chosenClassicFiles(console).associateBy { it.id }
            val mediaDao = db.gameMetaDao()
            val selectedMedia = choices.values.associate { it.nameKey to mediaDao.meta(console, it.nameKey)?.meta?.floppy }
            dao.deleteFilesByConsoleId(console)
            dao.insertFiles(files.map { file -> choices[file.id]?.let { old ->
                file.copy(fileName = old.fileName, downloadUrl = old.downloadUrl, fileExtension = old.fileExtension, fileSize = old.fileSize)
            } ?: file })
            db.storeGamesDao().replaceConsole(console, rows, files.flatMap { file ->
                val rom = RomName.parse(file.fileName)
                listOf(file.nameKey, rom.nameKey, rom.title.lowercase()).distinct().map { StoreGameKeyEntity(console, it, file.nameKey) }
            },
                StoreBuildEntity(console, files.size, files.maxOf { it.id }, StoreGamesBuilder.RULES, now))
            mediaDao.replaceConsole(console, facts.map { row -> selectedMedia[row.titleKey]?.let { row.copy(floppy = it) } ?: row },
                GameMetaImportEntity(console, platform, REVISION, now, "", facts.size, now))
        }
        Log.i("Abandonware", "Imported ${files.size} $name games")
    }

    companion object {
        const val HOST = "https://www.myabandonware.com"
        private const val REVISION = "myabandonware-20261208-3"
        val editions = mapOf("abandonware_dos" to "DOS", "abandonware_windows" to "Windows")
        fun page(slug: String) = "$HOST/game/$slug"
    }
}
