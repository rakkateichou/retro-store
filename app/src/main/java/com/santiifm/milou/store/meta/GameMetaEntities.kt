package com.santiifm.milou.store.meta

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.santiifm.milou.data.local.entity.ConsoleEntity
import com.santiifm.milou.data.local.entity.splitBars
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.MediaMeta

/**
 * Milou r: a store game's facts and media from the LaunchBox Games Database, one row per store game that the media
 * index matched ([MediaRepository] imports them from the console's index file). Keyed like `store_games`, so shelves
 * and search can join them (genre, developer). A console's rows go with the console.
 */
@Entity(
    tableName = "game_meta",
    primaryKeys = ["consoleId", "titleKey"],
    foreignKeys = [
        ForeignKey(entity = ConsoleEntity::class, parentColumns = ["id"], childColumns = ["consoleId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class GameMetaEntity(
    val consoleId: String,
    /** `store_games.titleKey`. */
    val titleKey: String,
    /** LaunchBox's DatabaseID. */
    val lbId: Long,
    /** "|Action|Adventure|", or "" when it has none. */
    val genres: String,
    val year: Int?,
    val developer: String?,
    val publisher: String?,
    val players: Int?,
    val overview: String?,
    /** A verified YouTube ID or a Steam-hosted trailer playlist. */
    val videoId: String?,
    /** Gameplay screenshots, file names on the import's image host: "|<uuid>.png|<uuid>.jpg|", or "". */
    val shots: String,
    val titleShot: String?,
    /** A box front: the cover for games libretro has none of (every PS Vita game but a few). */
    val box: String?,
    /** How many LaunchBox users rated it: the Featured shelf's popularity ([GameMetaDao.mostRated]), never shown. */
    val ratings: Int? = null,
    /** A poster or the flyer of the time (since version 10: [GameMetaPosterSchema]), for the store's walls. */
    val poster: String? = null,
    val trailerThumbnail: String? = null,
    val floppy: Boolean? = null,
)

/**
 * Milou r: what a console's [GameMetaEntity] rows were made from, so they are made again when either side changes:
 * a new index file (its SHA-256) or the console's store games built again (`store_builds.builtAt`).
 */
@Entity(
    tableName = "game_meta_imports",
    foreignKeys = [
        ForeignKey(entity = ConsoleEntity::class, parentColumns = ["id"], childColumns = ["consoleId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class GameMetaImportEntity(
    @PrimaryKey val consoleId: String,
    /** The library platform whose index it came from ("psp"). */
    val platformId: String,
    /** The file's SHA-256 and the reader revision that produced these rows (older imports stored just the hash). */
    val indexSha256: String,
    /** `store_builds.builtAt` of the games it matched, 0 when the console had none built. */
    val storeBuiltAt: Long,
    /** Where the rows' images are: "https://images.launchbox-app.com/". */
    val imageBase: String,
    /** How many of the console's games it matched. */
    val matched: Int,
    val importedAt: Long,
)

/** Milou r: whether a YouTube video can be offered ([VideoCheck]): checked, or reported dead by the player. */
@Entity(tableName = "video_checks")
data class VideoCheckEntity(
    @PrimaryKey val videoId: String,
    val playable: Boolean,
    val checkedAt: Long,
)

/** A store game's title, as the media index matches it. */
data class StoreTitle(val titleKey: String, val title: String)

/** What a store game's page says from its [GameMetaEntity]: the meta line and the description. */
data class PageFacts(
    val consoleId: String,
    val titleKey: String,
    val genres: String,
    val year: Int?,
    val developer: String?,
    val publisher: String?,
    val overview: String?,
    val floppy: Boolean? = null,
)

/** A [GameMetaEntity] with its console's image host. */
data class GameMetaRow(
    @Embedded val meta: GameMetaEntity,
    val imageBase: String,
) {
    fun toMeta(): MediaMeta {
        fun url(name: String?) = name?.let { imageBase + it }
        return MediaMeta(
            key = GameKey(meta.consoleId, meta.titleKey),
            launchBoxId = meta.lbId,
            genres = splitBars(meta.genres),
            year = meta.year,
            developer = meta.developer,
            publisher = meta.publisher,
            players = meta.players,
            overview = meta.overview,
            videoId = meta.videoId,
            shots = splitBars(meta.shots).map { imageBase + it },
            titleShot = url(meta.titleShot),
            box = url(meta.box),
            poster = url(meta.poster),
            trailerThumbnail = url(meta.trailerThumbnail),
        )
    }
}
