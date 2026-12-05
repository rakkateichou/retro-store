package com.santiifm.milou.ui.screens.details

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.santiifm.milou.core.naming.RomName
import com.santiifm.milou.core.platform.Platform
import com.santiifm.milou.core.install.RemovalPlan
import com.santiifm.milou.core.install.RemovalScope
import com.santiifm.milou.data.library.Cocoon
import com.santiifm.milou.data.library.InstallTargetHint
import com.santiifm.milou.data.library.LibraryLocator
import com.santiifm.milou.data.library.LibraryRemover
import com.santiifm.milou.data.library.RemovalResult
import com.santiifm.milou.data.library.LibraryScanner
import com.santiifm.milou.data.local.entity.DownloadableFileEntity
import com.santiifm.milou.data.local.entity.InstallEntity
import com.santiifm.milou.data.local.entity.LibraryEntryEntity
import com.santiifm.milou.data.local.entity.leafName
import com.santiifm.milou.data.model.DownloadItemModel
import com.santiifm.milou.data.repository.BrowseRepository
import com.santiifm.milou.data.repository.ConsoleRepository
import com.santiifm.milou.data.repository.SettingsRepository
import com.santiifm.milou.data.service.DownloadKey
import com.santiifm.milou.data.service.DownloadService
import com.santiifm.milou.data.service.key
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DetailsUiState(
    val file: DownloadableFileEntity? = null,
    val consoleName: String = "",
    val platform: Platform? = null,
    val inLibrary: List<LibraryEntryEntity> = emptyList(),
    val install: InstallEntity? = null,
    val versions: List<DownloadableFileEntity> = emptyList(),
    /** Every disc of this game (same name apart from the disc), when it has several. */
    val discs: List<DownloadableFileEntity> = emptyList(),
    val targetHint: String = "",
    val libraryRoot: String = "",
    val notFound: Boolean = false,
) {
    /** Remove is offered when the game, or an install of it, is in the library. */
    val removable: Boolean get() = inLibrary.isNotEmpty() || install != null
}

/** Milou r: a removal's confirmation: its [plan], and what became of the last try. */
data class RemovalUi(
    val plan: RemovalPlan,
    val error: String? = null,
    val busy: Boolean = false,
    /** The library changed since the plan was shown: this is the new one. */
    val changed: Boolean = false,
)

@HiltViewModel
class DetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: BrowseRepository,
    private val consoleRepository: ConsoleRepository,
    private val downloadService: DownloadService,
    private val remover: LibraryRemover,
    private val locator: LibraryLocator,
    private val scanner: LibraryScanner,
    private val settings: SettingsRepository,
    private val installHint: InstallTargetHint,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {
    private val id: Long = savedStateHandle.get<Long>("id") ?: -1L

    private val _state = MutableStateFlow(DetailsUiState())
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    private val _removal = MutableStateFlow<RemovalUi?>(null)
    val removal: StateFlow<RemovalUi?> = _removal.asStateFlow()

    /** Cocoon can't be told a game went: the confirmation says so when it is installed. */
    val cocoonInstalled: Boolean by lazy { Cocoon.isInstalled(context) }

    val downloads: StateFlow<Map<DownloadKey, DownloadItemModel>> = downloadService.downloads
        .map { list -> list.associateBy { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    init {
        viewModelScope.launch { scanner.changes.collect { load() } }
    }

    private suspend fun load() {
        val file = repository.file(id) ?: run { _state.value = DetailsUiState(notFound = true); return }
        val platform = locator.platformFor(file.consoleId)
        val versions = repository.versions(file)
        val discs = discsOf(file, versions)
        val root = settings.libraryRoot.first()
        _state.value = DetailsUiState(
            file = file,
            consoleName = consoleRepository.getConsoleById(file.consoleId)?.name ?: file.consoleId,
            platform = platform,
            inLibrary = repository.libraryEntries(file),
            install = repository.install(file),
            versions = versions.filter { it.id != file.id },
            discs = discs,
            targetHint = installHint.of(file, platform, root),
            libraryRoot = root,
        )
    }

    fun download() {
        val file = _state.value.file ?: return
        downloadService.startDownload(file)
    }

    fun downloadAllDiscs() {
        val discs = _state.value.discs
        val inLibrary = _state.value.inLibrary.isNotEmpty()
        discs.forEach { disc ->
            if (disc.id != _state.value.file?.id || !inLibrary) downloadService.startDownload(disc)
        }
    }

    /** Plans the removal of the whole game (every version and disc in the library) and shows it to confirm. */
    fun askRemove() {
        val file = _state.value.file ?: return
        val scope = if (file.title.isNotBlank()) RemovalScope.Title(file.consoleId, file.title)
        else RemovalScope.Install(file.consoleId, file.fileName)
        viewModelScope.launch { _removal.value = RemovalUi(remover.plan(scope)) }
    }

    fun confirmRemove() {
        val current = _removal.value ?: return
        if (current.busy) return
        _removal.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            _removal.value = when (val result = remover.remove(current.plan)) {
                is RemovalResult.Removed, is RemovalResult.Partial -> null
                is RemovalResult.Changed -> RemovalUi(result.plan, changed = true)
                is RemovalResult.Failed -> current.copy(busy = false, error = result.reason)
            }
            load()
        }
    }

    fun dismissRemove() {
        if (_removal.value?.busy != true) _removal.value = null
    }
}

/**
 * The discs of a multi-disc [file] among its [versions], in order. Each disc once, from [file]'s source when it has
 * the disc: a disc and its twin from the console's other source install to the same place ("All 6 discs" for 3).
 */
internal fun discsOf(file: DownloadableFileEntity, versions: List<DownloadableFileEntity>): List<DownloadableFileEntity> {
    val info = RomName.parse(file.leafName)
    if (info.disc <= 0) return emptyList()
    val base = RomName.multiDiscBaseName(info.baseName)
    val all = versions.filter { it.disc > 0 && RomName.multiDiscBaseName(it.name).equals(base, ignoreCase = true) }
    return DownloadKey.oneSourceEach(all, file.contentType).sortedBy { it.disc }
}
