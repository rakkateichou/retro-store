package com.santiifm.milou.data.library

import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.PsnDlcEntity
import com.santiifm.milou.data.service.NpsTsvScrapingService

/**
 * Milou r: a PS Vita DLC ([PsnDlcEntity]) as the download service takes it. A DLC isn't a catalog file (its id is 0):
 * its source is [SOURCE] and its file name carries its content id, "<name> [<content id>].pkg", so the download queue
 * keys it apart from the games and a saved queue finds it again ([VitaInstaller.dlcFile]). It downloads over the same
 * HTTP path as the games, and [VitaInstaller] hands it to Vita3K with its own zRIF.
 */
object VitaDlcFile {
    /** The download's source ([com.santiifm.milou.data.service.DownloadKey.source]). */
    const val SOURCE = "DLC"

    private val CONTENT_ID = Regex("""\[([A-Za-z0-9_-]+)]\.pkg$""")

    fun of(dlc: PsnDlcEntity) = DownloadableFileEntity(
        name = dlc.name,
        fileName = fileNameOf(dlc),
        consoleId = dlc.consoleId,
        downloadUrl = dlc.pkgUrl,
        fileSize = dlc.fileSize,
        fileExtension = "pkg",
        title = dlc.name,
        displayTitle = dlc.name,
        contentType = SOURCE,
    )

    /** "<name> [<content id>].pkg", a '%' of the name escaped as the catalog's are ([NpsTsvScrapingService.catalogFileName]). */
    fun fileNameOf(dlc: PsnDlcEntity): String = NpsTsvScrapingService.catalogFileName("${dlc.name} [${dlc.contentId}].pkg")

    /** The content id a DLC download's [fileName] carries; null when it carries none. */
    fun contentIdOf(fileName: String): String? = CONTENT_ID.find(fileName)?.groupValues?.get(1)

    fun isDlc(file: DownloadableFileEntity) = file.contentType == SOURCE
}
