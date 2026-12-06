package com.santiifm.milou.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import com.santiifm.milou.core.psn.NoPayStationTsvParser

/**
 * Milou r: a PS Vita DLC from NoPayStation's DLC list ([com.santiifm.milou.core.psn.NoPayStationTsvParser.parseDlc]),
 * linked to its game by [titleId] (the `psn_content` rows of the game's catalog files have the same). DLC are not
 * catalog files: the store lists them on their game's page. A console's scrape replaces its rows; they go with the
 * console.
 *
 * [zrif] is the licence. It is never logged and never put in a URL: [toString] leaves it out.
 */
@Entity(
    tableName = "psn_dlc",
    primaryKeys = ["consoleId", "contentId"],
    foreignKeys = [
        ForeignKey(
            entity = ConsoleEntity::class,
            parentColumns = ["id"],
            childColumns = ["consoleId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("titleId")],
)
data class PsnDlcEntity(
    val consoleId: String,
    /** "UP9000-PCSA00001_00-MNRV0ADDCONTSE00". */
    val contentId: String,
    /** The game's title id: Vita3K's `ux0/addcont/<titleId>`. */
    val titleId: String,
    val name: String,
    val pkgUrl: String,
    /** Bytes; 0 when the list has none. */
    val fileSize: Long,
    /** The PKG's SHA-256 (lower-case hex), when the list has one. */
    val sha256: String?,
    /** The zRIF licence (base64), for Vita3K's `--zrif`. */
    val zrif: String,
) {
    /** Its folder in `ux0/addcont/<titleId>/`. */
    val folder: String get() = NoPayStationTsvParser.dlcFolderOf(contentId) ?: contentId

    override fun toString(): String =
        "PsnDlcEntity(consoleId=$consoleId, contentId=$contentId, titleId=$titleId, name=$name, fileSize=$fileSize, zrif=<hidden>)"
}
