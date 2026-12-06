package com.santiifm.milou.store.effects

import com.santiifm.milou.core.platform.ArchivePolicy
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.VitaDlcFile
import com.santiifm.milou.data.library.VitaDlcState
import com.santiifm.milou.data.library.VitaInstaller
import com.santiifm.milou.data.local.dao.PsnContentDao
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.store.model.Dlc
import com.santiifm.milou.store.model.DlcBlock
import com.santiifm.milou.store.model.GameDlc
import com.santiifm.milou.store.model.GameVersions
import com.santiifm.milou.store.model.VersionDlc
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Milou r: a PS Vita game's DLC for its page. Each version's title id (its catalog file's `psn_content` row) has the
 * DLC of NoPayStation's DLC list (`psn_dlc`); Vita3K's storage says which it has and whether DLC can go in now
 * ([VitaInstaller.dlcState]). A Get downloads the DLC over the games' HTTP path ([VitaDlcFile]).
 */
@Singleton
class StoreDlc @Inject constructor(
    private val psn: PsnContentDao,
    private val locator: LibraryLocator,
    /** Lazily: the installer and the downloads come with the app's whole download side. */
    private val vita: dagger.Lazy<VitaInstaller>,
    private val downloads: dagger.Lazy<DownloadService>,
) {
    /** The DLC of [consoleId]'s [versions]; null for a console whose emulator doesn't install its games, or no DLC. */
    suspend fun of(consoleId: String, versions: GameVersions): GameDlc? {
        if (locator.platformFor(consoleId)?.archivePolicy != ArchivePolicy.EMULATOR_INSTALL) return null
        val library = locator.libraryModeActive()
        val byVersion = LinkedHashMap<String, VersionDlc>()
        for (version in versions.versions) {
            val file = version.files.firstOrNull() ?: continue
            val titleId = psn.byFile(consoleId, file.fileName)?.titleId ?: continue
            val rows = psn.dlcOf(consoleId, titleId)
            if (rows.isEmpty()) continue
            val state = vita.get().dlcState(titleId)
            byVersion[version.key] = VersionDlc(
                items = rows.map { Dlc(it.contentId, it.name, it.fileSize, it.folder) },
                // Without library install a PKG would go to the download folder, never to Vita3K.
                block = if (!library) DlcBlock.NO_LIBRARY else blockOf(state.block),
                installed = state.installed,
            )
        }
        return if (byVersion.isEmpty()) null else GameDlc(byVersion)
    }

    /** Starts the download of [consoleId]'s DLC [contentId]; its install into Vita3K follows. */
    suspend fun start(consoleId: String, contentId: String) {
        psn.dlc(consoleId, contentId)?.let { downloads.get().startDownload(VitaDlcFile.of(it)) }
    }

    private fun blockOf(block: VitaDlcState.Block?): DlcBlock? = when (block) {
        null -> null
        VitaDlcState.Block.NO_GRANT -> DlcBlock.NO_GRANT
        VitaDlcState.Block.NO_ZX -> DlcBlock.NO_ZX
        VitaDlcState.Block.NO_GAME -> DlcBlock.NO_GAME
    }
}
