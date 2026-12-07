package com.santiifm.milou.store.effects

import android.util.Log
import com.santiifm.milou.store.state.SettingsEffect
import com.santiifm.milou.store.state.SettingsInput
import com.santiifm.milou.store.state.SettingsRow
import com.santiifm.milou.store.state.StoreInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Runs the settings page's [SettingsEffect]s in [scope] (the store's view model's, on IO) and brings the settings in
 * as they are ([SettingsInput.Loaded], at the start and after every change). The store's own switches (music, the
 * bottom screen) are written at once, on the caller's thread, so the music hears them before the next press; the
 * library's settings in [scope]. A console's folder is written once the owner stops stepping through the choices.
 */
class SettingsController(
    private val backend: SettingsBackend,
    private val scope: CoroutineScope,
    private val dispatch: (StoreInput) -> Unit,
) {
    private val jobs = Any()
    private val folderJobs = HashMap<String, Job>()

    fun start() {
        scope.launch {
            backend.values.distinctUntilChanged().conflate().collect { dispatch(SettingsInput.Loaded(it)) }
        }
    }

    fun run(effect: SettingsEffect) {
        when (effect) {
            is SettingsEffect.MusicOn -> backend.setMusicOn(effect.on)
            is SettingsEffect.MusicVolume -> backend.setMusicVolume(effect.step)
            is SettingsEffect.BottomScreen -> backend.setBottomScreen(effect.on)
            is SettingsEffect.LibraryMode -> launch("library mode") { backend.setLibraryMode(effect.on) }
            is SettingsEffect.SteamVisibility -> backend.setSteamFilter(effect.filter, effect.on)
            is SettingsEffect.KeepZip -> launch("keep zip") { backend.setKeepZip(effect.on) }
            is SettingsEffect.Discs -> launch("disc layout") { backend.setDiscLayout(effect.layout) }
            is SettingsEffect.Concurrent -> launch("concurrent downloads") { backend.setConcurrentDownloads(effect.count) }
            is SettingsEffect.SpeedLimit -> launch("speed limit") { backend.setSpeedLimit(effect.kbs) }
            is SettingsEffect.DownloadTree -> launch("download folder") { backend.takeDownloadTree(effect.uri) }
            is SettingsEffect.Folder -> synchronized(jobs) {
                folderJobs[effect.consoleId]?.cancel()
                folderJobs[effect.consoleId] = launch("folder") {
                    delay(FOLDER_SETTLE_MS)
                    try {
                        backend.setFolder(effect.consoleId, effect.folder)
                    } finally {
                        // Written or failed, not stepped on: the page shows the preferences' folder again.
                        if (currentCoroutineContext().isActive) dispatch(SettingsInput.FolderSet(effect.consoleId, effect.folder))
                    }
                }
            }
            is SettingsEffect.Tree -> launch("folder grant") { backend.takeTree(effect.uri, effect.root) }
            is SettingsEffect.Vita3kTree -> launch("Vita3K grant") {
                backend.takeVita3kTree(effect.uri)?.let { dispatch(SettingsInput.Notice(SettingsRow.Vita3k.key, it)) }
            }
            SettingsEffect.Check -> launch("check") { backend.check() }
            is SettingsEffect.Refresh -> backend.refresh(effect.consoleIds)
            is SettingsEffect.PlanRemoval -> launch("removal plan") {
                dispatch(SettingsInput.RemovalPlanned(effect.file, backend.planRemoval(effect.file)))
            }
            is SettingsEffect.Remove -> launch("removal") {
                backend.remove(effect.file)?.let { dispatch(SettingsInput.Notice(SettingsRow.Bios(effect.file).key, it)) }
            }
            is SettingsEffect.Ask -> Unit // the activity's
        }
    }

    private fun launch(what: String, block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$what failed", e)
        }
    }

    companion object {
        private const val TAG = "SettingsController"

        /** A console's folder is written (and its folder scanned) once the choices rest this long. */
        const val FOLDER_SETTLE_MS = 600L
    }
}
