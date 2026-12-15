package com.innova.drive.core.model

import java.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * How a speed limit value was obtained. Speed limits come only from OpenStreetMap (community data, may be
 * missing or outdated); road signs always win. UI must show "OSM verisi" and, for the default kinds, "varsayılan".
 */
enum class SpeedLimitKind {
    /** Numeric `maxspeed` tag on the OSM way (e.g. "50", "90 km/h"). */
    OSM_TAGGED,

    /**
     * Numeric `maxspeed` on the way, and mappers marked it as the legal default of a zone
     * (`maxspeed:type`/`source:maxspeed` = "TR:urban" …). Label "varsayılan".
     */
    OSM_TAGGED_LEGAL_DEFAULT,

    /**
     * No numeric tag; the way only says "TR:urban"/"TR:rural"/"TR:trunk"/"TR:motorway". The value is the car (M1)
     * limit of Karayolları Trafik Yönetmeliği md. 100 (verified on mevzuat.gov.tr). Label "varsayılan".
     */
    LEGAL_DEFAULT,
}

data class SpeedLimit(
    val kmh: Int,
    val kind: SpeedLimitKind,
    /** Raw OSM value that produced [kmh] ("50", "TR:urban"). */
    val rawValue: String,
    /** Raw `maxspeed:conditional` if present (not evaluated; show verbatim or ignore). */
    val conditional: String?,
)

/** OSM way the position was matched to. */
data class MatchedRoad(
    val osmWayId: Long,
    val name: String?,
    /** Road number, e.g. "O-1", "D100". */
    val ref: String?,
    /** OSM highway class ("primary", "motorway", ...). */
    val highwayClass: String,
    val distanceMeters: Double,
    /** True when the heading was used to pick this way/direction; false when no usable heading was available. */
    val headingUsed: Boolean,
)

enum class SpeedCameraKind {
    /** `highway=speed_camera` node. */
    SPEED_CAMERA,

    /** `type=enforcement` relation with `enforcement=maxspeed`. */
    ENFORCEMENT_MAXSPEED,

    /** `type=enforcement` relation with `enforcement=average_speed` (section control / ortalama hız). */
    ENFORCEMENT_AVERAGE_SPEED,
}

/**
 * Speed enforcement mapped in OSM. Label "OSM verisi, eksik olabilir" — OSM coverage is incomplete.
 *
 * Legal note for the UI owner: Karayolları Trafik Yönetmeliği md. 101 says "Hız sınırlarını ölçen cihazların yerini
 * tesbit veya sürücüleri ikaz edici her türlü cihazın imal ve ithali ile araçlarda bulundurulması yasaktır." Whether a
 * map app showing OSM camera positions falls under this is not settled here; showing/announcing cameras should be an
 * explicit user opt-in (off by default) until the user decides. See docs/API_RESEARCH.md §11.
 */
data class SpeedCamera(
    val id: String,
    val kind: SpeedCameraKind,
    val location: GeoPoint,
    val distanceMeters: Double,
    val maxSpeedKmh: Int?,
    /** Raw OSM `direction` tag (degrees or "forward"/"backward"); not interpreted. */
    val direction: String?,
    /** True when within ±60° of the vehicle heading; null when heading unknown. */
    val ahead: Boolean?,
)

enum class SpeedLimitStatus {
    /** A road was matched and has a limit. */
    OK,

    /** A road was matched but OSM has no (parseable) limit for it / for this travel direction. */
    NO_LIMIT_DATA,

    /** No drivable OSM way within the matching distance. */
    NO_ROAD_NEARBY,

    /** Two nearby ways fit equally well but have different limits → nothing shown rather than a guess. */
    AMBIGUOUS,
}

/**
 * How settled a shown limit is (stabilised stream from [SpeedLimitRepository.observe]; a single [SpeedLimitRepository.lookup]
 * is always [CONFIRMED] or [UNKNOWN]).
 */
enum class SpeedLimitConfidence {
    /** The latest lookup agrees with the shown value. */
    CONFIRMED,

    /** A lookup failed or was inconclusive (network, empty tile, GPS jitter); the last confirmed value of the same road is kept. */
    REFRESHING,

    /** The car confidently entered another road segment; this is that segment's verified value. */
    CHANGED,

    /** Nothing trustworthy for the current road. */
    UNKNOWN,
}

data class SpeedLimitReading(
    val status: SpeedLimitStatus,
    /** Null unless [status] is OK. */
    val limit: SpeedLimit?,
    val road: MatchedRoad?,
    /** Mapped enforcement within ~1.5 km, nearest first. */
    val cameras: List<SpeedCamera>,
    val at: Instant,
    val confidence: SpeedLimitConfidence = if (status == SpeedLimitStatus.OK) SpeedLimitConfidence.CONFIRMED else SpeedLimitConfidence.UNKNOWN,
    /** Where the limit came from: [SOURCE_OSM] or [SOURCE_ROUTE] (TomTom route sections during navigation). */
    val source: String = SOURCE_OSM,
) {
    companion object {
        const val SOURCE_OSM = "OpenStreetMap"
        const val SOURCE_ROUTE = "TomTom"
    }
}

/** Input sample (decoupled from :core:location). [bearingDegrees] 0–360 clockwise from north, null if unknown. */
data class SpeedLimitQuery(
    val point: GeoPoint,
    val bearingDegrees: Float?,
    val speedKmh: Float?,
    val accuracyMeters: Float?,
    /** Wall-clock time of the GPS fix; null = now. Old fixes never change the shown value. */
    val fixTimeMillis: Long? = null,
)

/**
 * Speed limit + mapped speed cameras for the current position, from OSM via Overpass.
 * Road data is fetched per ~1 km tile and cached; a tile is fetched only when the position enters it.
 * Never returns a guessed limit: missing data → [SpeedLimitStatus.NO_LIMIT_DATA] / [SpeedLimitStatus.NO_ROAD_NEARBY].
 */
interface SpeedLimitRepository {
    suspend fun lookup(query: SpeedLimitQuery, forceRefresh: Boolean = false): DataResult<SpeedLimitReading>

    /**
     * Throttled lookups: at most one every few seconds, always for the newest sample; cold — does nothing until
     * collected and stops when the collector cancels.
     */
    fun observe(positions: Flow<SpeedLimitQuery>): Flow<DataResult<SpeedLimitReading>>

    /** [observe] fed by the app's location provider (high accuracy) while collected. */
    fun observeCurrentLocation(): Flow<DataResult<SpeedLimitReading>>
}
