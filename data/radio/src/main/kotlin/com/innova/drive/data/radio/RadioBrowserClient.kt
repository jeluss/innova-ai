package com.innova.drive.data.radio

import com.innova.drive.core.common.Backoff
import com.innova.drive.core.network.CacheStore
import com.innova.drive.core.network.HttpStatusException
import com.innova.drive.core.network.fetchJson
import com.innova.drive.core.network.isTransient
import java.net.InetAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Radio Browser station as returned by `/json/stations/...` (only fields we use). */
@Serializable
data class RadioBrowserStation(
    @SerialName("stationuuid") val stationUuid: String,
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String? = null,
    val homepage: String? = null,
    val favicon: String? = null,
    val tags: String? = null,
    @SerialName("countrycode") val countryCode: String? = null,
    val language: String? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
    val hls: Int? = null,
    @SerialName("lastcheckok") val lastCheckOk: Int? = null,
    @SerialName("clickcount") val clickCount: Int? = null,
    val votes: Int? = null,
)

@Serializable
data class RadioBrowserServer(val name: String, val ip: String? = null)

/** Finds Radio Browser API host names. */
fun interface RadioServerDiscovery {
    /** Host names (e.g. "de1.api.radio-browser.info"); empty when discovery fails. */
    suspend fun discover(): List<String>
}

/** Official discovery: resolve `all.api.radio-browser.info` and reverse-resolve each address to its host name. */
class DnsRadioServerDiscovery : RadioServerDiscovery {
    override suspend fun discover(): List<String> = withContext(Dispatchers.IO) {
        withTimeoutOrNull(5_000) {
            runCatching {
                InetAddress.getAllByName("all.api.radio-browser.info")
                    .map { it.canonicalHostName }
                    .filter { it.endsWith(".api.radio-browser.info") }
                    .distinct()
            }.getOrDefault(emptyList())
        } ?: emptyList()
    }
}

data class RadioBrowserConfig(
    /** Used when neither DNS discovery nor a cached server list is available (docs/API_RESEARCH.md §3). */
    val bootstrapHosts: List<String> = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info"),
    /** Builds the base URL of a host. Tests point this at MockWebServer. */
    val baseUrlFor: (String) -> HttpUrl = { host -> HttpUrl.Builder().scheme("https").host(host).build() },
    val serverListTtlMs: Long = 24 * 60 * 60_000L,
)

/**
 * Radio Browser client with server discovery and failover: hosts are tried in order (last host that worked
 * first); transient failures (timeouts, 5xx, 429, HTML error pages) move on to the next host, other HTTP errors
 * are returned immediately.
 */
class RadioBrowserClient(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val cache: CacheStore,
    private val discovery: RadioServerDiscovery,
    private val nowMillis: () -> Long,
    private val config: RadioBrowserConfig = RadioBrowserConfig(),
    private val backoff: Backoff = Backoff(500, 4_000),
) {
    @Volatile private var preferred: String? = null

    suspend fun popularInCountry(countryCode: String, limit: Int) = stations(
        listOf("json", "stations", "bycountrycodeexact", countryCode),
        "order" to "clickcount", "reverse" to "true", "hidebroken" to "true", "limit" to limit.toString(),
    )

    suspend fun byLanguage(language: String, limit: Int) = stations(
        listOf("json", "stations", "search"),
        "language" to language, "order" to "clickcount", "reverse" to "true", "hidebroken" to "true", "limit" to limit.toString(),
    )

    suspend fun topVoted(limit: Int) = stations(listOf("json", "stations", "topvote", limit.toString()), "hidebroken" to "true")

    suspend fun byTag(tag: String, limit: Int) = stations(
        listOf("json", "stations", "search"),
        "tag" to tag, "tagExact" to "true", "order" to "clickcount", "reverse" to "true", "hidebroken" to "true", "limit" to limit.toString(),
    )

    suspend fun searchByName(name: String, limit: Int) = stations(
        listOf("json", "stations", "search"),
        "name" to name, "hidebroken" to "true", "order" to "clickcount", "reverse" to "true", "limit" to limit.toString(),
    )

    /** Click report (`/json/url/{uuid}`), Radio Browser's popularity signal. */
    suspend fun click(stationUuid: String) {
        get(listOf("json", "url", stationUuid), emptyList(), ClickResponse.serializer())
    }

    @Serializable
    data class ClickResponse(val ok: Boolean? = null)

    private suspend fun stations(path: List<String>, vararg params: Pair<String, String>): List<RadioBrowserStation> =
        get(path, params.toList(), ListSerializer(RadioBrowserStation.serializer()))

    private suspend fun <T> get(path: List<String>, params: List<Pair<String, String>>, deserializer: DeserializationStrategy<T>): T {
        val hosts = hosts()
        var last: Exception? = null
        for ((i, host) in hosts.withIndex()) {
            try {
                val result = request(host, path, params, deserializer)
                preferred = host
                return result
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                last = e
                if (!e.isTransient() && e !is kotlinx.serialization.SerializationException) throw e
                if (e is HttpStatusException && e.code == 429) delay(backoff.delayFor(i))
            }
        }
        throw last ?: IllegalStateException("no Radio Browser host")
    }

    private suspend fun <T> request(host: String, path: List<String>, params: List<Pair<String, String>>, d: DeserializationStrategy<T>): T {
        val b = config.baseUrlFor(host).newBuilder()
        path.forEach { b.addPathSegment(it) }
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return okHttp.fetchJson(Request.Builder().url(b.build()).header("Accept", "application/json").build(), json, d)
    }

    /** Ordered candidate hosts: last good, cached `/json/servers` list (refreshed daily), DNS discovery, bootstrap list. */
    internal suspend fun hosts(): List<String> {
        val cached = cache.read(SERVERS_KEY, ListSerializer(RadioBrowserServer.serializer()))
        val known = cached?.value?.map { it.name }.orEmpty()
        val discovered = if (cached == null || !cached.isFresh(nowMillis(), config.serverListTtlMs)) discovery.discover() else emptyList()
        val candidates = (listOfNotNull(preferred) + known + discovered + config.bootstrapHosts).filter { it.isNotBlank() }.distinct()
        if (cached != null && cached.isFresh(nowMillis(), config.serverListTtlMs)) return candidates
        // Refresh the server list from the first host that answers.
        for (host in candidates) {
            try {
                val servers = request(host, listOf("json", "servers"), emptyList(), ListSerializer(RadioBrowserServer.serializer()))
                    .filter { it.name.endsWith("radio-browser.info") || it.name == host }
                    .distinctBy { it.name }
                if (servers.isNotEmpty()) {
                    cache.write(SERVERS_KEY, servers, ListSerializer(RadioBrowserServer.serializer()), nowMillis())
                    return (listOf(host) + listOfNotNull(preferred) + servers.map { it.name } + candidates).distinct()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                // try the next host
            }
        }
        return candidates
    }

    companion object {
        const val SERVERS_KEY = "radio:servers:v1"
    }
}
