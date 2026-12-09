package com.innova.drive.data.traffic

import com.innova.drive.core.model.FavoriteKind
import com.innova.drive.core.model.FavoriteLocation
import com.innova.drive.core.model.FavoriteLocationRepository
import com.innova.drive.core.model.GeoPoint
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Ev / İş places for the keyless traffic shortcuts, stored as a small JSON file in the app's private files
 * directory (never in the network cache, never logged). One entry per [FavoriteKind]. A corrupt or missing file
 * reads as "no favourites" instead of failing.
 */
class FavoriteLocationStore(
    private val file: File,
    private val json: Json,
    private val io: CoroutineDispatcher,
) : FavoriteLocationRepository {

    @Serializable
    internal data class Stored(val kind: String, val lat: Double, val lon: Double, val address: String? = null)

    private val serializer = ListSerializer(Stored.serializer())
    private val mutex = Mutex()
    private val state = MutableStateFlow<List<FavoriteLocation>?>(null)

    override val favorites: Flow<List<FavoriteLocation>> =
        state.onStart { ensureLoaded() }.filterNotNull()

    override suspend fun save(kind: FavoriteKind, location: GeoPoint, address: String?) = mutate { current ->
        current.filterNot { it.kind == kind } + FavoriteLocation(
            id = kind.ordinal.toLong(),
            kind = kind,
            label = kind.name,
            location = location,
            address = address?.trim()?.take(MAX_ADDRESS)?.ifEmpty { null },
        )
    }

    override suspend fun remove(kind: FavoriteKind) = mutate { current -> current.filterNot { it.kind == kind } }

    private suspend fun ensureLoaded() {
        if (state.value != null) return
        mutex.withLock { if (state.value == null) state.value = read() }
    }

    private suspend fun mutate(transform: (List<FavoriteLocation>) -> List<FavoriteLocation>) {
        mutex.withLock {
            val current = state.value ?: read()
            val next = transform(current).sortedBy { it.kind.ordinal }
            write(next)
            state.value = next
        }
    }

    private suspend fun read(): List<FavoriteLocation> = withContext(io) {
        if (!file.isFile) return@withContext emptyList()
        runCatching { json.decodeFromString(serializer, file.readText()) }
            .getOrDefault(emptyList())
            .mapNotNull { s ->
                val kind = FavoriteKind.entries.firstOrNull { it.name == s.kind } ?: return@mapNotNull null
                val point = runCatching { GeoPoint(s.lat, s.lon) }.getOrNull() ?: return@mapNotNull null
                FavoriteLocation(kind.ordinal.toLong(), kind, kind.name, point, s.address)
            }
            .distinctBy { it.kind }
            .sortedBy { it.kind.ordinal }
    }

    private suspend fun write(list: List<FavoriteLocation>) = withContext(io) {
        val payload = json.encodeToString(serializer, list.map { Stored(it.kind.name, it.location.latitude, it.location.longitude, it.address) })
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(payload)
        if (!tmp.renameTo(file)) {
            // renameTo can fail across some file systems; fall back to a direct write.
            file.writeText(payload)
            tmp.delete()
        }
        if (!file.isFile) throw IOException("favourites not written")
    }

    companion object {
        const val FILE_NAME = "innova-favorites.json"
        const val MAX_ADDRESS = 120
    }
}
