package com.innova.drive.data.toll

import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import java.io.File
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

/** User's saved toll routes ("Ev → İş"), a small JSON file in app storage. Holds no personal data beyond names. */
class TollRouteStore(
    private val file: File,
    private val json: Json,
    private val io: CoroutineDispatcher,
) {
    @Serializable
    internal data class ItemDto(
        val crossingId: String? = null,
        val motorwayId: String? = null,
        val entry: String? = null,
        val exit: String? = null,
    )

    @Serializable
    internal data class RouteDto(val id: String, val name: String, val items: List<ItemDto>)

    private val mutex = Mutex()
    private val state = MutableStateFlow<List<TollSavedRoute>?>(null)

    val routes: Flow<List<TollSavedRoute>> = state.onStart { ensureLoaded() }.filterNotNull()

    suspend fun upsert(route: TollSavedRoute) = update { list ->
        val i = list.indexOfFirst { it.id == route.id }
        if (i >= 0) list.toMutableList().also { it[i] = route } else list + route
    }

    suspend fun delete(id: String) = update { list -> list.filterNot { it.id == id } }

    private suspend fun update(change: (List<TollSavedRoute>) -> List<TollSavedRoute>) {
        mutex.withLock {
            val next = change(loadLocked())
            withContext(io) {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(ListSerializer(RouteDto.serializer()), next.map(::toDto)))
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            }
            state.value = next
        }
    }

    private suspend fun ensureLoaded() {
        if (state.value == null) mutex.withLock { loadLocked() }
    }

    private suspend fun loadLocked(): List<TollSavedRoute> {
        state.value?.let { return it }
        val loaded = withContext(io) {
            runCatching {
                if (!file.exists()) emptyList()
                else json.decodeFromString(ListSerializer(RouteDto.serializer()), file.readText()).mapNotNull(::fromDto)
            }.getOrDefault(emptyList())
        }
        state.value = loaded
        return loaded
    }

    private fun toDto(r: TollSavedRoute) = RouteDto(r.id, r.name, r.items.map { item ->
        when (item) {
            is TollRouteItem.Crossing -> ItemDto(crossingId = item.crossingId)
            is TollRouteItem.Motorway -> ItemDto(motorwayId = item.motorwayId, entry = item.entry, exit = item.exit)
        }
    })

    private fun fromDto(r: RouteDto): TollSavedRoute? {
        val items = r.items.map { i ->
            when {
                i.crossingId != null -> TollRouteItem.Crossing(i.crossingId)
                i.motorwayId != null && i.entry != null && i.exit != null -> TollRouteItem.Motorway(i.motorwayId, i.entry, i.exit)
                else -> return null
            }
        }
        return TollSavedRoute(r.id, r.name, items)
    }
}
