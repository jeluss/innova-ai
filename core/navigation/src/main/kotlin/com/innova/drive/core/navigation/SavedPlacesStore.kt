package com.innova.drive.core.navigation

import android.content.Context
import com.innova.drive.core.model.AppSettings
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SavedPlace
import com.innova.drive.core.model.SavedPlacesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The user's routing preferences (Ayarlar › Navigasyon) applied to a request. Pure. */
fun RouteRequest.withPreferences(s: AppSettings): RouteRequest = copy(avoids = s.navAvoids, routeType = s.navRouteType)

/** Saved navigation places in an app-private JSON file (max [MAX]); names are the user's own. */
@Singleton
class SavedPlacesStore internal constructor(private val file: File) : SavedPlacesRepository {
    @Inject constructor(@ApplicationContext context: Context) : this(File(context.filesDir, "innova-nav-saved.json"))

    @Serializable
    private data class Item(val id: Long, val name: String, val lat: Double, val lon: Double, val address: String? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Item.serializer())
    private val lock = Mutex()
    private val _places = MutableStateFlow(load())
    override val places: StateFlow<List<SavedPlace>> = _places.asStateFlow()

    private fun load(): List<SavedPlace> = runCatching {
        if (!file.exists()) emptyList() else json.decodeFromString(serializer, file.readText()).mapNotNull { i ->
            runCatching { SavedPlace(i.id, i.name, GeoPoint(i.lat, i.lon), i.address) }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private suspend fun persist(list: List<SavedPlace>) {
        _places.value = list
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(serializer, list.map { Item(it.id, it.name, it.location.latitude, it.location.longitude, it.address) }))
                tmp.renameTo(file)
            }
        }
    }

    override suspend fun add(name: String, location: GeoPoint, address: String?): SavedPlace = lock.withLock {
        val clean = name.trim().take(MAX_NAME).ifEmpty { address?.substringBefore(',')?.trim()?.take(MAX_NAME) ?: "Kayıtlı yer" }
        // The same spot again (within 30 m) is renamed instead of duplicated.
        val existing = _places.value.firstOrNull { it.location.distanceTo(location) < 30.0 }
        val place = existing?.copy(name = clean, address = address ?: existing.address)
            ?: SavedPlace((_places.value.maxOfOrNull { it.id } ?: 0L) + 1, clean, location, address)
        val list = (listOf(place) + _places.value.filterNot { it.id == place.id }).take(MAX)
        persist(list)
        place
    }

    override suspend fun rename(id: Long, name: String) = lock.withLock {
        val n = name.trim().take(MAX_NAME)
        if (n.isEmpty()) return@withLock
        persist(_places.value.map { if (it.id == id) it.copy(name = n) else it })
    }

    override suspend fun remove(id: Long) = lock.withLock {
        persist(_places.value.filterNot { it.id == id })
    }

    companion object {
        const val MAX = 30
        const val MAX_NAME = 40
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SavedPlacesModule {
    @Binds @Singleton abstract fun savedPlaces(impl: SavedPlacesStore): SavedPlacesRepository
}
