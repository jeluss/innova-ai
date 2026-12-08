package com.innova.drive.core.model

import java.time.Instant

enum class CongestionLevel { FREE, LIGHT, MODERATE, HEAVY, STANDSTILL, UNKNOWN }

enum class IncidentType { ACCIDENT, ROADWORKS, ROAD_CLOSED, LANE_CLOSED, JAM, WEATHER, OTHER }

data class TrafficIncident(
    val id: String,
    val type: IncidentType,
    val description: String?,
    val roadName: String?,
    val location: GeoPoint,
    val distanceMeters: Double?,
    val delaySeconds: Int?,
    val startTime: Instant?,
    val endTime: Instant?,
)

data class FlowSegment(
    val roadName: String?,
    val currentSpeedKmh: Int,
    val freeFlowSpeedKmh: Int,
    val congestion: CongestionLevel,
    val confidence: Double?,
)

data class TrafficSummary(
    val center: GeoPoint,
    val flow: FlowSegment?,
    val incidents: List<TrafficIncident>,
)

interface TrafficRepository {
    /** Returns [AppError.MissingApiKey] when no provider key is configured. Never fabricates. */
    suspend fun summary(center: GeoPoint, radiusMeters: Int = 10_000, forceRefresh: Boolean = false): DataResult<TrafficSummary>
}
