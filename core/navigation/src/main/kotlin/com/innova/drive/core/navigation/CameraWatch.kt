package com.innova.drive.core.navigation

import com.innova.drive.core.model.AverageSpeedZone
import com.innova.drive.core.model.CameraAhead
import com.innova.drive.core.model.RouteCamera
import com.innova.drive.core.model.RouteCameraKind

/**
 * Speed cameras along the guided route ([com.innova.drive.core.model.SpeedCameraRepository.camerasAlong], distances in
 * path metres of the route): the next camera within [SHOW_M], the average-speed section the car is in with its running
 * average, and the phrases to speak — each once:
 * - "500 metre sonra hız kamerası, sınır 70" at [ANNOUNCE_M] ([ANNOUNCE_FAST_M] at highway speed), not when the camera
 *   is already closer than [MIN_ANNOUNCE_M] (route started next to it);
 * - "Ortalama hız koridoru başladı, sınır 70" when passing a section start, "Koridor bitti" at its end.
 *
 * Average-speed section ends are not shown as the next camera (the section chip covers them). A new route (reroute)
 * gets a new watch that keeps [Carry] — announced cameras and a section in progress — so nothing is said twice and the
 * average keeps running. Pure; time is passed in. Unit tested.
 */
class CameraWatch(cameras: List<RouteCamera>, carry: Carry? = null) {
    data class Update(val ahead: CameraAhead?, val zone: AverageSpeedZone?, val phrases: List<String>)

    /** State that survives a reroute. */
    data class Carry(val announced: Set<String>, val zone: ZoneCarry?)

    /** A section in progress: entered at [enteredMs], [drivenMeters] in it so far (on earlier routes). */
    data class ZoneCarry(val sectionId: String, val limitKmh: Int?, val enteredMs: Long?, val drivenMeters: Double)

    private class Section(val id: String, val start: RouteCamera?, val end: RouteCamera?) {
        val limit: Int? get() = start?.maxSpeedKmh ?: end?.maxSpeedKmh
    }

    private val sorted = cameras.sortedBy { it.distanceMeters }
    private val pointCameras = sorted.filter { it.kind != RouteCameraKind.AVERAGE_END }
    private val sections: List<Section> = sorted.filter { it.sectionId != null && (it.kind == RouteCameraKind.AVERAGE_START || it.kind == RouteCameraKind.AVERAGE_END) }
        .groupBy { it.sectionId!! } // filtered on non-null just above
        .map { (id, l) -> Section(id, l.firstOrNull { it.kind == RouteCameraKind.AVERAGE_START }, l.lastOrNull { it.kind == RouteCameraKind.AVERAGE_END }) }
        .filter { s -> s.start == null || s.end == null || s.end.distanceMeters > s.start.distanceMeters }

    private val announced = HashSet<String>(carry?.announced.orEmpty())
    private val done = HashSet<String>()

    /** The section the car is in: id, entry along (on this route), entry time (null = unknown), metres before this route. */
    private var zoneId: String? = null
    private var zoneLimit: Int? = null
    private var zoneEntryAlong = 0.0
    private var zoneEntryMs: Long? = null
    private var zoneDrivenBefore = 0.0
    private val carried: ZoneCarry? = carry?.zone

    fun carry(along: Double): Carry = Carry(
        announced.toSet(),
        zoneId?.let { ZoneCarry(it, zoneLimit, zoneEntryMs, zoneDrivenBefore + (along - zoneEntryAlong).coerceAtLeast(0.0)) },
    )

    /** State for the car at [alongMeters] (path metres) moving at [speedKmh], at [nowMs]. */
    fun update(alongMeters: Double, speedKmh: Float?, nowMs: Long): Update {
        val phrases = ArrayList<String>(2)
        val zone = zone(alongMeters, nowMs, phrases)
        val fast = (speedKmh ?: 0f) >= HIGHWAY_KMH
        // Point cameras: announce each once.
        for (c in pointCameras) {
            val d = c.distanceMeters - alongMeters
            if (d > ANNOUNCE_FAST_M) break
            if (c.kind == RouteCameraKind.AVERAGE_START || d <= 0 || c.id in announced) continue
            val due = if (fast || (c.maxSpeedKmh ?: 0) >= HIGHWAY_LIMIT_KMH) ANNOUNCE_FAST_M else ANNOUNCE_M
            if (d > due) continue
            announced += c.id
            if (d >= MIN_ANNOUNCE_M) phrases += SpokenPhrases.camera(c.kind, c.maxSpeedKmh, d)
        }
        val next = pointCameras.firstOrNull { it.distanceMeters - alongMeters > 0 }
            ?.takeIf { it.distanceMeters - alongMeters <= SHOW_M }
            // Inside a section its devices are the section, not a separate camera.
            ?.takeIf { zone == null || it.sectionId != zone.sectionId }
        return Update(next?.let { CameraAhead(it, it.distanceMeters - alongMeters) }, zone, phrases)
    }

    private fun zone(along: Double, nowMs: Long, phrases: MutableList<String>): AverageSpeedZone? {
        // Leaving the current section.
        zoneId?.let { id ->
            val s = sections.firstOrNull { it.id == id }
            val endAt = s?.end?.distanceMeters
            if (s == null || (endAt != null && along >= endAt)) {
                if (s != null) phrases += SpokenPhrases.SECTION_END
                done += id
                zoneId = null
            }
        }
        // Entering one (or continuing a carried one / a section the route starts in).
        if (zoneId == null) {
            for (s in sections) {
                if (s.id in done) continue
                val startAt = s.start?.distanceMeters ?: 0.0
                val endAt = s.end?.distanceMeters ?: Double.MAX_VALUE
                if (along < startAt || along >= endAt) continue
                zoneId = s.id
                zoneLimit = s.limit
                zoneEntryAlong = along
                val c = carried?.takeIf { it.sectionId == s.id }
                when {
                    c != null -> {
                        zoneEntryMs = c.enteredMs
                        zoneDrivenBefore = c.drivenMeters
                    }
                    s.start != null -> {
                        zoneEntryMs = nowMs
                        zoneDrivenBefore = 0.0
                        zoneEntryAlong = s.start.distanceMeters.coerceAtMost(along)
                        phrases += SpokenPhrases.sectionStart(s.limit)
                    }
                    else -> {
                        // The route starts inside a section: its start time is unknown, so no average.
                        zoneEntryMs = null
                        zoneDrivenBefore = 0.0
                    }
                }
                break
            }
        }
        val id = zoneId ?: return null
        val s = sections.first { it.id == id }
        val driven = zoneDrivenBefore + (along - zoneEntryAlong).coerceAtLeast(0.0)
        val seconds = zoneEntryMs?.let { (nowMs - it) / 1000.0 }
        val average = if (seconds != null && seconds >= MIN_AVERAGE_S && driven >= MIN_AVERAGE_M) (driven / seconds * 3.6).toFloat() else null
        return AverageSpeedZone(id, zoneLimit ?: s.limit, average, s.end?.distanceMeters?.let { (it - along).coerceAtLeast(0.0) })
    }

    companion object {
        /** The next camera is shown from this distance. */
        const val SHOW_M = 1_000.0
        const val ANNOUNCE_M = 500.0
        const val ANNOUNCE_FAST_M = 800.0
        /** Closer than this when it becomes due: not spoken any more (too late to be useful). */
        const val MIN_ANNOUNCE_M = 150.0
        const val HIGHWAY_KMH = 80f
        /** Cameras with a limit this high are on fast roads: announced early too. */
        const val HIGHWAY_LIMIT_KMH = 100
        private const val MIN_AVERAGE_S = 5.0
        private const val MIN_AVERAGE_M = 50.0
    }
}
