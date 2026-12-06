package com.santiifm.milou.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Milou r: the PS Vita catalog's side tables. `psn_content` ([com.santiifm.milou.data.local.entity.PsnContentEntity]):
 * a PS Vita catalog file's title id, content id and licence (zRIF), which the catalog's own columns have no room for.
 * `psn_dlc` ([com.santiifm.milou.data.local.entity.PsnDlcEntity]): the DLC of NoPayStation's DLC list, by their games'
 * title ids. The migration only adds the tables, empty: the console's scrape fills them (`NpsTsvScrapingService`).
 * Nothing else changes.
 */
object PsnContentSchema {
    val SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `psn_content` (`fileId` INTEGER NOT NULL, `titleId` TEXT NOT NULL, `contentId` TEXT NOT NULL, `zrif` TEXT NOT NULL, `sha256` TEXT, `requiredFw` TEXT, `appVersion` TEXT, PRIMARY KEY(`fileId`), FOREIGN KEY(`fileId`) REFERENCES `downloadable_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_psn_content_titleId` ON `psn_content` (`titleId`)",
        "CREATE TABLE IF NOT EXISTS `psn_dlc` (`consoleId` TEXT NOT NULL, `contentId` TEXT NOT NULL, `titleId` TEXT NOT NULL, `name` TEXT NOT NULL, `pkgUrl` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `sha256` TEXT, `zrif` TEXT NOT NULL, PRIMARY KEY(`consoleId`, `contentId`), FOREIGN KEY(`consoleId`) REFERENCES `consoles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_psn_dlc_titleId` ON `psn_dlc` (`titleId`)",
    )

    val MIGRATION = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            SQL.forEach { db.execSQL(it) }
        }
    }
}
