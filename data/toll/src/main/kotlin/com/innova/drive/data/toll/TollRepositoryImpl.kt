package com.innova.drive.data.toll

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.SettingsRepository
import com.innova.drive.core.model.TollEstimate
import com.innova.drive.core.model.TollMotorway
import com.innova.drive.core.model.TollRepository
import com.innova.drive.core.model.TollRouteItem
import com.innova.drive.core.model.TollSavedRoute
import com.innova.drive.core.model.TollTariff
import com.innova.drive.core.model.TollTariffInfo
import com.innova.drive.core.model.TollTariffSource
import com.innova.drive.core.model.TollTimeBand
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.cachedFetch
import com.innova.drive.core.network.retryTransient
import java.io.InputStream
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Opens the bundled `toll_tariffs.json` (Android assets in the app, a file in unit tests). */
fun interface TollAssetSource {
    fun open(): InputStream
}

/**
 * Toll tariffs from the bundled official table (KGM PDFs parsed at build time), with a runtime refresh of the Avrasya
 * Tüneli price from the operator (TTL 24 h, 72 h in low-data mode; last good value up to 180 days; otherwise the bundled
 * value, returned inside `DataResult.Error.cached` so the UI can mark it as not refreshed).
 */
@Singleton
class TollRepositoryImpl @Inject constructor(
    private val asset: TollAssetSource,
    private val avrasya: AvrasyaClient,
    private val kgmIndex: KgmTariffIndexClient,
    private val routes: TollRouteStore,
    private val cache: CacheStore,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : TollRepository {

    private val tableMutex = Mutex()
    private var table: TollTable? = null

    private suspend fun table(): TollTable = tableMutex.withLock {
        table ?: withContext(Dispatchers.IO) {
            asset.open().use { TollTableParser.parse(it.readBytes().decodeToString()) }
        }.also { table = it }
    }

    /** Loads the table; a corrupt or missing asset is a Parse error, never a crash. */
    private suspend fun <T> withTable(block: suspend (TollTable) -> DataResult<T>): DataResult<T> {
        val t = try {
            table()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Throwable) {
            return DataResult.Error(AppError.Parse("toll table: ${e.message}"))
        }
        return block(t)
    }

    private fun bundled(t: TollTable) = DataProvenance(
        sourceName = SOURCE_NAME,
        fetchedAt = t.retrievedOn.atStartOfDay(ZONE).toInstant(),
        fromCache = true,
    )

    override suspend fun crossings(forceRefresh: Boolean): DataResult<List<TollTariff>> = withTable { t ->
        val lowData = runCatching { settings.settings.first().lowDataMode }.getOrDefault(false)
        val result = cachedFetch(
            cache = cache,
            key = AVRASYA_CACHE_KEY,
            serializer = ListSerializer(AvrasyaBand.serializer()),
            nowMillis = time.nowMillis(),
            ttlMillis = if (lowData) AVRASYA_TTL_LOW_DATA_MS else AVRASYA_TTL_MS,
            forceRefresh = forceRefresh,
            sourceName = SOURCE_NAME,
            maxStaleMillis = AVRASYA_MAX_STALE_MS,
            fetch = { retryTransient(maxAttempts = 2) { avrasya.fetch() } },
            map = { bands -> withAvrasya(t.crossings, bands) },
        )
        when (result) {
            is DataResult.Success -> result
            is DataResult.Error -> if (result.cached != null) result else DataResult.Error(result.error, t.crossings, bundled(t))
        }
    }

    private fun withAvrasya(crossings: List<TollTariff>, bands: List<AvrasyaBand>): List<TollTariff> {
        val timeBands = bands.map { TollTimeBand(LocalTime.parse(it.from), LocalTime.parse(it.to), AvrasyaClient.kurusToTry(it.kurus)) }
        val day = timeBands.firstOrNull { it.contains(NOON) } ?: error("no daytime band")
        return crossings.map { c ->
            if (c.id == AVRASYA_ID) c.copy(class1PriceTry = day.class1PriceTry, timeBands = timeBands, sourceUrl = AvrasyaClient.PAGE_URL) else c
        }
    }

    override suspend fun motorways(): DataResult<List<TollMotorway>> =
        withTable { t -> DataResult.Success(t.motorways.map { it.info }, bundled(t)) }

    override suspend fun entries(motorwayId: String): DataResult<List<String>> = withTable { t ->
        t.motorway(motorwayId)?.let { DataResult.Success(it.entries, bundled(t)) } ?: DataResult.Error(AppError.NoData)
    }

    override suspend fun exits(motorwayId: String, entry: String): DataResult<List<TollTariff>> = withTable { t ->
        val exits = t.motorway(motorwayId)?.exits(entry).orEmpty()
        if (exits.isEmpty()) DataResult.Error(AppError.NoData) else DataResult.Success(exits, bundled(t))
    }

    override suspend fun fare(motorwayId: String, entry: String, exit: String): DataResult<TollTariff> = withTable { t ->
        t.motorway(motorwayId)?.fare(entry, exit)?.let { DataResult.Success(it, bundled(t)) } ?: DataResult.Error(AppError.NoData)
    }

    override suspend fun estimate(items: List<TollRouteItem>, at: LocalTime?): DataResult<TollEstimate> = withTable { t ->
        if (items.isEmpty()) return@withTable DataResult.Error(AppError.NoData)
        // Crossings with the refreshed Avrasya price when available (cached / bundled otherwise).
        val crossingsResult = crossings()
        val crossings = when (crossingsResult) {
            is DataResult.Success -> crossingsResult.data
            is DataResult.Error -> crossingsResult.cached ?: t.crossings
        }.associateBy { it.id }
        val estimate = TollCalculator.estimate(items, { item ->
            when (item) {
                is TollRouteItem.Crossing -> crossings[item.crossingId]
                is TollRouteItem.Motorway -> t.motorway(item.motorwayId)?.fare(item.entry, item.exit)
            }
        }, at)
        if (estimate.lines.isEmpty()) return@withTable DataResult.Error(AppError.NoData)
        val provenance = (crossingsResult as? DataResult.Success)?.provenance ?: bundled(t)
        DataResult.Success(estimate, provenance)
    }

    override val savedRoutes: Flow<List<TollSavedRoute>> = routes.routes

    override suspend fun saveRoute(route: TollSavedRoute) = routes.upsert(route)

    override suspend fun deleteRoute(id: String) = routes.delete(id)

    override suspend fun tariffInfo(): DataResult<TollTariffInfo> = withTable { t ->
        val sources = t.crossings.map { TollTariffSource(it.route, it.sourceUrl, it.effectiveDate) } +
            t.motorways.map { TollTariffSource(it.info.name, it.info.sourceUrl, it.info.effectiveDate) }
        val latest = (t.crossings.mapNotNull { it.effectiveDate } + t.motorways.map { it.info.effectiveDate }).maxOrNull()
        DataResult.Success(TollTariffInfo(latest, t.retrievedOn, sources), bundled(t))
    }

    override suspend fun checkPublishedTariffs(): DataResult<Boolean> = withTable { t ->
        val bundledPaths = (t.crossings.map { it.sourceUrl } + t.motorways.map { it.info.sourceUrl })
            .mapNotNull { it.toHttpUrlOrNull() }.filter { it.encodedPath.endsWith(".pdf") }.map { it.encodedPath }.toSet()
        cachedFetch(
            cache = cache,
            key = INDEX_CACHE_KEY,
            serializer = ListSerializer(String.serializer()),
            nowMillis = time.nowMillis(),
            ttlMillis = INDEX_TTL_MS,
            forceRefresh = false,
            sourceName = INDEX_SOURCE_NAME,
            fetch = { retryTransient(maxAttempts = 2) { kgmIndex.documentUrls() } },
            map = { urls -> urls.mapNotNull { it.toHttpUrlOrNull()?.encodedPath }.toSet() != bundledPaths },
        )
    }

    companion object {
        const val AVRASYA_ID = "avrasya"
        const val SOURCE_NAME = "KGM · Avrasya Tüneli"
        const val INDEX_SOURCE_NAME = "KGM"
        const val AVRASYA_CACHE_KEY = "toll:avrasya:v1"
        const val INDEX_CACHE_KEY = "toll:kgm-index:v1"
        const val AVRASYA_TTL_MS = 24 * 60 * 60_000L
        const val AVRASYA_TTL_LOW_DATA_MS = 72 * 60 * 60_000L
        const val AVRASYA_MAX_STALE_MS = 180L * 24 * 60 * 60_000L
        const val INDEX_TTL_MS = 7L * 24 * 60 * 60_000L
        private val NOON: LocalTime = LocalTime.NOON
        private val ZONE: ZoneId = ZoneId.of("Europe/Istanbul")
    }
}
