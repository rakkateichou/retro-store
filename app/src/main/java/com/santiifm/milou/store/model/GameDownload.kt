package com.santiifm.milou.store.model

import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.data.library.VitaDlcFile
import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.data.library.VitaLine
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.model.DownloadStatus
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.key
import com.santiifm.milou.store.catalog.VersionGrouper

/** Where a game's download is, as the store shows it (on the object, the action button and the Downloads tab). */
enum class DownloadPhase { QUEUED, DOWNLOADING, INSTALLING, DONE, FAILED, STOPPED }

/**
 * A game's download: the downloads of its files (a multi-disc game's discs) folded into one, as the store shows a
 * game once. [position] is its place in line while [DownloadPhase.QUEUED] (1 starts next), else 0.
 */
data class GameDownload(
    val key: GameKey,
    /** The first file's name without its extension: "Final Fantasy VII (USA) (Disc 1)". */
    val name: String,
    val phase: DownloadPhase,
    /** 0..1 over every file's bytes; a file being installed counts whole. */
    val progress: Float,
    val doneBytes: Long,
    val totalBytes: Long,
    val position: Int,
    /** MB/s over the files downloading. */
    val speed: Float,
    val files: List<DownloadKey>,
    /**
     * A PS Vita game downloaded and on its way into Vita3K ([DownloadPhase.INSTALLING]): nothing of the app's runs for
     * it any more, so there is nothing to cancel.
     */
    val inVita3k: Boolean = false,
) {
    /** In the list and not finished: what Cancel stops. */
    val open: Boolean get() = !inVita3k &&
        (phase == DownloadPhase.QUEUED || phase == DownloadPhase.DOWNLOADING || phase == DownloadPhase.INSTALLING)

    val parts: TitleParts get() = TitleParts.of(RomName.parse("$name.x").displayTitle.ifBlank { name })

    companion object {
        /** The store game a download's file belongs to: its console and its title, as the store builds them. */
        fun keyOf(item: DownloadItemModel): GameKey =
            GameKey(item.consoleId, VersionGrouper.titleKey(RomName.parse(item.fileName).title))

        /**
         * The download list ([com.santiifm.milou.data.service.DownloadService.downloads]) by game, in the order the
         * Downloads tab lists them: downloading, then waiting in line order, then failed and stopped, then finished
         * (newest first: the list adds new entries at the end).
         */
        fun fold(items: List<DownloadItemModel>, canonical: Map<GameKey, GameKey> = emptyMap()): List<GameDownload> {
            val byGame = LinkedHashMap<GameKey, MutableList<DownloadItemModel>>()
            // PS Vita DLC aren't games: their game's page shows them ([dlc]).
            for (item in items.filterNot { it.source == VitaDlcFile.SOURCE }) {
                val key = keyOf(item)
                byGame.getOrPut(canonical[key] ?: key) { ArrayList() } += item
            }
            val games = byGame.map { (key, files) -> of(key, files) }
            val order = compareBy<IndexedValue<GameDownload>>(
                { rank(it.value.phase) },
                { if (it.value.phase == DownloadPhase.QUEUED) it.value.position else 0 },
                { if (it.value.phase == DownloadPhase.DONE) -it.index else it.index },
            )
            return games.withIndex().sortedWith(order).map { it.value }
        }

        /** The PS Vita DLC downloads ([VitaDlcFile]), each on its own, by content id. */
        fun dlc(items: List<DownloadItemModel>): Map<String, GameDownload> = items
            .filter { it.source == VitaDlcFile.SOURCE }
            .mapNotNull { item -> VitaDlcFile.contentIdOf(item.fileName)?.let { it to of(keyOf(item), listOf(item)) } }
            .toMap()

        private fun rank(phase: DownloadPhase) = when (phase) {
            DownloadPhase.DOWNLOADING, DownloadPhase.INSTALLING -> 0
            DownloadPhase.QUEUED -> 1
            DownloadPhase.FAILED, DownloadPhase.STOPPED -> 2
            DownloadPhase.DONE -> 3
        }

        private fun of(key: GameKey, files: List<DownloadItemModel>): GameDownload {
            val statuses = files.map { it.status }
            fun any(vararg s: DownloadStatus) = statuses.any { it in s }
            // Milou r (#26): a PS Vita game is installed once Vita3K has it. Until then its finished download says
            // how far it has got: under way, or stuck until the owner allows the storage or gets the game again.
            val vita = files.filter { it.status == DownloadStatus.COMPLETED }.mapNotNull { VitaInstaller.lineOf(it.message) }
            val phase = when {
                any(DownloadStatus.DOWNLOADING) -> DownloadPhase.DOWNLOADING
                any(DownloadStatus.UNZIPPING, DownloadStatus.COPYING) -> DownloadPhase.INSTALLING
                // A disc done and the next one waiting: the game is under way, not waiting.
                any(DownloadStatus.QUEUED) && any(DownloadStatus.COMPLETED) -> DownloadPhase.DOWNLOADING
                any(DownloadStatus.QUEUED) -> DownloadPhase.QUEUED
                any(DownloadStatus.FAILED) -> DownloadPhase.FAILED
                any(DownloadStatus.STOPPED) -> DownloadPhase.STOPPED
                VitaLine.STUCK in vita -> DownloadPhase.FAILED
                VitaLine.UNDER_WAY in vita -> DownloadPhase.INSTALLING
                else -> DownloadPhase.DONE
            }
            var done = 0L
            var total = 0L
            for (f in files) {
                val size = f.fileSize.coerceAtLeast(0)
                total += size
                done += when (f.status) {
                    DownloadStatus.COMPLETED, DownloadStatus.UNZIPPING, DownloadStatus.COPYING -> size
                    DownloadStatus.DOWNLOADING, DownloadStatus.FAILED, DownloadStatus.STOPPED ->
                        if (size > 0) f.downloadedBytes.coerceIn(0, size) else f.downloadedBytes.coerceAtLeast(0)
                    DownloadStatus.QUEUED -> 0L
                }
            }
            val progress = when {
                phase == DownloadPhase.DONE -> 1f
                total > 0 -> (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
                else -> files.map { it.progress }.average().toFloat().coerceIn(0f, 1f)
            }
            val position = files.filter { it.status == DownloadStatus.QUEUED && it.queuePosition > 0 }
                .minOfOrNull { it.queuePosition } ?: 0
            return GameDownload(
                key = key,
                name = files.first().name.ifBlank { files.first().fileName.substringBeforeLast('.') },
                phase = phase,
                progress = progress,
                doneBytes = done,
                totalBytes = total,
                position = if (phase == DownloadPhase.QUEUED) position else 0,
                speed = files.filter { it.status == DownloadStatus.DOWNLOADING }.sumOf { it.downloadSpeed.toDouble() }.toFloat(),
                files = files.map { it.key },
                inVita3k = phase == DownloadPhase.INSTALLING && vita.isNotEmpty() && !any(DownloadStatus.UNZIPPING, DownloadStatus.COPYING),
            )
        }
    }
}
