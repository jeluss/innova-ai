package com.innova.drive.data.traffic

import com.innova.drive.core.common.TimeSource
import com.innova.drive.core.model.ApiService
import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.RouteRequest
import com.innova.drive.core.model.RouteTrafficLevel
import com.innova.drive.core.model.SecretKey
import com.innova.drive.core.model.SecretStore
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NavigationRepositoryImplTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var now = Instant.parse("2026-12-14T11:00:00Z").toEpochMilli()
    private val apiKey = "test-key-abcdef"
    private val request = RouteRequest(GeoPoint(41.0, 29.0), GeoPoint(41.006, 29.01))

    private val secrets = object : SecretStore {
        var value: String? = apiKey
        override suspend fun get(key: SecretKey) = if (key == SecretKey.TOMTOM_API_KEY) value else null
        override suspend fun put(key: SecretKey, value: String?) { this.value = value }
        override fun observeConfigured() = flowOf(emptySet<SecretKey>())
    }

    private fun fixture() = javaClass.classLoader!!.getResource("fixtures/tomtom_route_v3.json")!!.readText()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun quota() = TomTomQuota(tmp.root.resolve("q.json"), json, TimeSource { now })

    private fun repo(q: TomTomQuota = quota()) = NavigationRepositoryImpl(
        TomTomRoutingClient(OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build(), json, TomTomConfig(server.url("/"))),
        secrets,
        q,
        TimeSource { now },
    )

    @Test fun missingKeyMakesNoRequest() = runTest {
        secrets.value = null
        assertEquals(AppError.MissingApiKey(ApiService.TOMTOM_TRAFFIC), (repo().calculate(request) as DataResult.Error).error)
        assertEquals(0, server.requestCount)
    }

    @Test fun requestUsesHeadersBodyAndNoKeyInUrl() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        repo().calculate(request)
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/maps/orbis/routing/routes/calculate", r.requestUrl!!.encodedPath)
        assertNull(r.requestUrl!!.queryParameter("key"))
        assertEquals(apiKey, r.getHeader("TomTom-Api-Key"))
        assertEquals("3", r.getHeader("TomTom-Api-Version"))
        assertEquals("tr-TR", r.getHeader("Accept-Language"))
        assertEquals("routes", r.getHeader("Attributes"))
        val body = json.parseToJsonElement(r.body.readUtf8()).jsonObject
        assertEquals("live", body["traffic"]!!.jsonPrimitive.content)
        assertEquals("instructions", body["guidance"]!!.jsonPrimitive.content)
        assertEquals("ipa", body["instructionPhonetics"]!!.jsonPrimitive.content)
        assertEquals("2", body["maxPathAlternativeRoutes"]!!.jsonPrimitive.content)
        val origin = body["routePlanningLocations"]!!.jsonObject["origin"]!!.jsonObject
        assertEquals("[29.0,41.0]", origin["coordinates"].toString())
    }

    @Test fun waypointsAvoidsAndRouteTypeInBody() = runTest {
        val req = request.copy(
            waypoints = listOf(GeoPoint(41.003, 29.005)),
            avoids = setOf(com.innova.drive.core.model.RouteAvoid.TOLL_ROADS, com.innova.drive.core.model.RouteAvoid.FERRIES),
            routeType = com.innova.drive.core.model.NavRouteType.EFFICIENT,
        )
        val body = TomTomRoutingClient.requestBody(req)
        assertEquals("{\"type\":\"MultiPoint\",\"coordinates\":[[29.005,41.003]]}", body["routePlanningLocations"]!!.jsonObject["waypoints"].toString())
        assertEquals("[\"tollRoads\",\"ferries\"]", body["avoids"].toString())
        assertEquals("efficient", body["routeType"]!!.jsonPrimitive.content)
        assertEquals("0", body["maxPathAlternativeRoutes"]!!.jsonPrimitive.content)
        val plain = TomTomRoutingClient.requestBody(request)
        assertNull(plain["avoids"])
        assertNull(plain["routePlanningLocations"]!!.jsonObject["waypoints"])
        assertEquals("fast", plain["routeType"]!!.jsonPrimitive.content)
    }

    @Test fun parsesGeometrySummaryInstructionsAndSections() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val plan = (repo().calculate(request) as DataResult.Success).data
        assertEquals(2, plan.routes.size) // the third route has no geometry and is dropped
        val main = plan.routes[0]
        assertEquals(5, main.path.size)
        assertEquals(1530.0, main.lengthMeters, 0.1)
        assertEquals(Duration.ofSeconds(240), main.travelTime)
        assertEquals(Duration.ofSeconds(45), main.trafficDelay)
        assertEquals(Instant.parse("2026-12-14T11:04:00Z"), main.arrival)
        assertEquals(listOf("depart", "turnLeft", "arrive"), main.instructions.map { it.maneuver })
        assertEquals("Sola dönün", main.instructions[1].message) // "message" and "instructionMessage" both accepted
        assertEquals("Test Caddesi", main.instructions[1].streetName)
        assertEquals("D100", main.instructions[1].roadNumber)
        assertEquals(com.innova.drive.core.model.Signpost("3", "Test Çıkışı", "Örnek Merkez"), main.instructions[1].signpost)
        assertEquals(com.innova.drive.core.model.Junction("left", listOf("straight", "right")), main.instructions[1].junction)
        assertEquals(null, main.instructions[0].junction)
        assertEquals(50, main.speedLimitAt(1))
        assertEquals(82, main.speedLimitAt(3))
        assertEquals(RouteTrafficLevel.QUEUE, main.traffic.single().level)
        assertEquals(45, main.traffic.single().delaySeconds)
        assertEquals(1, main.tolls.size)
        assertEquals(60, plan.routes[1].deviationSeconds)
        assertTrue(main.cumulativeMeters.last() > 1_000)
    }

    @Test fun identicalRequestsShareOneCallAndReuseBriefly() = runTest {
        server.enqueue(MockResponse().setBody(fixture()).setBodyDelay(200, TimeUnit.MILLISECONDS))
        val repo = repo()
        val results = (1..3).map { async { repo.calculate(request) } }.awaitAll()
        assertTrue(results.all { it is DataResult.Success })
        assertEquals(1, server.requestCount)
        now += 5_000
        assertTrue((repo.calculate(request) as DataResult.Success).provenance.fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test fun errorsMapToTypedStates() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        assertEquals(AppError.InvalidApiKey(ApiService.TOMTOM_TRAFFIC), (repo().calculate(request) as DataResult.Error).error)
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"detailedError":{"code":"NO_ROUTE_FOUND","message":"x"}}"""))
        assertEquals(AppError.NoData, (repo().calculate(request.copy(alternatives = 1)) as DataResult.Error).error)
        server.enqueue(MockResponse().setBody("""{"routes":[]}"""))
        assertTrue((repo().calculate(request.copy(alternatives = 0)) as DataResult.Error).error is AppError.Parse)
    }

    @Test fun budgetStopsRequestsBeforePaidUsage() = runTest {
        val q = quota()
        repeat(q.limit(TomTomProduct.ROUTING)) { assertTrue(q.tryAcquire(TomTomProduct.ROUTING)) }
        assertFalse(q.tryAcquire(TomTomProduct.ROUTING))
        assertTrue((repo(q).calculate(request) as DataResult.Error).error is AppError.RateLimited)
        assertEquals(0, server.requestCount)
        // New month → fresh budget.
        now = Instant.parse("2027-01-01T00:00:01Z").toEpochMilli()
        assertTrue(q.tryAcquire(TomTomProduct.ROUTING))
    }

    @Test fun offlineAttemptsAreRefunded_routingAndMapTiles() = runTest {
        val q = quota()
        // Routing: connection dropped before any response → not counted.
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
        assertTrue(repo(q).calculate(request) is DataResult.Error)
        assertEquals(0, q.status().single { it.product == TomTomProduct.ROUTING.name }.usedThisMonth)
        // Map tile through the interceptor: transport failure → refunded.
        val interceptor = TomTomMapInterceptor(secrets, q)
        assertTrue(interceptor.reloadKey())
        val client = okhttp3.OkHttpClient.Builder().addInterceptor(interceptor)
            .addInterceptor { throw java.net.UnknownHostException("offline") }.build()
        val tile = "https://api.tomtom.com/maps/orbis/map-display/tile/12/1/2.pbf?apiVersion=1"
        assertTrue(runCatching { client.newCall(okhttp3.Request.Builder().url(tile).build()).execute() }.isFailure)
        assertEquals(0, q.status().single { it.product == TomTomProduct.MAP_VECTOR_TILES.name }.usedThisMonth)
        // A real HTTP answer still counts.
        server.enqueue(MockResponse().setResponseCode(403))
        repo(q).calculate(request.copy(alternatives = 1))
        assertEquals(1, q.status().single { it.product == TomTomProduct.ROUTING.name }.usedThisMonth)
    }

    @Test fun mapInterceptorClassifiesPaths() {
        assertEquals(TomTomProduct.MAP_VECTOR_TILES, TomTomMapInterceptor.productOf("/maps/orbis/display/vector/tile/12/1/2"))
        assertEquals(TomTomProduct.TRAFFIC_TILES, TomTomMapInterceptor.productOf("/maps/orbis/traffic/tile/flow/12/1/2.pbf"))
        assertEquals(TomTomProduct.MAP_ASSETS, TomTomMapInterceptor.productOf("/maps/orbis/assets/styles/0.*/style"))
        assertNull(TomTomMapInterceptor.productOf("/search/2/search/x.json"))
        // Assets styles reference the v1 tile path; it must not be refused (a refused tile = an empty map).
        assertEquals(TomTomProduct.MAP_VECTOR_TILES, TomTomMapInterceptor.productOf("/maps/orbis/map-display/tile/12/1/2.pbf"))
        assertEquals(TomTomProduct.MAP_ASSETS, TomTomMapInterceptor.productOf("/maps/orbis/assets/styles/0.*/style.json"))
        assertEquals(TomTomProduct.MAP_ASSETS, TomTomMapInterceptor.productOf("/maps/orbis/assets/fonts/0.0.1/Noto/0-255.pbf"))
        assertNull(TomTomMapInterceptor.productOf("/maps/orbis/routing/routes/calculate"))
    }

    /** The real failure seen in the car: no key loaded → every map request answered 401 locally → blank map. */
    @Test fun mapInterceptorNeedsKeyLoaded_thenAddsKeyParamAndHeader() = runTest {
        val interceptor = TomTomMapInterceptor(secrets, quota())
        val client = okhttp3.OkHttpClient.Builder().addInterceptor(interceptor)
            .addInterceptor { chain ->
                // Point api.tomtom.com at MockWebServer, keeping path/query.
                val u = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
                chain.proceed(chain.request().newBuilder().url(u).build())
            }.build()
        val url = "https://api.tomtom.com/maps/orbis/assets/styles/0.*/style.json?apiVersion=1&map=basic_street-dark"
        val before = client.newCall(okhttp3.Request.Builder().url(url).build()).execute()
        assertEquals(401, before.code)
        before.close()
        assertEquals(0, server.requestCount)
        assertTrue(interceptor.reloadKey())
        server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("{}"))
        client.newCall(okhttp3.Request.Builder().url(url).build()).execute().close()
        val r = server.takeRequest()
        assertEquals(apiKey, r.requestUrl!!.queryParameter("key"))
        assertEquals(apiKey, r.getHeader("TomTom-Api-Key"))
        assertEquals("basic_street-dark", r.requestUrl!!.queryParameter("map"))
    }

}
