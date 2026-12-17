package com.innova.drive.data.traffic

import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * For the in-app map (MapLibre): on requests to api.tomtom.com adds the key — as `TomTom-Api-Key` header and as the
 * documented `key` query parameter (Assets/Map Display/Traffic tiles accept the parameter; the header alone is not
 * accepted everywhere). The key is added here, after MapLibre, so it never appears in style JSON we build or in our
 * logs (the redacting logger strips `key=`). Classifies the request for [TomTomQuota] and answers locally with
 * HTTP 429 once the monthly budget is used up. No key → local 401. [reloadKey] runs before every map style load.
 */
class TomTomMapInterceptor(
    private val secrets: SecretStore,
    private val quota: TomTomQuota,
) : Interceptor {
    @Volatile private var cachedKey: String? = null

    /** Refreshes the key from SecretStore (the map screen calls this before it loads a style). */
    suspend fun reloadKey(): Boolean {
        cachedKey = secrets.get(SecretKey.TOMTOM_API_KEY)?.trim()?.ifEmpty { null }
        return cachedKey != null
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != HOST) return chain.proceed(request)
        val key = cachedKey ?: return local(chain, 401)
        val product = productOf(request.url.encodedPath) ?: return local(chain, 403)
        if (!quota.tryAcquire(product)) return local(chain, 429)
        val url = request.url.newBuilder().setQueryParameter("key", key).build()
        return try {
            chain.proceed(request.newBuilder().url(url).header("TomTom-Api-Key", key).build())
        } catch (e: java.io.IOException) {
            // Never reached TomTom (offline / tunnel): not a billable request.
            quota.refund(product)
            throw e
        }
    }

    private fun local(chain: Interceptor.Chain, code: Int): Response = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("INNOVA")
        .body("".toResponseBody(null))
        .build()

    companion object {
        const val HOST = "api.tomtom.com"

        /**
         * Only the Orbis map endpoints a map style uses; anything else (routing, search) is refused locally here.
         * Vector tiles come as `/maps/orbis/map-display/tile/…` (v1, used by Assets styles) or
         * `/maps/orbis/display/vector/tile/…` (v2).
         */
        fun productOf(path: String): TomTomProduct? = when {
            (path.startsWith("/maps/orbis/map-display/") || path.startsWith("/maps/orbis/display/")) && path.contains("/tile/") ->
                TomTomProduct.MAP_VECTOR_TILES
            path.startsWith("/maps/orbis/traffic/") && path.contains("tile") -> TomTomProduct.TRAFFIC_TILES
            path.startsWith("/maps/orbis/traffic/") -> TomTomProduct.TRAFFIC_INCIDENTS
            path.startsWith("/maps/orbis/assets/") || path.startsWith("/maps/orbis/display/") ||
                path.startsWith("/maps/orbis/map-display/") || path.startsWith("/maps/orbis/copyrights") -> TomTomProduct.MAP_ASSETS
            else -> null
        }
    }
}

/** Thrown before any request when the TomTom key is missing (mapped to AppError.MissingApiKey). */
class MissingKeyException : IOException("TomTom key missing")
