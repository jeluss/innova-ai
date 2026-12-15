package com.innova.drive.data.speedlimit

import com.innova.drive.core.model.AppError
import com.innova.drive.core.model.DataProvenance
import com.innova.drive.core.model.DataResult
import com.innova.drive.core.model.GeoPoint
import com.innova.drive.core.model.MatchedRoad
import com.innova.drive.core.model.SpeedLimit
import com.innova.drive.core.model.SpeedLimitConfidence
import com.innova.drive.core.model.SpeedLimitKind
import com.innova.drive.core.model.SpeedLimitQuery
import com.innova.drive.core.model.SpeedLimitReading
import com.innova.drive.core.model.SpeedLimitStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedLimitStabilizerTest {
    private var now = 1_000_000L
    private val prov = DataProvenance("OpenStreetMap (Overpass)", Instant.ofEpochMilli(now))
    private val here = GeoPoint(41.0, 29.0)

    private fun q(point: GeoPoint = here, accuracy: Float? = 8f, fixAgeMs: Long = 0) =
        SpeedLimitQuery(point, 90f, 60f, accuracy, now - fixAgeMs)

    private fun ok(way: Long, kmh: Int, headingUsed: Boolean = true): DataResult<SpeedLimitReading> = DataResult.Success(
        SpeedLimitReading(
            SpeedLimitStatus.OK,
            SpeedLimit(kmh, SpeedLimitKind.OSM_TAGGED, kmh.toString(), null),
            MatchedRoad(way, "Test Caddesi", null, "primary", 3.0, headingUsed),
            emptyList(),
            Instant.ofEpochMilli(now),
        ),
        prov,
    )

    private fun status(s: SpeedLimitStatus, way: Long? = null): DataResult<SpeedLimitReading> = DataResult.Success(
        SpeedLimitReading(s, null, way?.let { MatchedRoad(it, null, null, "primary", 3.0, true) }, emptyList(), Instant.ofEpochMilli(now)),
        prov,
    )

    private fun kmh(r: DataResult<SpeedLimitReading>): Int? =
        (r as? DataResult.Success)?.data?.takeIf { it.status == SpeedLimitStatus.OK }?.limit?.kmh

    private fun conf(r: DataResult<SpeedLimitReading>) = (r as DataResult.Success).data.confidence

    private fun SpeedLimitStabilizer.step(r: DataResult<SpeedLimitReading>, query: SpeedLimitQuery? = q()): DataResult<SpeedLimitReading> {
        now += 3_000
        return accept(r, query, now)
    }

    @Test fun sameRoadWithIntermittentEmptyAndFailedResponses() {
        val s = SpeedLimitStabilizer()
        assertEquals(82, kmh(s.step(ok(1, 82))))
        val held = s.step(status(SpeedLimitStatus.NO_ROAD_NEARBY))
        assertEquals(82, kmh(held))
        assertEquals(SpeedLimitConfidence.REFRESHING, conf(held))
        assertEquals(82, kmh(s.step(DataResult.Error(AppError.Timeout))))
        assertEquals(82, kmh(s.step(DataResult.Error(AppError.NoNetwork))))
        assertEquals(82, kmh(s.step(status(SpeedLimitStatus.NO_LIMIT_DATA, way = 1)))) // empty tags for this sample on the same way
        val back = s.step(ok(1, 82))
        assertEquals(82, kmh(back))
        assertEquals(SpeedLimitConfidence.CONFIRMED, conf(back))
    }

    @Test fun gpsJitterAndAmbiguousMatchesDoNotBlank() {
        val s = SpeedLimitStabilizer()
        s.step(ok(1, 50))
        repeat(5) {
            assertEquals(50, kmh(s.step(status(SpeedLimitStatus.AMBIGUOUS), q(accuracy = 70f))))
            assertEquals(50, kmh(s.step(ok(1, 50))))
        }
    }

    @Test fun parallelRoadSingleSampleIsIgnored() {
        val s = SpeedLimitStabilizer()
        s.step(ok(1, 82))
        // One sample snaps to the parallel service road (30) → still 82.
        assertEquals(82, kmh(s.step(ok(2, 30))))
        assertEquals(82, kmh(s.step(ok(1, 82))))
        assertEquals(82, kmh(s.step(ok(2, 30))))
    }

    @Test fun oppositeCarriagewayFlickerIsIgnored() {
        val s = SpeedLimitStabilizer()
        s.step(ok(10, 70))
        // Alternating between the two carriageway ways with different limits never reaches two in a row.
        repeat(4) {
            assertEquals(70, kmh(s.step(ok(11, 50, headingUsed = false))))
            assertEquals(70, kmh(s.step(ok(10, 70))))
        }
    }

    @Test fun consecutiveIdenticalLimitsOnConnectedWaysStayConfirmed() {
        val s = SpeedLimitStabilizer()
        s.step(ok(1, 90))
        val r = s.step(ok(2, 90))
        assertEquals(90, kmh(r))
        assertEquals(SpeedLimitConfidence.CONFIRMED, conf(r))
        assertEquals(2L, (r as DataResult.Success).data.road!!.osmWayId)
    }

    @Test fun genuineRoadChangeIsAcceptedAfterTwoSamples() {
        val s = SpeedLimitStabilizer()
        s.step(ok(1, 82))
        assertEquals(82, kmh(s.step(ok(2, 50))))
        val changed = s.step(ok(2, 50))
        assertEquals(50, kmh(changed))
        assertEquals(SpeedLimitConfidence.CHANGED, conf(changed))
    }

    @Test fun newRoadWithoutTagsClearsTheSign() {
        val s = SpeedLimitStabilizer()
        s.step(ok(1, 82))
        assertEquals(82, kmh(s.step(status(SpeedLimitStatus.NO_LIMIT_DATA, way = 7))))
        val cleared = s.step(status(SpeedLimitStatus.NO_LIMIT_DATA, way = 7))
        assertNull(kmh(cleared))
        assertEquals(SpeedLimitConfidence.UNKNOWN, conf(cleared))
    }

    @Test fun holdExpiresAfterTimeAndDistance() {
        val s = SpeedLimitStabilizer(holdMs = 10_000, holdMeters = 500.0)
        s.step(ok(1, 82))
        assertEquals(82, kmh(s.step(DataResult.Error(AppError.Timeout))))
        now += 20_000
        assertNull(kmh(s.step(DataResult.Error(AppError.Timeout))))

        val d = SpeedLimitStabilizer(holdMs = 60_000, holdMeters = 500.0)
        d.step(ok(1, 82))
        val far = GeoPoint(41.01, 29.0) // ~1.1 km
        assertNull(kmh(d.step(status(SpeedLimitStatus.NO_ROAD_NEARBY), q(point = far))))
    }

    @Test fun networkTimeoutWithNothingConfirmedPassesErrorThrough() {
        val s = SpeedLimitStabilizer()
        val r = s.step(DataResult.Error(AppError.Timeout))
        assertEquals(AppError.Timeout, (r as DataResult.Error).error)
    }

    @Test fun staleFixNeverChangesOrShowsAValue() {
        val s = SpeedLimitStabilizer()
        assertNull(kmh(s.step(ok(1, 82), q(fixAgeMs = 30_000))))
        s.step(ok(1, 82))
        assertEquals(82, kmh(s.step(ok(2, 30), q(fixAgeMs = 30_000))))
        assertEquals(82, kmh(s.step(ok(2, 30), q(fixAgeMs = 30_000))))
    }

    @Test fun firstValueNeedsTwoSamplesWhenMatchIsWeak() {
        val s = SpeedLimitStabilizer()
        assertNull(kmh(s.step(ok(1, 50, headingUsed = false))))
        assertEquals(50, kmh(s.step(ok(1, 50, headingUsed = false))))
    }

    @Test fun outputSequenceDoesNotFlickerBetweenValueAndBlank() {
        val s = SpeedLimitStabilizer()
        val inputs = listOf(
            ok(1, 82), status(SpeedLimitStatus.NO_ROAD_NEARBY), ok(1, 82), DataResult.Error(AppError.Timeout),
            status(SpeedLimitStatus.AMBIGUOUS), ok(1, 82), status(SpeedLimitStatus.NO_LIMIT_DATA, 1), ok(1, 82),
        )
        val shown = inputs.map { kmh(s.step(it)) }
        assertEquals(List(inputs.size) { 82 }, shown)
    }
}
