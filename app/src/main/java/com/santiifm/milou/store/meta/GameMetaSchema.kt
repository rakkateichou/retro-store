package com.santiifm.milou.store.meta

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Milou r: the database version that adds the store games' LaunchBox facts and media: `game_meta`, what each
 * console's rows were imported from (`game_meta_imports`), and the video checks (`video_checks`). The tables start
 * empty; [MediaRepository] fills a console's rows the first time the store needs them. Nothing else changes.
 *
 * Listed in [com.santiifm.milou.data.local.ForkMigrations.ALL]. Its own file, so the migrations other changes add
 * at the same time meet this one only in that list.
 */
object GameMetaSchema {
    val SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `game_meta` (`consoleId` TEXT NOT NULL, `titleKey` TEXT NOT NULL, `lbId` INTEGER NOT NULL, `genres` TEXT NOT NULL, `year` INTEGER, `developer` TEXT, `publisher` TEXT, `players` INTEGER, `overview` TEXT, `videoId` TEXT, `shots` TEXT NOT NULL, `titleShot` TEXT, `box` TEXT, `ratings` INTEGER, PRIMARY KEY(`consoleId`, `titleKey`), FOREIGN KEY(`consoleId`) REFERENCES `consoles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE TABLE IF NOT EXISTS `game_meta_imports` (`consoleId` TEXT NOT NULL, `platformId` TEXT NOT NULL, `indexSha256` TEXT NOT NULL, `storeBuiltAt` INTEGER NOT NULL, `imageBase` TEXT NOT NULL, `matched` INTEGER NOT NULL, `importedAt` INTEGER NOT NULL, PRIMARY KEY(`consoleId`), FOREIGN KEY(`consoleId`) REFERENCES `consoles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE TABLE IF NOT EXISTS `video_checks` (`videoId` TEXT NOT NULL, `playable` INTEGER NOT NULL, `checkedAt` INTEGER NOT NULL, PRIMARY KEY(`videoId`))",
    )

    /**
     * From the version before it in [com.santiifm.milou.data.local.ForkMigrations.ALL] to 8. It only creates its own
     * tables, so a renumbering changes its start version and nothing else (the tests take both from here).
     */
    val MIGRATION = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            SQL.forEach { db.execSQL(it) }
        }
    }

    /** The tables this version adds. */
    val TABLES = listOf("game_meta", "game_meta_imports", "video_checks")
}

/**
 * Milou r: version 10, a game's poster ([GameMetaEntity.poster]: a LaunchBox poster or the flyer of the time, which the
 * store's walls hang). The rows imported before it have none, so the imports are forgotten too: the next
 * [MediaRepository.ensure] of each console imports its file again (and fetches a newer one first: [MediaRepository.READS]).
 */
object GameMetaPosterSchema {
    val SQL = listOf(
        "ALTER TABLE `game_meta` ADD COLUMN `poster` TEXT",
        "DELETE FROM `game_meta_imports`",
    )

    val MIGRATION = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            SQL.forEach { db.execSQL(it) }
        }
    }
}

/** A known floppy or optical edition; older rows use the release year as a display fallback. */
object PcMediumSchema {
    val MIGRATION = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE game_meta ADD COLUMN floppy INTEGER")
        }
    }
}

/** The published preview frame for Steam trailers. */
object SteamTrailerSchema {
    val MIGRATION = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `game_meta` ADD COLUMN `trailerThumbnail` TEXT")
        }
    }
}
