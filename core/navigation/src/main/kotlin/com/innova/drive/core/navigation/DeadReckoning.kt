package com.innova.drive.core.navigation

import com.innova.drive.core.model.Route

/**
 * Tunnel mode: when GPS fixes stop (none for more than [NO_FIX_MS]) or are too inaccurate (> [POOR_ACCURACY_M]), the car
 * is carried along the route polyline from the last reliable fix with the last reliable speed — the car's own speed
 * when Android Auto provides one, else the last GPS speed. Bridges at most [CAP_METERS] or [CAP_MS], then stops
 * (the position stays where it was) until a reliable fix comes back. Never reaches the destination (arrival stays a
 * real-fix decision).
 *
 * Display and guidance only: nothing here may feed safety decisions (SafetyController, park detection). Pure apart from
 * its own state; time is passed in. Unit tested.
 */
class DeadReckoning(route: Route) {
    /** One estimate: the car at [alongMeters] (path metres), moving at [speedKmh]. */
    data class Estimate(val alongMeters: Double, val speedKmh: Float)

    private val maxAlong = ((route.cumulativeMeters.lastOrNull() ?: 0.0) - NavigationEngine.ARRIVAL_M - 1.0).coerceAtLeast(0.0)
    private var lastFixMs: Long? = null
    private var lastFixAlong = 0.0
    private var lastSpeedKmh = 0f
    private var eligible = false
    private var startMs = 0L
    private var startAlong = 0.0
    private var along = 0.0
    private var lastStepMs = 0L

    /** Bridging right now. */
    var active: Boolean = false
        private set

    /** The cap was reached during the current outage; nothing more is estimated until a reliable fix. */
    var capped: Boolean = false
        private set

    /**
     * A bad / missing fix may be bridged: a reliable on-route fix exists and the cap of this outage is not reached.
     * While true, inaccurate fixes are ignored (not fed to the engine, so they never trigger off-route / reroute).
     */
    val canBridge: Boolean get() = lastFixMs != null && eligible && !capped

    /** A reliable fix (accuracy ≤ [POOR_ACCURACY_M]) at [alongMeters]; [onRoute] = it was on the route line. */
    fun onReliableFix(alongMeters: Double, speedKmh: Float?, onRoute: Boolean, nowMs: Long) {
        lastFixMs = nowMs
        lastFixAlong = alongMeters
        if (speedKmh != null && speedKmh >= 0f) lastSpeedKmh = speedKmh
        eligible = onRoute
        active = false
        capped = false
    }

    /**
     * Called about once a second. Null while fixes are fresh, when nothing can be bridged, or once capped; otherwise the
     * estimate for [nowMs]. [carSpeedKmh] = the car's own current speed, when known (preferred over the last GPS speed).
     */
    fun tick(nowMs: Long, carSpeedKmh: Float?): Estimate? {
        val last = lastFixMs ?: return null
        if (!eligible || capped || nowMs - last <= NO_FIX_MS) return null
        if (!active) {
            // The outage started at the last reliable fix: the time since then is driven too.
            active = true
            startMs = last
            startAlong = lastFixAlong
            along = lastFixAlong
            lastStepMs = last
        }
        val v = (carSpeedKmh ?: lastSpeedKmh).coerceIn(0f, MAX_KMH)
        val dt = ((nowMs - lastStepMs).coerceAtLeast(0L)) / 1000.0
        lastStepMs = nowMs
        along = (along + v / 3.6 * dt).coerceAtMost(maxAlong).coerceAtLeast(along)
        if (along - startAlong > CAP_METERS || nowMs - startMs > CAP_MS) {
            capped = true
            active = false
            return null
        }
        return Estimate(along, v)
    }

    companion object {
        /** No fix for longer than this starts dead reckoning. */
        const val NO_FIX_MS = 2_000L
        /** Fixes less accurate than this count as no fix. */
        const val POOR_ACCURACY_M = 50f
        /** A fix within this distance of the route line may start dead reckoning later. */
        const val ON_ROUTE_M = 30.0
        const val CAP_METERS = 3_000.0
        const val CAP_MS = 180_000L
        private const val MAX_KMH = 160f
    }
}
