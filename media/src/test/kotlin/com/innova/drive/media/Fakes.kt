package com.innova.drive.media

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.LocalFolder
import com.innova.drive.core.model.LocalMediaItem
import com.innova.drive.core.model.LocalMediaKind
import com.innova.drive.core.model.LocalMediaRepository
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow

internal fun station(id: String, name: String = "Station $id", ok: Boolean = true) = RadioStation(
    id = id,
    name = name,
    streamUrl = "https://stream.example.test/$id",
    homepage = null,
    faviconUrl = "https://img.example.test/$id.png",
    countryCode = "TR",
    language = "turkish",
    tags = listOf("pop", "türkçe"),
    codec = "MP3",
    bitrateKbps = 128,
    lastCheckOk = ok,
)

private val provenance = DataProvenance("test", Instant.EPOCH)

internal class FakeRadioRepository : RadioRepository {
    val byCategory = mutableMapOf<RadioCategory, DataResult<List<RadioStation>>>()
    var searchResult: DataResult<List<RadioStation>> = DataResult.Success(emptyList(), provenance)
    val searches = mutableListOf<String>()
    val played = mutableListOf<RadioStation>()
    val clicks = mutableListOf<String>()
    override val favorites = MutableStateFlow<List<RadioStation>>(emptyList())
    override val recents = MutableStateFlow<List<RadioStation>>(emptyList())

    fun setCategory(category: RadioCategory, list: List<RadioStation>) {
        byCategory[category] = DataResult.Success(list, provenance)
    }

    override suspend fun stations(category: RadioCategory, limit: Int, forceRefresh: Boolean) =
        byCategory[category] ?: DataResult.Error(AppError.NoData)

    override suspend fun search(query: String, limit: Int): DataResult<List<RadioStation>> {
        searches += query
        return searchResult
    }

    override suspend fun setFavorite(station: RadioStation, favorite: Boolean) {
        favorites.value = if (favorite) favorites.value + station else favorites.value - station
    }

    override suspend fun markPlayed(station: RadioStation) { played += station }
    override suspend fun reportClick(stationId: String) { clicks += stationId }

    companion object {
        fun ok(list: List<RadioStation>): DataResult<List<RadioStation>> = DataResult.Success(list, provenance)
    }
}

internal class FakeLocalMediaRepository : LocalMediaRepository {
    override val folders = MutableStateFlow<List<LocalFolder>>(emptyList())
    val itemsByFolder = mutableMapOf<String, DataResult<List<LocalMediaItem>>>()
    val positions = mutableMapOf<String, Long>()

    fun setItems(folder: String, items: List<LocalMediaItem>) {
        itemsByFolder[folder] = DataResult.Success(items, provenance)
    }

    override suspend fun addFolder(treeUri: String): DataResult<LocalFolder> = DataResult.Error(AppError.Unsupported("test"))
    override suspend fun removeFolder(treeUri: String) = Unit
    override suspend fun items(folderUri: String, kind: LocalMediaKind?): DataResult<List<LocalMediaItem>> {
        val r = itemsByFolder[folderUri] ?: return DataResult.Error(AppError.NoData)
        return if (kind == null || r !is DataResult.Success) r else DataResult.Success(r.data.filter { it.kind == kind }, r.provenance)
    }
    override suspend fun rescan(): DataResult<Int> = DataResult.Success(0, provenance)
    override suspend fun savePosition(uri: String, positionMs: Long) { positions[uri] = positionMs }
    override suspend fun lastPosition(uri: String): Long = positions[uri] ?: 0L
    override suspend fun folderOf(itemUri: String): LocalFolder? = folders.value.firstOrNull { itemUri.startsWith(it.uri) }
}

internal fun localItem(folder: String, n: Int, kind: LocalMediaKind = LocalMediaKind.AUDIO) = LocalMediaItem(
    uri = "content://media.test/$folder/$n",
    title = "Track $n",
    artist = "Artist",
    album = "Album",
    durationMs = 180_000,
    kind = kind,
    folderUri = folder,
    mimeType = if (kind == LocalMediaKind.AUDIO) "audio/mpeg" else "video/mp4",
)
