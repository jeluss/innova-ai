package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.NavigationRepository
import com.innova.drive.core.model.QuotaStatus
import com.innova.drive.core.model.RoutePlan
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.toAppError
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Routes from TomTom Orbis Routing API v3 ([TomTomRoutingClient]) with the user's key from [SecretStore].
 *
 * Quota safety: one budget unit per calculation ([TomTomQuota], ROUTING); identical requests (same rounded origin and
 * destination) while one is in flight share it; the same request within [REUSE_MS] reuses the last plan instead of a new
 * call. Rerouting frequency is limited by the navigation session, not here. Routes are not cached beyond that (live
 * traffic changes; TomTom's terms restrict caching).
 */
@Singleton
class NavigationRepositoryImpl @Inject constructor(
    private val client: TomTomRoutingClient,
    private val secrets: SecretStore,
    private val quota: TomTomQuota,
    private val time: TimeSource,
) : NavigationRepository {

    private val mutex = Mutex()
    private val inFlight = HashMap<String, CompletableDeferred<DataResult<RoutePlan>>>()
    private var last: Pair<String, RoutePlan>? = null

    private fun keyOf(r: RouteRequest): String = String.format(
        Locale.US, "%.4f,%.4f>%.5f,%.5f/%d",
        r.origin.latitude, r.origin.longitude, r.destination.latitude, r.destination.longitude, r.alternatives,
    )

    override suspend fun calculate(request: RouteRequest): DataResult<RoutePlan> {
        val apiKey = secrets.get(SecretKey.TOMTOM_API_KEY)?.trim()?.ifEmpty { null }
            ?: return DataResult.Error(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC))
        val k = keyOf(request)
        val now = time.nowMillis()
        val (deferred, owner) = mutex.withLock {
            last?.takeIf { it.first == k && now - it.second.calculatedAt.toEpochMilli() < REUSE_MS }?.let {
                return DataResult.Success(it.second, DataProvenance(SOURCE, it.second.calculatedAt, fromCache = true))
            }
            inFlight[k]?.let { return@withLock it to false }
            CompletableDeferred<DataResult<RoutePlan>>().also { inFlight[k] = it } to true
        }
        if (!owner) return deferred.await()
        val result = try {
            fetch(request, apiKey)
        } catch (c: CancellationException) {
            mutex.withLock { inFlight.remove(k) }
            deferred.complete(DataResult.Error(AppError.Unknown("cancelled")))
            throw c
        }
        mutex.withLock {
            inFlight.remove(k)
            if (result is DataResult.Success) last = k to result.data
        }
        deferred.complete(result)
        return result
    }

    private suspend fun fetch(request: RouteRequest, apiKey: String): DataResult<RoutePlan> {
        if (!quota.tryAcquire(TomTomProduct.ROUTING)) return DataResult.Error(AppError.RateLimited(null))
        return try {
            val routes = client.calculate(request, apiKey)
            val at = Instant.ofEpochMilli(time.nowMillis())
            DataResult.Success(RoutePlan(request, routes, at), DataProvenance(SOURCE, at))
        } catch (c: CancellationException) {
            throw c
        } catch (e: HttpStatusException) {
            DataResult.Error(
                when (e.code) {
                    401, 403 -> AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC)
                    // TomTom answers 400 with NO_ROUTE_FOUND / MAP_MATCHING_FAILURE; shown as "rota bulunamadı".
                    400 -> AppError.NoData
                    else -> e.toAppError()
                },
            )
        } catch (e: java.io.IOException) {
            // No HTTP response (offline / timeout): TomTom didn't count it either.
            quota.refund(TomTomProduct.ROUTING)
            DataResult.Error(e.toAppError())
        } catch (t: Throwable) {
            DataResult.Error(t.toAppError())
        }
    }

    override suspend fun quota(): List<QuotaStatus> = quota.status()

    companion object {
        const val SOURCE = "TomTom Routing"
        const val REUSE_MS = 20_000L
    }
}
