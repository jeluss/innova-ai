package com.innova.drive.data.traffic

import com.innova.drive.core.model.RouteSection
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `sections.tunnel` of a real Orbis Routing v3 response (Istanbul highway, recorded 2026-12-17; no key inside). */
class TomTomTunnelSectionsTest {
    private fun parse(name: String) = TomTomRoutingClient.parse(
        Json.parseToJsonElement(requireNotNull(javaClass.classLoader?.getResource("fixtures/$name")) { name }.readText()),
    ).first()

    @Test
    fun tunnelSectionsParsedFromRealResponse() {
        val route = parse("tomtom_route_v3_highway_real.json")
        assertEquals(listOf(RouteSection(90, 98)), route.tunnels)
        // Indices address the parsed path (no duplicate points were dropped in this response).
        assertEquals(1126, route.path.size)
        val length = route.cumulativeMeters[98] - route.cumulativeMeters[90]
        assertTrue("tunnel length $length", length in 20.0..2_000.0)
    }

    @Test
    fun noTunnelSection_emptyList() {
        assertTrue(parse("tomtom_route_v3_real.json").tunnels.isEmpty())
    }

    @Test
    fun invalidTunnelRangesDropped() {
        val text = """
            {"routes":[{"summary":{"lengthInMeters":200,"travelDurationInSeconds":20},
              "legs":[{"path":{"type":"LineString","coordinates":[[29.0,41.0],[29.001,41.0],[29.002,41.0]]}}],
              "sections":{"tunnel":[{"startPathIndex":1,"endPathIndex":2},{"startPathIndex":2,"endPathIndex":9},{"startPathIndex":"x"}]}}]}
        """.trimIndent()
        assertEquals(listOf(RouteSection(1, 2)), TomTomRoutingClient.parse(Json.parseToJsonElement(text)).single().tunnels)
    }
}
