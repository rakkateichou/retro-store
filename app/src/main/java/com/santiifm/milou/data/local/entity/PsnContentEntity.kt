package com.santiifm.milou.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Milou r: what installing a PS Vita catalog file needs beyond its download (NoPayStation's list,
 * [com.santiifm.milou.core.psn.NoPayStationTsvParser]): the title and content ids and the licence. One row per catalog
 * file; it goes with the file (a console's rescan deletes its files, and the foreign key deletes these).
 *
 * [zrif] is the licence. It is never logged and never put in a URL: [toString] leaves it out.
 */
@Entity(
    tableName = "psn_content",
    foreignKeys = [
        ForeignKey(
            entity = DownloadableFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("titleId")],
)
data class PsnContentEntity(
    /** The catalog file ([DownloadableFileEntity.id]). */
    @PrimaryKey val fileId: Long,
    /** "PCSA00011": Vita3K's `ux0/app/<titleId>` folder and the `.dpt` stub's `vita_game_id`. */
    val titleId: String,
    /** "UP9000-PCSA00011_00-PDUSAP1648614961". */
    val contentId: String,
    /** The zRIF licence (base64), for Vita3K's `--zrif`. */
    val zrif: String,
    /** The PKG's SHA-256 (lower-case hex), when the list has one. */
    val sha256: String?,
    val requiredFw: String?,
    val appVersion: String?,
) {
    override fun toString(): String =
        "PsnContentEntity(fileId=$fileId, titleId=$titleId, contentId=$contentId, sha256=$sha256, " +
            "requiredFw=$requiredFw, appVersion=$appVersion, zrif=<hidden>)"
}
