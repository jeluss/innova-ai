package com.innova.drive.data.radio

import android.content.Context
import androidx.room.Room
import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.RadioCategory
import com.innova.drive.core.model.RadioRepository
import com.innova.drive.core.model.RadioStation
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.data.radio.db.FavoriteStationEntity
import com.innova.drive.data.radio.db.RadioDao
import com.innova.drive.data.radio.db.RadioDatabase
import com.innova.drive.data.radio.db.RecentStationEntity
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** Pure Radio Browser → domain mapping and list hygiene. */
object RadioMapper {
    const val HLS_MIME = "application/x-mpegURL"

    /** Prefers an https stream URL (`url_resolved` first); null when the station has no http(s) URL. */
    fun streamUrl(s: RadioBrowserStation): String? {
        val candidates = listOfNotNull(s.urlResolved, s.url).map { it.trim() }
            .filter { it.startsWith("https://", true) || it.startsWith("http://", true) }
        return candidates.firstOrNull { it.startsWith("https://", true) } ?: candidates.firstOrNull()
    }

    fun mimeTypeHint(s: RadioBrowserStation): String? = if (s.hls == 1) HLS_MIME else null

    fun toModel(s: RadioBrowserStation): RadioStation? {
        val url = streamUrl(s) ?: return null
        val name = s.name.trim().ifEmpty { return null }
        return RadioStation(
            id = s.stationUuid,
            name = name,
            streamUrl = url,
            homepage = s.homepage?.trim()?.ifEmpty { null },
            faviconUrl = s.favicon?.trim()?.takeIf { it.startsWith("http", true) },
            countryCode = s.countryCode?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { null },
            language = s.language?.trim()?.ifEmpty { null },
            tags = s.tags.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            codec = s.codec?.trim()?.takeIf { it.isNotEmpty() && !it.equals("UNKNOWN", true) },
            bitrateKbps = s.bitrate?.takeIf { it > 0 },
            lastCheckOk = s.lastCheckOk == 1,
            mimeTypeHint = mimeTypeHint(s),
        )
    }

    /** Only stations whose last check passed; duplicates (same name + stream URL) removed, order kept. */
    fun clean(list: List<RadioBrowserStation>): List<RadioBrowserStation> = list
        .filter { it.lastCheckOk == 1 }
        .filter { streamUrl(it) != null && it.name.isNotBlank() }
        .distinctBy { it.name.trim().lowercase(Locale.ROOT) + "|" + streamUrl(it)!!.lowercase(Locale.ROOT).trimEnd('/') }
        .distinctBy { it.stationUuid }
}

/**
 * Radio from Radio Browser (category lists cached 6 h, 12 h in low-data mode, stale copy ≤ 30 days on failure)
 * plus favorites/recents in Room (offline).
 */
@Singleton
class RadioRepositoryImpl @Inject constructor(
    private val client: RadioBrowserClient,
    private val dao: RadioDao,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : RadioRepository {
    /** Stream container hints seen in API results (until RadioStation carries `mimeTypeHint`). */
    private val hints = ConcurrentHashMap<String, String>()

    fun mimeTypeHint(stationId: String): String? = hints[stationId]

    override suspend fun stations(category: RadioCategory, limit: Int, forceRefresh: Boolean): DataResult<List<RadioStation>> {
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val want = limit.coerceIn(1, 100)
        val fetchCount = (want * 2).coerceAtMost(200)
        return cachedFetch(
            cache = cache,
            key = "radio:v1:${category.name}:$fetchCount",
            serializer = ListSerializer(RadioBrowserStation.serializer()),
            nowMillis = time.nowMillis(),
            ttlMillis = if (lowData) TTL_LOW_DATA_MS else TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { fetchCategory(category, fetchCount) },
            map = { raw -> map(raw, want) },
        )
    }

    private suspend fun fetchCategory(category: RadioCategory, n: Int): List<RadioBrowserStation> = when (category) {
        RadioCategory.POPULAR_TR -> client.popularInCountry("TR", n)
        RadioCategory.TURKISH -> client.byLanguage("turkish", n)
        RadioCategory.FOREIGN -> client.topVoted(n).filter { !it.countryCode.equals("TR", ignoreCase = true) }
        else -> client.byTag(requireNotNull(category.tag), n)
    }

    override suspend fun search(query: String, limit: Int): DataResult<List<RadioStation>> {
        val q = query.trim()
        if (q.length < 2) return DataResult.Success(emptyList(), DataProvenance(SOURCE, Instant.ofEpochMilli(time.nowMillis())))
        val want = limit.coerceIn(1, 100)
        return cachedFetch(
            cache = cache,
            key = "radio:search:v1:${q.lowercase(Locale.ROOT)}:$want",
            serializer = ListSerializer(RadioBrowserStation.serializer()),
            nowMillis = time.nowMillis(),
            ttlMillis = SEARCH_TTL_MS,
            forceRefresh = false,
            sourceName = SOURCE,
            maxStaleMillis = MAX_STALE_MS,
            fetch = { client.searchByName(q, (want * 2).coerceAtMost(200)) },
            map = { raw -> map(raw, want) },
        )
    }

    private fun map(raw: List<RadioBrowserStation>, limit: Int): List<RadioStation> =
        RadioMapper.clean(raw).mapNotNull { dto ->
            RadioMapper.mimeTypeHint(dto)?.let { hints[dto.stationUuid] = it }
            RadioMapper.toModel(dto)
        }.take(limit)

    override val favorites: Flow<List<RadioStation>> = dao.observeFavorites().map { list -> list.map(::fromFavorite) }

    override val recents: Flow<List<RadioStation>> = dao.observeRecents(MAX_RECENTS).map { list -> list.map(::fromRecent) }

    override suspend fun setFavorite(station: RadioStation, favorite: Boolean) {
        if (!favorite) {
            dao.deleteFavorite(station.id)
            return
        }
        val addedAt = dao.favoriteAddedAt(station.id) ?: time.nowMillis()
        dao.saveFavorite(
            FavoriteStationEntity(
                station.id, station.name, station.streamUrl, station.homepage, station.faviconUrl, station.countryCode,
                station.language, station.tags.joinToString(","), station.codec, station.bitrateKbps, station.lastCheckOk,
                hints[station.id], addedAt,
            ),
        )
    }

    override suspend fun markPlayed(station: RadioStation) {
        dao.saveRecent(
            RecentStationEntity(
                station.id, station.name, station.streamUrl, station.homepage, station.faviconUrl, station.countryCode,
                station.language, station.tags.joinToString(","), station.codec, station.bitrateKbps, station.lastCheckOk,
                hints[station.id], time.nowMillis(),
            ),
        )
        dao.trimRecents(MAX_RECENTS)
    }

    /** Best effort; failures are ignored (etiquette signal only). */
    override suspend fun reportClick(stationId: String) {
        if (!UUID.matches(stationId)) return
        try {
            client.click(stationId)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
        }
    }

    private fun fromFavorite(e: FavoriteStationEntity): RadioStation {
        e.mimeTypeHint?.let { hints.putIfAbsent(e.id, it) }
        return RadioStation(e.id, e.name, e.streamUrl, e.homepage, e.faviconUrl, e.countryCode, e.language, splitTags(e.tags), e.codec, e.bitrateKbps, e.lastCheckOk, mimeTypeHint = e.mimeTypeHint)
    }

    private fun fromRecent(e: RecentStationEntity): RadioStation {
        e.mimeTypeHint?.let { hints.putIfAbsent(e.id, it) }
        return RadioStation(e.id, e.name, e.streamUrl, e.homepage, e.faviconUrl, e.countryCode, e.language, splitTags(e.tags), e.codec, e.bitrateKbps, e.lastCheckOk, mimeTypeHint = e.mimeTypeHint)
    }

    private fun splitTags(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val SOURCE = "Radio Browser"
        const val TTL_MS = 6 * 60 * 60_000L
        const val TTL_LOW_DATA_MS = 12 * 60 * 60_000L
        const val SEARCH_TTL_MS = 30 * 60_000L
        const val MAX_STALE_MS = 30L * 24 * 60 * 60_000L
        const val MAX_RECENTS = 30
        private val UUID = Regex("^[0-9a-fA-F-]{36}$")
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RadioModule {
    @Binds @Singleton abstract fun radioRepository(impl: RadioRepositoryImpl): RadioRepository

    companion object {
        @Provides @Singleton
        fun database(@ApplicationContext context: Context): RadioDatabase =
            Room.databaseBuilder(context, RadioDatabase::class.java, RadioDatabase.NAME).build()

        @Provides fun radioDao(db: RadioDatabase): RadioDao = db.radioDao()

        @Provides @Singleton
        fun radioBrowserClient(okHttp: OkHttpClient, json: Json, cache: CacheStore, time: TimeSource): RadioBrowserClient =
            RadioBrowserClient(okHttp, json, cache, DnsRadioServerDiscovery(), time::nowMillis)
    }
}
