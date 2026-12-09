package com.innova.drive.ui.phone.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.Playlist
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.TvRepository
import com.innova.drive.ui.phone.common.safeCall
import com.innova.drive.ui.phone.common.safeRun
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Result of an action, shown once as a banner. */
sealed interface SourceMessage {
    data class PlaylistImported(val name: String, val channels: Int) : SourceMessage
    data class PlaylistRefreshed(val name: String, val channels: Int) : SourceMessage
    data class EpgRefreshed(val programs: Int) : SourceMessage
    data class PlaylistDeleted(val name: String) : SourceMessage
    data class FolderAdded(val name: String, val items: Int) : SourceMessage
    data class FolderRemoved(val name: String) : SourceMessage
    data class Rescanned(val items: Int) : SourceMessage
    data class FavoriteRemoved(val name: String) : SourceMessage
    data class Failed(val error: AppError) : SourceMessage
}

/** Validation of the "M3U adresi ekle" form. */
enum class PlaylistFormError { NAME_EMPTY, URL_INVALID, EPG_INVALID }

object PlaylistForm {
    fun isHttpUrl(s: String): Boolean {
        val v = s.trim()
        if (!(v.startsWith("http://", true) || v.startsWith("https://", true))) return false
        return runCatching { URI(v).host?.isNotBlank() == true }.getOrDefault(false)
    }

    fun validate(name: String, url: String, epg: String): Set<PlaylistFormError> = buildSet {
        if (name.isBlank()) add(PlaylistFormError.NAME_EMPTY)
        if (!isHttpUrl(url)) add(PlaylistFormError.URL_INVALID)
        if (epg.isNotBlank() && !isHttpUrl(epg)) add(PlaylistFormError.EPG_INVALID)
    }
}

data class MediaSourcesUiState(
    val playlists: List<Playlist>? = null,
    val folders: List<LocalFolder>? = null,
    val favorites: List<RadioStation>? = null,
    /** Keys of running actions: "import", "rescan", "playlist:<id>", "epg:<id>", "folder:add", "folder:<uri>". */
    val busy: Set<String> = emptySet(),
    val message: SourceMessage? = null,
    /** Built-in "Türkiye ücretsiz kanallar" shown (null until known). */
    val defaultSourceEnabled: Boolean? = null,
)

@HiltViewModel
class MediaSourcesViewModel @Inject constructor(
    private val tv: TvRepository,
    private val local: LocalMediaRepository,
    private val radio: RadioRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(MediaSourcesUiState())

    val state: StateFlow<MediaSourcesUiState> = combine(
        ui,
        tv.playlists.catch { emit(emptyList()) },
        local.folders.catch { emit(emptyList()) },
        radio.favorites.catch { emit(emptyList()) },
        tv.defaultSourceEnabled.catch { emit(false) },
    ) { u, p, f, r, d -> u.copy(playlists = p, folders = f, favorites = r, defaultSourceEnabled = d) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaSourcesUiState())

    /** Shows (downloads) or hides (removes) the built-in free-to-air list. */
    fun setDefaultSource(enabled: Boolean) {
        busy(KEY_DEFAULT, true)
        viewModelScope.launch {
            val error = try {
                tv.setDefaultSourceEnabled(enabled)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                AppError.Unknown(t.javaClass.simpleName)
            }
            if (error != null) message(SourceMessage.Failed(error))
            busy(KEY_DEFAULT, false)
        }
    }

    private fun busy(key: String, on: Boolean) = ui.update { it.copy(busy = if (on) it.busy + key else it.busy - key) }
    private fun message(m: SourceMessage) = ui.update { it.copy(message = m) }

    fun messageShown() = ui.update { it.copy(message = null) }

    /** Import by http(s) URL. Returns validation errors without touching the repository when invalid. */
    fun importUrl(name: String, url: String, epgUrl: String): Set<PlaylistFormError> {
        val errors = PlaylistForm.validate(name, url, epgUrl)
        if (errors.isNotEmpty()) return errors
        runImport(name.trim(), url.trim(), epgUrl.trim().ifBlank { null })
        return emptySet()
    }

    /** Import a file picked with SAF (`content://`). */
    fun importFile(name: String, uri: String, epgUrl: String? = null) = runImport(name.ifBlank { uri.substringAfterLast('/') }, uri, epgUrl)

    private fun runImport(name: String, uri: String, epgUrl: String?) {
        busy(KEY_IMPORT, true)
        viewModelScope.launch {
            when (val r = safeCall { tv.importPlaylist(name, uri, epgUrl) }) {
                is DataResult.Success -> message(SourceMessage.PlaylistImported(r.data.name, r.data.channelCount))
                is DataResult.Error -> message(SourceMessage.Failed(r.error))
            }
            busy(KEY_IMPORT, false)
        }
    }

    fun refreshPlaylist(p: Playlist) {
        val key = "playlist:${p.id}"
        busy(key, true)
        viewModelScope.launch {
            when (val r = safeCall { tv.refreshPlaylist(p.id) }) {
                is DataResult.Success -> message(SourceMessage.PlaylistRefreshed(r.data.name, r.data.channelCount))
                is DataResult.Error -> message(SourceMessage.Failed(r.error))
            }
            busy(key, false)
        }
    }

    fun refreshEpg(p: Playlist) {
        val key = "epg:${p.id}"
        busy(key, true)
        viewModelScope.launch {
            when (val r = safeCall { tv.refreshEpg(p.id) }) {
                is DataResult.Success -> message(SourceMessage.EpgRefreshed(r.data))
                is DataResult.Error -> message(SourceMessage.Failed(r.error))
            }
            busy(key, false)
        }
    }

    fun deletePlaylist(p: Playlist) {
        viewModelScope.launch {
            if (safeRun { tv.deletePlaylist(p.id) }) {
                message(SourceMessage.PlaylistDeleted(p.name))
            } else {
                message(SourceMessage.Failed(AppError.Unknown(null)))
            }
        }
    }

    fun addFolder(treeUri: String) {
        busy(KEY_FOLDER_ADD, true)
        viewModelScope.launch {
            when (val r = safeCall { local.addFolder(treeUri) }) {
                is DataResult.Success -> message(SourceMessage.FolderAdded(r.data.name, r.data.itemCount))
                is DataResult.Error -> message(SourceMessage.Failed(r.error))
            }
            busy(KEY_FOLDER_ADD, false)
        }
    }

    fun removeFolder(folder: LocalFolder) {
        viewModelScope.launch {
            if (safeRun { local.removeFolder(folder.uri) }) {
                message(SourceMessage.FolderRemoved(folder.name))
            } else {
                message(SourceMessage.Failed(AppError.Unknown(null)))
            }
        }
    }

    fun rescan() {
        busy(KEY_RESCAN, true)
        viewModelScope.launch {
            when (val r = safeCall { local.rescan() }) {
                is DataResult.Success -> message(SourceMessage.Rescanned(r.data))
                is DataResult.Error -> message(SourceMessage.Failed(r.error))
            }
            busy(KEY_RESCAN, false)
        }
    }

    fun removeFavorite(station: RadioStation) {
        viewModelScope.launch {
            if (safeRun { radio.setFavorite(station, false) }) {
                message(SourceMessage.FavoriteRemoved(station.name))
            } else {
                message(SourceMessage.Failed(AppError.Unknown(null)))
            }
        }
    }

    companion object {
        const val KEY_IMPORT = "import"
        const val KEY_RESCAN = "rescan"
        const val KEY_FOLDER_ADD = "folder:add"
        const val KEY_DEFAULT = "default"
    }
}
