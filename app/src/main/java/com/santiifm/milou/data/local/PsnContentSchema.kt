package com.santiifm.milou.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Milou r: the PS Vita catalog's side table, `psn_content`
 * ([com.santiifm.milou.data.local.entity.PsnContentEntity]): a PS Vita catalog file's title id, content id and licence
 * (zRIF), which the catalog's own columns have no room for. The migration only adds the table, empty: the console's
 * scrape fills it (`NpsTsvScrapingService`), and no bundled list has the console yet. Nothing else changes.
 */
object PsnContentSchema {
    val SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `psn_content` (`fileId` INTEGER NOT NULL, `titleId` TEXT NOT NULL, `contentId` TEXT NOT NULL, `zrif` TEXT NOT NULL, `sha256` TEXT, `requiredFw` TEXT, `appVersion` TEXT, PRIMARY KEY(`fileId`), FOREIGN KEY(`fileId`) REFERENCES `downloadable_files`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_psn_content_titleId` ON `psn_content` (`titleId`)",
    )

    val MIGRATION = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            SQL.forEach { db.execSQL(it) }
        }
    }
}
